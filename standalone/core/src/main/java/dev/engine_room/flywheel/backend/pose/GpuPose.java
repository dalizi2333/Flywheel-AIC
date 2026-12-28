package dev.engine_room.flywheel.backend.pose;

import static org.lwjgl.opengl.GL43C.*;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

import org.lwjgl.opengl.GL;

/**
 * One shared skeleton with per-instance spring state and output palettes on the current GL context.
 * Construct, solve and close on its render thread. Solve once per new pose, then share the
 * returned buffer across that pose's draw passes. All inputs are direct and native-order.
 */
public final class GpuPose implements AutoCloseable {
	/** Compatibility ABI of the fixed std140 uniform block. */
	public static final int MAX_BONES = 128;
	/** Bone index occupies the low 16 bits of the vertex metadata. */
	public static final int MAX_STORAGE_BONES = 1 << 16;
	public static final int MAX_INSTANCES = 128;
	public static final int STEP_STRIDE = 32;
	public static final int SKELETON_STRIDE = 48;
	/** Optional local visual constraints, ten vec4 slots per bone. See docs/pose-compute.md. */
	public static final int CONSTRAINT_STRIDE = 160;
	public static final int LOCAL_STRIDE = 48;
	public static final int SCALED_LOCAL_STRIDE = 64;
	public static final int PALETTE_STRIDE = 128;
	public static final int PALETTE_BYTES = MAX_BONES * PALETTE_STRIDE;

	private static final int HISTORY_STRIDE = 48;
	private final int instances;
	private final int localStride;
	private final int paletteStride;
	private final int count;
	private final int levels;
	private final int[] buffers;
	private final int[] previous;
	private final long[] offsets;
	private final long[] sizes;
	private int program;
	private boolean initialized;
	private final boolean constrained;

	public static boolean supported() {
		var caps = GL.getCapabilities();
		// The game may request 3.3 even on drivers exposing compute and SSBOs via ARB.
		return caps.OpenGL43 || (caps.OpenGL33 && caps.GL_ARB_compute_shader
				&& caps.GL_ARB_shader_storage_buffer_object && caps.GL_ARB_shading_language_420pack
				&& caps.GL_ARB_explicit_uniform_location && caps.GL_ARB_shader_image_load_store);
	}

	/**
	 * Parent-first records, in blocks and seconds. Each contains, in order:
	 * pivot xyz, parent i32 (-1 at a root), rest tip offset xyz, cone half-angle (0..1.4 radians),
	 * spring stiffness (s^-2), drag (s^-1), downward acceleration and depth i32 (0 at a root).
	 * Specify a zero tip offset for a bone without secondary motion.
	 */
	public GpuPose(ByteBuffer skeleton) {
		this(skeleton, 1);
	}

	/**
	 * Creates 1..128 stable instance slots sharing the supplied skeleton. Reset a slot
	 * on reuse. Each batch is dispatched once with one independent work group per slot.
	 */
	public GpuPose(ByteBuffer skeleton, int instances) {
		this(skeleton, instances, false);
	}

	/**
	 * Like the rigid solver, with a {@value SCALED_LOCAL_STRIDE}-byte local record.
	 * Append float scale XYZ and a float descendant suppression flag (0 or 1) at byte 48.
	 * The third info word controls only this bone's geometry. Suppressed descendants and
	 * invalid or singular subtrees receive zero visibility, identity matrices and reset springs.
	 * Each local transform composes T(shift) T(pivot) Rzyx S T(-pivot). The normal
	 * matrix is the inverse transpose of the resulting model-space basis.
	 */
	public static GpuPose scaled(ByteBuffer skeleton, int instances) {
		return new GpuPose(skeleton, instances, true);
	}

	private GpuPose(ByteBuffer skeleton, int instances, boolean scaled) {
		this(skeleton, instances, scaled, false);
	}

	/**
	 * Single actor with a tightly sized storage palette. Bind the result as a read-only SSBO
	 * (128 bytes per bone), never to a fixed-size uniform block.
	 */
	public static GpuPose storage(ByteBuffer skeleton, boolean scaled) {
		return storage(skeleton, 1, scaled);
	}

	/** One workgroup per actor. Index the entire SSBO as slot * boneCount + bone. */
	public static GpuPose storage(ByteBuffer skeleton, int instances, boolean scaled) {
		return new GpuPose(skeleton, instances, scaled, true);
	}

	/** One compact actor with workgroup-local contact and seam projection. No network input. */
	public static GpuPose constrained(ByteBuffer skeleton, ByteBuffer constraints, boolean scaled) {
		return constrained(skeleton, constraints, scaled, true);
	}

	/** Select compact storage or a padded uniform palette for the draw pass. */
	public static GpuPose constrained(ByteBuffer skeleton, ByteBuffer constraints, boolean scaled, boolean storage) {
		return new GpuPose(skeleton, 1, scaled, storage, java.util.Objects.requireNonNull(constraints));
	}

	/** Byte distance between successive actors in the returned buffer. */
	public int paletteBytesPerInstance() {
		return paletteStride;
	}

	private GpuPose(ByteBuffer skeleton, int instances, boolean scaled, boolean storage) {
		this(skeleton, instances, scaled, storage, null);
	}

	private GpuPose(ByteBuffer skeleton, int instances, boolean scaled, boolean storage, ByteBuffer constraints) {
		if (instances < 1 || instances > MAX_INSTANCES) {
			throw new IllegalArgumentException("Expected 1..128 pose instances");
		}
		this.instances = instances;
		localStride = scaled ? SCALED_LOCAL_STRIDE : LOCAL_STRIDE;
		count = skeleton.remaining() / SKELETON_STRIDE;
		int limit = storage ? MAX_STORAGE_BONES : MAX_BONES;
		if (count < 1 || count > limit || !validBuffer(skeleton, count * SKELETON_STRIDE)) {
			throw new IllegalArgumentException("Expected 1.." + limit + " direct native-order bone records"
					+ (!storage && count > MAX_BONES ? " (select SSBO for large skeletons)" : ""));
		}
		levels = validateSkeleton(skeleton, count);
		boolean wide = count > MAX_BONES;
		constrained = constraints != null;
		if (constrained) {
			if (wide || !validBuffer(constraints, count * CONSTRAINT_STRIDE))
				throw new IllegalArgumentException("Expected 1..128 native-order constraint records");
			validateConstraints(constraints, count);
		}
		paletteStride = storage ? count * PALETTE_STRIDE : PALETTE_BYTES;
		buffers = new int[4 + (instances > 1 ? 1 : 0) + (wide || constrained ? 1 : 0)];
		previous = new int[buffers.length];
		offsets = new long[buffers.length];
		sizes = new long[buffers.length];
		if (!supported()) {
			throw new IllegalStateException("GPU poses require OpenGL 4.3 or equivalent ARB extensions");
		}
		if ((long) instances * paletteStride > glGetInteger64(GL_MAX_SHADER_STORAGE_BLOCK_SIZE)) {
			throw new IllegalArgumentException("Pose palette exceeds the device's SSBO block size. Split this batch.");
		}
		if (!storage && instances > 1 && PALETTE_BYTES % glGetInteger(GL_UNIFORM_BUFFER_OFFSET_ALIGNMENT) != 0) {
			throw new IllegalStateException("Pose palette stride incompatible with uniform range alignment");
		}
		int old = glGetInteger(GL_SHADER_STORAGE_BUFFER_BINDING);
		try {
			program = compileProgram(instances > 1, scaled, storage, wide, constrained);
			allocate(0, count * SKELETON_STRIDE, GL_STATIC_DRAW);
			glBufferSubData(GL_SHADER_STORAGE_BUFFER, 0L, skeleton);
			allocate(1, instances * count * localStride, GL_STREAM_DRAW);
			allocate(2, instances * count * HISTORY_STRIDE, GL_DYNAMIC_COPY);
			allocate(3, instances * paletteStride, GL_DYNAMIC_COPY);
			if (constrained) {
				allocate(4, constraints.remaining(), GL_STATIC_DRAW);
				glBufferSubData(GL_SHADER_STORAGE_BUFFER, 0L, constraints);
			}
			if (instances > 1) {
				allocate(4, instances * STEP_STRIDE, GL_STREAM_DRAW);
			}
			if (wide) {
				var schedule = schedule(skeleton);
				int scratch = scaled ? instances * count * Integer.BYTES : 0;
				allocate(buffers.length - 1, schedule.remaining() + scratch, scaled ? GL_DYNAMIC_COPY : GL_STATIC_DRAW);
				glBufferSubData(GL_SHADER_STORAGE_BUFFER, 0L, schedule);
			}
		} catch (RuntimeException | Error failure) {
			close();
			throw failure;
		} finally {
			glBindBuffer(GL_SHADER_STORAGE_BUFFER, old);
		}
	}

	// A stable counting sort by depth. Parents need not be contiguous or depth sorted.
	// [levels+1 absolute offsets][count original IDs][optional per-actor visibility scratch]
	private ByteBuffer schedule(ByteBuffer skeleton) {
		int[] offsets = new int[levels + 1];
		int firstDepth = skeleton.position() + 44;
		for (int i = 0; i < count; i++) {
			offsets[1 + skeleton.getInt(firstDepth + i * SKELETON_STRIDE)]++;
		}
		offsets[0] = levels + 1;
		for (int i = 1; i <= levels; i++) offsets[i] += offsets[i - 1];
		var bytes = ByteBuffer.allocateDirect(offsets[levels] * Integer.BYTES).order(ByteOrder.nativeOrder());
		var words = bytes.asIntBuffer();
		words.put(offsets);
		for (int i = 0; i < count; i++) {
			int depth = skeleton.getInt(firstDepth + i * SKELETON_STRIDE);
			words.put(offsets[depth]++, i);
		}
		return bytes;
	}

	private static boolean validBuffer(ByteBuffer data, int size) {
		return data.isDirect() && data.order() == ByteOrder.nativeOrder() && data.remaining() == size;
	}

	private static int validateSkeleton(ByteBuffer data, int count) {
		int levels = 0;
		for (int i = 0; i < count; i++) {
			int base = data.position() + i * SKELETON_STRIDE;
			int parent = data.getInt(base + 12);
			int depth = data.getInt(base + 44);
			if (parent < -1 || parent >= i) {
				throw new IllegalArgumentException("Invalid parent for bone " + i);
			}
			int expected = parent < 0 ? 0 : data.getInt(data.position() + parent * SKELETON_STRIDE + 44) + 1;
			if (depth != expected) {
				throw new IllegalArgumentException("Invalid depth for bone " + i);
			}
			for (int offset = 0; offset < 44; offset += 4) {
				if (offset == 12) {
					continue;
				}
				float value = data.getFloat(base + offset);
				if (!Float.isFinite(value) || (offset >= 28 && value < 0) || (offset == 28 && value > 1.4f)) {
					throw new IllegalArgumentException("Invalid bone " + i + " field at byte " + offset);
				}
			}
			levels = Math.max(levels, depth + 1);
		}
		return levels;
	}

	private static void validateConstraints(ByteBuffer input, int bones) {
		for (int i = 0; i < bones; i++) {
			int base = input.position() + i * CONSTRAINT_STRIDE;
			for (int offset = 0; offset < CONSTRAINT_STRIDE; offset += 4) {
				if (offset == 32 || offset == 48) {
					int other = input.getInt(base + offset);
					if (other < -1 || other >= bones || other == i)
						throw new IllegalArgumentException("Invalid link neighbor on bone " + i);
					continue;
				}
				float v = input.getFloat(base + offset);
				if (!Float.isFinite(v) || Math.abs(v) > 1e5f)
					throw new IllegalArgumentException("Invalid constraint on bone " + i);
			}
			for (int offset : new int[]{12, 16, 20, 24, 28, 36, 40, 44, 52, 56, 60, 76, 80, 84, 88, 112, 116, 120, 156})
				if (input.getFloat(base + offset) < 0)
					throw new IllegalArgumentException("Negative constraint size or coefficient");
			for (int offset : new int[]{32, 48})
				if (input.getFloat(base + offset + 4) > input.getFloat(base + offset + 8))
					throw new IllegalArgumentException("Inverted link range");
		}
	}

	private void allocate(int slot, int bytes, int usage) {
		buffers[slot] = glGenBuffers();
		glBindBuffer(GL_SHADER_STORAGE_BUFFER, buffers[slot]);
		glBufferData(GL_SHADER_STORAGE_BUFFER, bytes, usage);
		if (glGetBufferParameteri(GL_SHADER_STORAGE_BUFFER, GL_BUFFER_SIZE) != bytes) {
			throw new IllegalStateException("Could not allocate pose buffer " + slot);
		}
	}

	/**
	 * Uploads one local record per bone: XYZ Euler angles in radians (ZYX composition) and
	 * translation in blocks, each padded to four floats, then four 32-bit application words.
	 * The scaled variants of both palette modes add scale and descendant visibility.
	 * Motion is the actor's displacement since the last solve, expressed in model axes.
	 * Reset on a discontinuity. A zero time step freezes simulation.
	 *
	 * @return borrowed GL buffer of std140 (mat4, mat3, uvec4) records. Storage palettes
	 * hold exactly count records. Uniform palettes pad to 128. Valid until next solve or close.
	 */
	public int solve(ByteBuffer locals, float seconds, float moveX, float moveY, float moveZ, boolean reset) {
		return solve(locals, seconds, moveX, moveY, moveZ, 0, reset);
	}

	/**
	 * Rotates previous spring state about +Y into current model axes before applying displacement.
	 * Pass the change of frame in radians. Paused steps ignore both yaw and displacement.
	 */
	public int solve(ByteBuffer locals, float seconds, float moveX, float moveY, float moveZ, float yawRadians, boolean reset) {
		return solveOne(locals, seconds, moveX, moveY, moveZ, yawRadians, reset, true, true);
	}

	/** Inactive poses follow animation exactly. Reactivation starts with clean history. */
	public int solveConstrained(ByteBuffer locals, float seconds, float moveX, float moveY, float moveZ,
			float yawRadians, boolean reset, boolean active, boolean collisions) {
		if (!constrained) throw new IllegalStateException("No visual constraints installed");
		return solveOne(locals, seconds, moveX, moveY, moveZ, yawRadians, reset, active, collisions);
	}

	private int solveOne(ByteBuffer locals, float seconds, float moveX, float moveY, float moveZ,
			float yawRadians, boolean reset, boolean active, boolean collisions) {
		if (program == 0) {
			throw new IllegalStateException("GPU pose was closed");
		}
		if (instances != 1 || !validBuffer(locals, count * localStride) || !Float.isFinite(seconds) || seconds < 0
				|| !Float.isFinite(moveX) || !Float.isFinite(moveY) || !Float.isFinite(moveZ) || !Float.isFinite(yawRadians)) {
			throw new IllegalArgumentException("Invalid local pose or simulation step");
		}
		int buffer = dispatch(locals, null, seconds, moveX, moveY, moveZ, yawRadians, reset || !active, collisions);
		if (!active) initialized = false;
		return buffer;
	}

	/**
	 * For multi-instance poses, concatenate the local records in slot order. Each 32-byte step
	 * contains float displacement XYZ and elapsed seconds, a reset int (0/1) and 12 bytes of padding.
	 * For uniform palettes bind a PALETTE_BYTES range per slot. For storage palettes bind the
	 * entire buffer and address records by slot * boneCount + bone.
	 */
	public int solveBatch(ByteBuffer locals, ByteBuffer steps) {
		if (program == 0) {
			throw new IllegalStateException("GPU pose was closed");
		}
		if (instances == 1 || !validBuffer(locals, instances * count * localStride)
				|| !validBuffer(steps, instances * STEP_STRIDE)) {
			throw new IllegalArgumentException("Expected one local pose and one step per instance");
		}
		for (int base = steps.position(); base < steps.limit(); base += STEP_STRIDE) {
			float seconds = steps.getFloat(base + 12);
			int reset = steps.getInt(base + 16);
			if (!Float.isFinite(steps.getFloat(base)) || !Float.isFinite(steps.getFloat(base + 4))
					|| !Float.isFinite(steps.getFloat(base + 8)) || !Float.isFinite(seconds)
					|| seconds < 0 || (reset != 0 && reset != 1)) {
				throw new IllegalArgumentException("Invalid batch simulation step");
			}
		}
		return dispatch(locals, steps, 0, 0, 0, 0, 0, false, false);
	}

	private int dispatch(ByteBuffer locals, ByteBuffer steps, float seconds, float moveX, float moveY, float moveZ,
			float yawRadians, boolean reset, boolean collisions) {
		int oldProgram = glGetInteger(GL_CURRENT_PROGRAM);
		int old = glGetInteger(GL_SHADER_STORAGE_BUFFER_BINDING);
		for (int i = 0; i < buffers.length; i++) {
			previous[i] = glGetIntegeri(GL_SHADER_STORAGE_BUFFER_BINDING, i);
			if (previous[i] != 0) {
				offsets[i] = glGetInteger64i(GL_SHADER_STORAGE_BUFFER_START, i);
				sizes[i] = glGetInteger64i(GL_SHADER_STORAGE_BUFFER_SIZE, i);
			}
		}
		try {
			glBindBuffer(GL_SHADER_STORAGE_BUFFER, buffers[1]);
			glBufferSubData(GL_SHADER_STORAGE_BUFFER, 0L, locals);
			if (steps != null) {
				glBindBuffer(GL_SHADER_STORAGE_BUFFER, buffers[4]);
				glBufferSubData(GL_SHADER_STORAGE_BUFFER, 0L, steps);
			}
			for (int i = 0; i < buffers.length; i++) {
				glBindBufferBase(GL_SHADER_STORAGE_BUFFER, i, buffers[i]);
			}
			glUseProgram(program);
			glUniform3i(0, count, levels, reset || !initialized ? 1 : 0);
			if (constrained) glUniform1i(3, collisions ? 1 : 0);
			if (steps == null) {
				glUniform4f(1, moveX, moveY, moveZ, seconds);
				glUniform1f(2, yawRadians);
			}
			glDispatchCompute(instances, 1, 1);
			// Later draws read the palette as uniforms. The next dispatch also consumes tip history.
			glMemoryBarrier(GL_UNIFORM_BARRIER_BIT | GL_SHADER_STORAGE_BARRIER_BIT | GL_BUFFER_UPDATE_BARRIER_BIT);
			initialized = true;
			return buffers[3];
		} finally {
			glUseProgram(oldProgram);
			for (int i = 0; i < buffers.length; i++) {
				if (previous[i] != 0 && sizes[i] > 0) {
					glBindBufferRange(GL_SHADER_STORAGE_BUFFER, i, previous[i], offsets[i], sizes[i]);
				} else {
					glBindBufferBase(GL_SHADER_STORAGE_BUFFER, i, previous[i]);
				}
			}
			glBindBuffer(GL_SHADER_STORAGE_BUFFER, old);
		}
	}

	private static int compileProgram(boolean batch, boolean scaled, boolean storage, boolean wide, boolean constrained) {
		String source;
		try (var in = GpuPose.class.getResourceAsStream("/assets/flywheel/pose/solve.comp")) {
			if (in == null) {
				throw new IllegalStateException("Missing GPU pose shader");
			}
			source = new String(in.readAllBytes(), StandardCharsets.UTF_8);
			if (constrained) {
				try (var extra = GpuPose.class.getResourceAsStream("/assets/flywheel/pose/constraints.glsl")) {
					if (extra == null) throw new IllegalStateException("Missing GPU constraints shader");
					source = source.replace("// OPTIONAL_CONSTRAINTS", new String(extra.readAllBytes(), StandardCharsets.UTF_8));
				}
			}
		} catch (IOException e) {
			throw new IllegalStateException("Cannot load GPU pose shader", e);
		}
		if (!GL.getCapabilities().OpenGL43) {
			source = source.replace("#version 430 core", """
					#version 330 core
					#extension GL_ARB_compute_shader : require
					#extension GL_ARB_shader_storage_buffer_object : require
					#extension GL_ARB_shading_language_420pack : require
					#extension GL_ARB_explicit_uniform_location : require
					""");
		}
		if (batch || scaled || storage || constrained) {
			int header = source.indexOf('\n') + 1;
			source = source.substring(0, header) + (batch ? "#define BATCHED\n" : "")
					+ (scaled ? "#define SCALED\n" : "") + (storage ? "#define COMPACT\n" : "")
					+ (wide ? "#define WIDE\n" : "") + (constrained ? "#define CONSTRAINED\n" : "") + source.substring(header);
		}
		int shader = glCreateShader(GL_COMPUTE_SHADER);
		int result = 0;
		try {
			glShaderSource(shader, source);
			glCompileShader(shader);
			if (glGetShaderi(shader, GL_COMPILE_STATUS) == GL_FALSE) {
				throw new IllegalStateException("GPU pose compile failed: " + glGetShaderInfoLog(shader));
			}
			result = glCreateProgram();
			glAttachShader(result, shader);
			glLinkProgram(result);
			if (glGetProgrami(result, GL_LINK_STATUS) == GL_FALSE) {
				throw new IllegalStateException("GPU pose link failed: " + glGetProgramInfoLog(result));
			}
			return result;
		} catch (RuntimeException | Error failure) {
			if (result != 0) {
				glDeleteProgram(result);
			}
			throw failure;
		} finally {
			glDeleteShader(shader);
		}
	}

	@Override
	public void close() {
		if (program == 0) {
			return;
		}
		glDeleteProgram(program);
		program = 0;
		for (int buffer : buffers) {
			glDeleteBuffers(buffer);
		}
	}
}
