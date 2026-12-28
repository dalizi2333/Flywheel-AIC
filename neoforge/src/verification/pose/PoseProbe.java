import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Locale;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL;

import dev.engine_room.flywheel.backend.pose.GpuPose;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL43C.*;

/** Hidden GL context. Only the test consumer reads the computed palette back to the CPU. */
public final class PoseProbe {
	private static final int INPUT = 48;
	private static final int SCALED = 64;
	private static final int OUTPUT = 128;
	private static final int CAPACITY = 128;
	private static final int STEP_BYTES = 32;
	private static final float STEP = 1f / 60;
	private static final float EPS = 0.0001f;
	private static final ByteBuffer result = buffer(CAPACITY * OUTPUT);
	private static int consumer;
	private static int hostBuffer;
	private static int mirror;
	private static long[] hostBindings;
	private static float maxError;

	public static void main(String[] args) {
		require(glfwInit(), "GLFW initialization");
		glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
		glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, Integer.getInteger("pose.major", 4));
		glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3);
		glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
		long window = glfwCreateWindow(16, 16, "Pose probe", 0, 0);
		try {
			require(window != 0, "Requested GL context unavailable");
			glfwMakeContextCurrent(window);
			GL.createCapabilities();
			System.out.println(glGetString(GL_RENDERER) + " / " + glGetString(GL_VERSION));
			require(GpuPose.supported(), "GPU poses not supported");
			setupConsumer();
			rejectInvalidInputs();
			hierarchy(1);
			hierarchy(21);
			hierarchy(CAPACITY);
			physics();
			springReturn();
			actorYaw();
			batch();
			scaledHierarchy();
			scaledBatch();
			assertHostState();
			System.out.printf(Locale.ROOT, "PASS: palette maxAbs=%.8g, scale, visibility, yaw, spring constraints, independent batch pause/reset, GL state and disposal%n", maxError);
		} finally {
			if (window != 0) {
				glUseProgram(0);
				glDeleteProgram(consumer);
				glDeleteBuffers(mirror);
				glDeleteBuffers(hostBuffer);
				glfwDestroyWindow(window);
			}
			glfwTerminate();
		}
	}

	// Decode the production buffer as std140. A direct CPU read alone would miss UBO layout regressions.
	private static void setupConsumer() {
		int shader = glCreateShader(GL_COMPUTE_SHADER);
		glShaderSource(shader, """
				#version 330 core
				#extension GL_ARB_compute_shader : require
				#extension GL_ARB_shader_storage_buffer_object : require
				#extension GL_ARB_shading_language_420pack : require
				layout(local_size_x=1) in;
				struct Bone { mat4 model; mat3 normal; uvec4 info; };
				layout(std140, binding=0) uniform Palette { Bone bones[128]; };
				layout(std430, binding=5) writeonly buffer Mirror { Bone copy[]; };
				void main() {
				    uint index = gl_GlobalInvocationID.x;
				    copy[index] = bones[index];
				}
				""");
		glCompileShader(shader);
		require(glGetShaderi(shader, GL_COMPILE_STATUS) == GL_TRUE, glGetShaderInfoLog(shader));
		consumer = glCreateProgram();
		glAttachShader(consumer, shader);
		glLinkProgram(consumer);
		glDeleteShader(shader);
		require(glGetProgrami(consumer, GL_LINK_STATUS) == GL_TRUE, glGetProgramInfoLog(consumer));
		glUseProgram(consumer);
		mirror = glGenBuffers();
		glBindBuffer(GL_SHADER_STORAGE_BUFFER, mirror);
		glBufferData(GL_SHADER_STORAGE_BUFFER, result.capacity(), GL_DYNAMIC_READ);
		glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 5, mirror);
		glBindBuffer(GL_COPY_READ_BUFFER, mirror);

		hostBuffer = glGenBuffers();
		int stride = Math.max(256, glGetInteger(GL_SHADER_STORAGE_BUFFER_OFFSET_ALIGNMENT));
		glBindBuffer(GL_SHADER_STORAGE_BUFFER, hostBuffer);
		glBufferData(GL_SHADER_STORAGE_BUFFER, 4L * stride, GL_DYNAMIC_DRAW);
		glBindBufferRange(GL_SHADER_STORAGE_BUFFER, 0, hostBuffer, stride, 128);
		glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, hostBuffer);
		glBindBufferRange(GL_SHADER_STORAGE_BUFFER, 2, hostBuffer, 2L * stride, 64);
		glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 3, 0);
		glBindBufferRange(GL_SHADER_STORAGE_BUFFER, 4, hostBuffer, 3L * stride, 96);
		glBindBuffer(GL_SHADER_STORAGE_BUFFER, mirror);
		hostBindings = bindings();
	}

	private static long[] bindings() {
		long[] b = new long[20];
		b[0] = glGetInteger(GL_CURRENT_PROGRAM);
		b[1] = glGetInteger(GL_SHADER_STORAGE_BUFFER_BINDING);
		for (int i = 0; i < 6; i++) {
			b[i * 3 + 2] = glGetIntegeri(GL_SHADER_STORAGE_BUFFER_BINDING, i);
			b[i * 3 + 3] = glGetInteger64i(GL_SHADER_STORAGE_BUFFER_START, i);
			b[i * 3 + 4] = glGetInteger64i(GL_SHADER_STORAGE_BUFFER_SIZE, i);
		}
		return b;
	}

	private static void assertHostState() {
		long[] current = bindings();
		require(Arrays.equals(current, hostBindings), "Changed bindings " + Arrays.toString(current) + " expected " + Arrays.toString(hostBindings));
		int error = glGetError();
		require(error == GL_NO_ERROR, "GL error 0x" + Integer.toHexString(error));
	}

	private static int read(int palette, int count) {
		return read(palette, count, 0);
	}

	private static int read(int palette, int count, int actor) {
		assertHostState();
		long offset = (long) actor * result.capacity();
		glBindBufferRange(GL_UNIFORM_BUFFER, 0, palette, offset, result.capacity());
		require(glGetBufferParameteri64(GL_UNIFORM_BUFFER, GL_BUFFER_SIZE) >= offset + result.capacity(), "Incomplete std140 palette");
		glDispatchCompute(count, 1, 1);
		// Read back this dispatch and order the next consumer's writes to the same mirror SSBO.
		glMemoryBarrier(GL_BUFFER_UPDATE_BARRIER_BIT | GL_SHADER_STORAGE_BARRIER_BIT);
		glGetBufferSubData(GL_COPY_READ_BUFFER, 0L, result);
		glBindBufferBase(GL_UNIFORM_BUFFER, 0, 0);
		return palette;
	}

	private static void rejectInvalidInputs() {
		for (var invalid : new ByteBuffer[] {
				ByteBuffer.allocate(INPUT).order(ByteOrder.nativeOrder()).putInt(12, -1),
				buffer(INPUT - 1), buffer(INPUT * (CAPACITY + 1)),
				buffer(INPUT).putInt(12, 0), // Self-parent.
				buffer(INPUT).putInt(12, -1).putInt(44, 1),
				buffer(INPUT).putInt(12, -1).putFloat(28, 1.5f),
				buffer(INPUT).putInt(12, -1).putFloat(36, -1),
				buffer(INPUT).putInt(12, -1).putFloat(4, Float.NaN)
		}) {
			try (var ignored = new GpuPose(invalid)) {
				throw new AssertionError("Invalid skeleton accepted");
			} catch (IllegalArgumentException expected) {
				assertHostState();
			}
		}
		try (var pose = new GpuPose(buffer(INPUT).putInt(12, -1))) {
			reject(() -> pose.solve(buffer(INPUT - 1), STEP, 0, 0, 0, true));
			reject(() -> pose.solve(buffer(INPUT), -STEP, 0, 0, 0, true));
			reject(() -> pose.solve(buffer(INPUT), Float.NaN, 0, 0, 0, true));
			reject(() -> pose.solve(buffer(INPUT), STEP, 0, Float.POSITIVE_INFINITY, 0, true));
			reject(() -> pose.solve(buffer(INPUT), STEP, 0, 0, 0, Float.NaN, false));
			reject(() -> pose.solveBatch(buffer(INPUT), buffer(STEP_BYTES)));
		}
		var skeleton = buffer(INPUT).putInt(12, -1);
		for (int instances : new int[] { 0, 129 }) {
			try (var ignored = new GpuPose(skeleton, instances)) {
				throw new AssertionError("Invalid instance count accepted");
			} catch (IllegalArgumentException expected) {
				assertHostState();
			}
		}
		try (var pose = new GpuPose(skeleton, 2)) {
			reject(() -> pose.solve(buffer(INPUT), STEP, 0, 0, 0, false));
			reject(() -> pose.solveBatch(buffer(INPUT), buffer(2 * STEP_BYTES)));
			reject(() -> pose.solveBatch(buffer(2 * INPUT), buffer(2 * STEP_BYTES - 1)));
			reject(() -> pose.solveBatch(buffer(2 * INPUT), buffer(3 * STEP_BYTES)));
			reject(() -> pose.solveBatch(buffer(2 * INPUT), buffer(2 * STEP_BYTES).putFloat(STEP_BYTES, Float.NaN)));
			reject(() -> pose.solveBatch(buffer(2 * INPUT), buffer(2 * STEP_BYTES).putFloat(STEP_BYTES + 12, -STEP)));
			reject(() -> pose.solveBatch(buffer(2 * INPUT), buffer(2 * STEP_BYTES).putInt(STEP_BYTES + 16, 2)));
		}
	}

	private static void reject(Runnable action) {
		try {
			action.run();
			throw new AssertionError("Invalid step accepted");
		} catch (IllegalArgumentException expected) {
			assertHostState();
		}
	}

	private static void hierarchy(int count) {
		var skeleton = buffer(count * INPUT);
		var locals = buffer(count * INPUT);
		var reference = new Matrix4f[count];
		for (int i = 0; i < count; i++) {
			int parent = i == 0 ? -1 : (i - 1) / 2;
			int depth = 31 - Integer.numberOfLeadingZeros(i + 1);
			skeleton.putInt(i * INPUT + 12, parent).putInt(i * INPUT + 44, depth);
			new Vector3f(0.05f * i, i * -0.01f, i % 5).get(i * INPUT, skeleton);
		}
		int palette = 0;
		try (var pose = new GpuPose(skeleton)) {
			assertHostState();
			for (int frame = 0; frame < 16; frame++) {
				for (int i = 0; i < count; i++) {
					int base = i * INPUT;
					float phase = (frame + i) * 0.12f;
					var pivot = new Vector3f().set(base, skeleton);
					var rotate = new Vector3f(phase * 0.3f, phase * -0.6f, phase);
					var shift = new Vector3f(phase / 40, -0.14f, 0.02f);
					rotate.get(base, locals);
					shift.get(base + 16, locals);
					locals.putInt(base + 32, 0xff804020 + i).putInt(base + 36, 0xf000f0 - i)
							.putInt(base + 40, i & 1).putInt(base + 44, 42);
					var parent = skeleton.getInt(base + 12);
					var m = parent < 0 ? new Matrix4f() : new Matrix4f(reference[parent]);
					reference[i] = m.translate(shift).translate(pivot).rotateZYX(rotate.z, rotate.y, rotate.x)
							.translate(-pivot.x, -pivot.y, -pivot.z);
				}
				palette = read(pose.solve(locals, STEP, 0, 0, 0, frame == 0), count);
				for (int i = 0; i < count; i++) {
					verifyTransform(i, reference[i]);
					for (int k = 0; k < 4; k++) {
						require(result.getInt(i * OUTPUT + 112 + 4 * k) == locals.getInt(i * INPUT + 32 + 4 * k), "Lost packed attribute");
					}
				}
			}
		}
		require(!glIsBuffer(palette), "Leaked palette");
		assertHostState();
	}

	private static void verifyTransform(int bone, Matrix4f expected) {
		verifyTransform(bone, expected, new Matrix3f(expected));
	}

	private static void verifyScaled(int bone, Matrix4f expected, int visibility) {
		verifyTransform(bone, expected, expected.normal(new Matrix3f()));
		require(result.getInt(OUTPUT * bone + 120) == visibility, "Unexpected visibility for bone " + bone);
	}

	private static void verifyTransform(int bone, Matrix4f expected, Matrix3f normals) {
		int offset = OUTPUT * bone;
		for (int column = 0; column < 4; column++) {
			for (int row = 0; row < 4; row++) {
				int address = offset + 16 * column + 4 * row;
				float value = expected.get(column, row);
				maxError = Math.max(maxError, Math.abs(value - result.getFloat(address)));
				if (column < 3 && row < 3) {
					maxError = Math.max(maxError, Math.abs(normals.get(column, row) - result.getFloat(address + 64)));
				}
			}
		}
		require(maxError < EPS, "Matrix mismatch at bone " + bone + " maxAbs=" + maxError);
	}

	private static ByteBuffer scaledLocals(int records) {
		var locals = buffer(records * SCALED);
		for (int i = 0; i < records; i++) {
			int b = i * SCALED;
			locals.putInt(b + 32, 0xc0ffee00 + i).putInt(b + 36, -1).putInt(b + 40, i + 1).putInt(b + 44, 123);
			locals.putFloat(b + 48, 1).putFloat(b + 52, 1).putFloat(b + 56, 1);
		}
		return locals;
	}

	private static void scaledHierarchy() {
		var skeleton = buffer(4 * INPUT);
		for (int i = 0; i < 4; i++) {
			int b = i * INPUT;
			skeleton.putFloat(b, i).putInt(b + 12, i == 3 ? 0 : i - 1).putInt(b + 44, i == 3 ? 1 : i);
		}
		var locals = scaledLocals(4);
		locals.putFloat(8, 0.25f).putFloat(16, 2).putFloat(48, 2).putFloat(52, 0.75f).putFloat(56, -1.5f);
		locals.putFloat(SCALED + 4, 0.4f).putFloat(SCALED + 20, 0.5f).putFloat(SCALED + 56, 0.6f);
		locals.putFloat(2 * SCALED, 0.9f).putFloat(2 * SCALED + 52, 2.5f);
		var root = new Matrix4f().translation(2, 0, 0).rotateZ(0.25f).scale(2, 0.75f, -1.5f);
		var middle = new Matrix4f(root).translate(1, 0.5f, 0).rotateY(0.4f).scale(1, 1, 0.6f).translate(-1, 0, 0);
		var tip = new Matrix4f(middle).translate(2, 0, 0).rotateX(0.9f).scale(1, 2.5f, 1).translate(-2, 0, 0);
		try (var pose = GpuPose.scaled(skeleton, 1)) {
			reject(() -> pose.solve(buffer(4 * INPUT), STEP, 0, 0, 0, false));
			// Self-only suppression keeps the parent transform alive for its visible children.
			locals.putInt(40, 0);
			read(pose.solve(locals, STEP, 0, 0, 0, false), 4);
			verifyScaled(0, root, 0);
			verifyScaled(1, middle, 2);
			verifyScaled(2, tip, 3);
			verifyScaled(3, root, 4);
			locals.putInt(40, 1).putFloat(SCALED + 60, 1);
			read(pose.solve(locals, STEP, 0, 0, 0, false), 4);
			verifyScaled(1, middle, 2);
			verifyScaled(2, new Matrix4f(), 0);
			verifyScaled(3, root, 4);
			require(result.getInt(2 * OUTPUT + 112) == 0xc0ffee02 && result.getInt(2 * OUTPUT + 124) == 123,
					"Suppression changed application words");
			locals.putFloat(SCALED + 60, 0).putFloat(60, 1);
			read(pose.solve(locals, STEP, 0, 0, 0, false), 4);
			verifyScaled(0, root, 1);
			for (int i = 1; i < 4; i++) verifyScaled(i, new Matrix4f(), 0);
			locals.putFloat(60, 0);
			for (int field : new int[] { 0, 20, 48, 52 }) {
				float value = locals.getFloat(SCALED + field);
				locals.putFloat(SCALED + field, switch (field) {
					case 20 -> Float.POSITIVE_INFINITY;
					case 52 -> 0;
					default -> Float.NaN;
				});
				read(pose.solve(locals, STEP, 0, 0, 0, false), 4);
				verifyScaled(1, new Matrix4f(), 0);
				verifyScaled(2, new Matrix4f(), 0);
				verifyScaled(3, root, 4);
				locals.putFloat(SCALED + field, value);
			}
			read(pose.solve(locals, STEP, 0, 0, 0, false), 4);
			verifyScaled(2, tip, 3);
		}
	}

	// One substep, no forces. The tip lags the moving anchor by the actor's displacement.
	private static void scaledBatch() {
		var skeleton = buffer(2 * INPUT).putInt(12, -1)
				.putFloat(INPUT, 1).putInt(INPUT + 12, 0).putInt(INPUT + 44, 1)
				.putFloat(INPUT + 16, 1).putFloat(INPUT + 28, 1.2f);
		var locals = scaledLocals(4).putFloat(48, 2).putFloat(52, 0.5f).putFloat(56, 1.25f);
		var steps = buffer(2 * STEP_BYTES).putFloat(12, STEP / 2).putFloat(STEP_BYTES + 12, STEP / 2);
		var root = new Matrix4f().scaling(2, 0.5f, 1.25f);
		try (var pose = GpuPose.scaled(skeleton, 2)) {
			reject(() -> pose.solveBatch(buffer(4 * INPUT), steps));
			pose.solveBatch(locals, steps);
			steps.putFloat(8, 0.25f).putFloat(STEP_BYTES + 8, -0.25f);
			int palette = pose.solveBatch(locals, steps);
			read(palette, 2, 0);
			var expected = new Matrix4f().translation(2, 0, 0).rotateY((float) Math.atan2(0.25, 2))
					.translate(-2, 0, 0).mul(root);
			verifyScaled(0, root, 1);
			verifyScaled(1, expected, 2);
			read(palette, 2, 1);
			var other = new Matrix4f().translation(1, 0, 0).rotateY((float) Math.atan2(-0.25, 1)).translate(-1, 0, 0);
			verifyScaled(1, other, 4);
			locals.putFloat(60, 1);
			steps.putFloat(STEP_BYTES + 12, 0);
			read(pose.solveBatch(locals, steps), 2, 0);
			verifyScaled(1, new Matrix4f(), 0);
			locals.putFloat(60, 0);
			palette = pose.solveBatch(locals, steps);
			read(palette, 2, 0);
			verifyScaled(1, root, 2);
			read(palette, 2, 1);
			verifyScaled(1, other, 4);
		}
	}

	// Two hinged horizontal links. The last rigid child must follow both simulated parents.
	private static void physics() {
		var skeleton = buffer(3 * INPUT);
		var locals = buffer(3 * INPUT);
		float cone = 0.18f;
		for (int i = 0; i < 3; i++) {
			int base = i * INPUT;
			skeleton.putFloat(base, i).putInt(base + 12, i - 1).putInt(base + 44, i);
			if (i < 2) {
				skeleton.putFloat(base + 16, 1).putFloat(base + 28, cone)
						.putFloat(base + 32, 12).putFloat(base + 36, 5).putFloat(base + 40, 9.81f);
			}
			locals.putInt(base + 40, 1);
		}
		try (var pose = new GpuPose(skeleton)) {
			// The initial solve must initialize history even without an explicit reset.
			read(pose.solve(locals, STEP, 0, 0, 0, false), 3);
			for (int i = 0; i < 3; i++) verifyTransform(i, new Matrix4f());
			for (int frame = 0; frame < 45; frame++) {
				read(pose.solve(locals, STEP, 0, 0, 0, false), 3);
				var previous = new Matrix4f();
				for (int i = 0; i < 2; i++) {
					var current = new Matrix4f().set(i * OUTPUT, result);
					var anchor = new Vector3f(i, 0, 0);
					var tip = new Vector3f(i + 1, 0, 0);
					var start = current.transformPosition(new Vector3f(anchor));
					var axis = current.transformPosition(tip).sub(start);
					require(start.distance(previous.transformPosition(anchor)) < EPS, "Disconnected chain");
					require(Math.abs(axis.length() - 1) < EPS, "Invalid link length");
					require(axis.dot(previous.transformDirection(new Vector3f(1, 0, 0))) >= Math.cos(cone) - EPS, "Outside cone");
					verifyTransform(i, current);
					previous = current;
				}
				verifyTransform(2, previous);
				if (frame == 4) {
					// Pause before the cone limit can mask a stray simulation step.
					var held = new Matrix4f().set(0, result);
					read(pose.solve(locals, 0, 0, 0, 0, false), 3);
					verifyTransform(0, held);
					verifyTransform(1, previous);
				}
			}
			require(new Matrix4f().set(0, result).m01() < -0.1f, "Missing gravity response");
			read(pose.solve(locals, STEP, 1, 2, 3, true), 3);
			for (int i = 0; i < 3; i++) verifyTransform(i, new Matrix4f());
			read(pose.solve(locals, STEP, 0, 0, 0.1f, false), 3);
			require(new Matrix4f().set(0, result).m02() < -0.01f, "Missing inertia");
		}
	}

	private static ByteBuffer buffer(int bytes) {
		return ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder());
	}

	// A 3-4-5 rotation gives exact target directions for a force-free spring at (1,0,0).
	private static void actorYaw() {
		var skeleton = buffer(INPUT).putInt(12, -1).putFloat(16, 1).putFloat(28, 1.2f);
		var locals = scaledLocals(1).putFloat(16, 1);
		float yaw = (float) Math.atan2(3, 4);
		var rest = new Matrix4f().translation(1, 0, 0);
		try (var pose = GpuPose.scaled(skeleton, 1)) {
			pose.solve(locals, STEP, 0, 0, 0, false);
			// Prior tip (2,0,0) rotates to (1.6,0,-1.2). After displacement the
			// tip offset is (0.4,0,-0.3), projected to unit length (0.8,0,-0.6).
			read(pose.solve(locals, STEP / 2, 0.2f, 0, -0.9f, yaw, false), 1);
			var first = new Matrix4f(rest).rotateY(yaw);
			verifyScaled(0, first, 1);
			read(pose.solve(locals, 0, 2, 0, 3, -yaw, false), 1);
			verifyScaled(0, first, 1);
			// Undoing yaw gives tip (1.8,0,0.6) and velocity * dt (0.5,0,0).
			read(pose.solve(locals, STEP / 2, 0.3f, 0, 0.225f, -yaw, false), 1);
			verifyScaled(0, new Matrix4f(rest).rotateY((float) Math.atan2(-0.375, 1)), 1);
			locals.putInt(40, 0).putFloat(60, 1);
			read(pose.solve(locals, STEP, 0, 0, 0, false), 1);
			verifyScaled(0, new Matrix4f(), 0);
			require(result.getInt(112) == 0xc0ffee00 && result.getInt(116) == -1 && result.getInt(124) == 123,
					"Full hide changed application words");
			locals.putInt(40, 1).putFloat(60, 0);
			read(pose.solve(locals, STEP, 0, 0, 1, yaw, false), 1);
			verifyScaled(0, rest, 1);
		}
	}

	// With gravity disabled, the spring must recover from an impulse and settle.
	private static void springReturn() {
		var skeleton = buffer(INPUT).putInt(12, -1).putFloat(16, 1).putFloat(28, 1.2f)
				.putFloat(32, 36).putFloat(36, 8);
		var locals = buffer(INPUT);
		try (var pose = new GpuPose(skeleton)) {
			pose.solve(locals, STEP, 0, 0, 0, true);
			read(pose.solve(locals, STEP, 0, 0, 0.2f, false), 1);
			require(new Matrix4f().set(0, result).m02() < -0.1f, "Missing displacement response");
			for (int i = 0; i < 120; i++) {
				int palette = pose.solve(locals, STEP, 0, 0, 0, false);
				if (i == 100 || i == 119) {
					read(palette, 1);
					require(Math.abs(new Matrix4f().set(0, result).m02()) < 0.005f, "Spring failed to settle");
				}
			}
		}
	}

	// Each actor has a rigid root and a spring child. Z impulses are perpendicular to all rest axes.
	private static void batch() {
		var skeleton = buffer(2 * INPUT).putInt(12, -1)
				.putFloat(INPUT, 1).putInt(INPUT + 12, 0).putInt(INPUT + 44, 1)
				.putFloat(INPUT + 16, 1).putFloat(INPUT + 28, 1.2f)
				.putFloat(INPUT + 32, 36).putFloat(INPUT + 36, 8);
		var locals = buffer(3 * 2 * INPUT);
		var steps = buffer(3 * STEP_BYTES);
		var roots = new Matrix4f[3];
		for (int actor = 0; actor < 3; actor++) {
			float rotation = (actor - 1) * 0.35f;
			roots[actor] = new Matrix4f().translation(actor, 0, 0).rotateZ(rotation);
			int base = actor * 2 * INPUT;
			locals.putFloat(base + 8, rotation).putFloat(base + 16, actor);
			for (int bone = 0; bone < 2; bone++) {
				int info = base + bone * INPUT + 32;
				locals.putInt(info, 0xff110000 + actor * 2 + bone).putInt(info + 4, 0xf000f0 - actor)
						.putInt(info + 8, (actor + bone) & 1).putInt(info + 12, actor);
			}
			steps.putFloat(actor * STEP_BYTES + 12, STEP);
		}
		int palette;
		try (var pose = new GpuPose(skeleton, 3)) {
			palette = pose.solveBatch(locals, steps);
			for (int actor = 0; actor < 3; actor++) {
				readActor(palette, actor, roots[actor], locals);
				verifyTransform(1, roots[actor]);
			}
			steps.putFloat(8, 0.15f).putFloat(STEP_BYTES + 8, -0.15f);
			palette = pose.solveBatch(locals, steps);
			var held = readActor(palette, 0, roots[0], locals);
			require(held.m02() < -0.08f, "Missing first batch impulse");
			require(readActor(palette, 1, roots[1], locals).m02() > 0.08f, "Missing opposite batch impulse");
			readActor(palette, 2, roots[2], locals);
			verifyTransform(1, roots[2]);

			// Freeze the first, reset the second and advance the third in the same dispatch.
			steps.putFloat(8, 0).putFloat(12, 0).putInt(STEP_BYTES + 16, 1).putFloat(2 * STEP_BYTES + 8, 0.12f);
			palette = pose.solveBatch(locals, steps);
			readActor(palette, 0, roots[0], locals);
			verifyTransform(1, held);
			readActor(palette, 1, roots[1], locals);
			verifyTransform(1, roots[1]);
			require(readActor(palette, 2, roots[2], locals).m02() < -0.08f, "Third actor did not advance");
		}
		require(!glIsBuffer(palette), "Leaked batch palette");
		// A short skeleton still occupies a full UBO slice, including at the upper instance limit.
		try (var pose = new GpuPose(skeleton, 128)) {
			var many = buffer(128 * 2 * INPUT).putFloat(127 * 2 * INPUT + 16, 7);
			read(pose.solveBatch(many, buffer(128 * STEP_BYTES)), 2, 127);
			verifyTransform(1, new Matrix4f().translation(7, 0, 0));
		}
	}

	private static Matrix4f readActor(int palette, int actor, Matrix4f root, ByteBuffer locals) {
		read(palette, 2, actor);
		verifyTransform(0, root);
		for (int bone = 0; bone < 2; bone++) {
			for (int k = 0; k < 4; k++) {
				int word = locals.getInt((actor * 2 + bone) * INPUT + 32 + 4 * k);
				require(result.getInt(bone * OUTPUT + 112 + 4 * k) == word, "Wrong batch attributes for actor " + actor);
			}
		}
		return new Matrix4f().set(OUTPUT, result);
	}

	private static void require(boolean condition, String message) {
		if (!condition) throw new AssertionError(message);
	}
}
