package dev.engine_room.flywheel.preview;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL43C.*;

import java.nio.ByteBuffer;
import java.util.Locale;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL;

import dev.engine_room.flywheel.backend.pose.GpuPose;

/** Synthetic rigs only. Readback is confined to this verification process. */
public final class WidePoseCheck {
	private static final int SLOTS = 8;
	private static final int PREFIX = 16;

	// Parent-first but deliberately not level-sorted. The last nine bones include
	// distant descendants of four visibility cases and a chain ending at the last lane.
	private static int parent(int i, int count) {
		if (i == 0) return -1;
		return switch (count - i) {
			case 9 -> 1; // Hide descendants only.
			case 8 -> 2; // Hide geometry only.
			case 7 -> 3; // Singular parent.
			case 6 -> 4; // Hide both.
			case 5, 4 -> i - 4;
			case 3, 2, 1 -> i - 1;
			default -> i > 5 && i % 4 == 1 ? i - 1 : 0;
		};
	}

	private static ByteBuffer skeleton(int count) {
		var data = BufferUtils.createByteBuffer(PREFIX + count * GpuPose.SKELETON_STRIDE).position(PREFIX);
		for (int i = 0; i < count; i++) {
			int base = PREFIX + i * GpuPose.SKELETON_STRIDE;
			int p = parent(i, count);
			int depth = p < 0 ? 0 : data.getInt(PREFIX + p * GpuPose.SKELETON_STRIDE + 44) + 1;
			data.putFloat(base, i % 9 * .04f).putFloat(base + 4, i % 13 * .03f).putFloat(base + 8, -.2f);
			data.putInt(base + 12, p).putInt(base + 44, depth);
		}
		return data;
	}

	private static void sample(ByteBuffer locals, int count, int slot, boolean scaled, int frame) {
		for (int i = 0; i < count; i++) {
			boolean hide = scaled && frame == 1 && slot == 0;
			locals.putFloat(.02f * (i % 7)).putFloat(-.07f * (frame + 1)).putFloat(.01f * (i % 11)).putInt(0);
			locals.putFloat(i * .0001f).putFloat(slot * .03f).putFloat(-.01f).putInt(0);
			locals.putInt(i).putInt(slot).putInt(hide && (i == 2 || i == 4) ? 0 : 1).putInt(0xcafe0000 | frame);
			if (scaled) {
				locals.putFloat(hide && i == 3 ? 0 : i % 5 == 0 ? -.98f : 1.04f);
				locals.putFloat(.97f).putFloat(1.02f).putFloat(hide && (i == 1 || i == 4) ? 1 : 0);
			}
		}
	}

	private static float compare(ByteBuffer skeleton, ByteBuffer locals, ByteBuffer result,
			int count, int slot, boolean scaled) {
		int stride = scaled ? GpuPose.SCALED_LOCAL_STRIDE : GpuPose.LOCAL_STRIDE;
		Matrix4f[] world = new Matrix4f[count];
		boolean[] hideChildren = new boolean[count];
		float[] expected = new float[16];
		float max = 0;
		for (int i = 0; i < count; i++) {
			int b = PREFIX + i * GpuPose.SKELETON_STRIDE;
			int l = PREFIX + (slot * count + i) * stride;
			int out = (slot * count + i) * GpuPose.PALETTE_STRIDE;
			int p = skeleton.getInt(b + 12);
			float x = skeleton.getFloat(b), y = skeleton.getFloat(b + 4), z = skeleton.getFloat(b + 8);
			boolean hide = scaled && locals.getFloat(l + 60) != 0;
			boolean suppressed = (p >= 0 && hideChildren[p]) || (hide && locals.getInt(l + 40) == 0)
					|| (scaled && locals.getFloat(l + 48) == 0);
			hideChildren[i] = suppressed || hide;
			var pose = world[i] = new Matrix4f();
			if (!suppressed) {
				if (p >= 0) pose.set(world[p]);
				pose.translate(locals.getFloat(l + 16), locals.getFloat(l + 20), locals.getFloat(l + 24))
						.translate(x, y, z).rotateZYX(locals.getFloat(l + 8), locals.getFloat(l + 4), locals.getFloat(l));
				if (scaled) pose.scale(locals.getFloat(l + 48), locals.getFloat(l + 52), locals.getFloat(l + 56));
				pose.translate(-x, -y, -z);
			}
			pose.get(expected);
			for (int k = 0; k < 16; k++) max = Math.max(max, Math.abs(expected[k] - result.getFloat(out + 4 * k)));
			pose.normal(new Matrix3f()).get(expected);
			for (int k = 0; k < 9; k++) {
				int offset = out + 64 + (k / 3) * 16 + (k % 3) * 4;
				max = Math.max(max, Math.abs(expected[k] - result.getFloat(offset)));
			}
			if (!(max < 1e-4f)) throw new AssertionError("Matrix error " + max + " at slot " + slot + ", bone " + i);
			for (int k = 0; k < 4; k++) {
				int value = suppressed && k == 2 ? 0 : locals.getInt(l + 32 + k * 4);
				if (result.getInt(out + 112 + k * 4) != value)
					throw new AssertionError("Word " + k + " at slot " + slot + ", bone " + i);
			}
		}
		return max;
	}

	private static void verifyState(int host, int alignment, int program) {
		if (glGetInteger(GL_CURRENT_PROGRAM) != program || glGetInteger(GL_SHADER_STORAGE_BUFFER_BINDING) != 0)
			throw new AssertionError("Program or generic binding changed");
		for (int i = 0; i < SLOTS; i++) {
			if (glGetIntegeri(GL_SHADER_STORAGE_BUFFER_BINDING, i) != host
					|| glGetInteger64i(GL_SHADER_STORAGE_BUFFER_START, i) != (i + 1L) * alignment
					|| glGetInteger64i(GL_SHADER_STORAGE_BUFFER_SIZE, i) != 64)
				throw new AssertionError("SSBO range changed at " + i);
		}
		int error = glGetError();
		if (error != GL_NO_ERROR) throw new AssertionError("GL error " + error);
	}

	private static void check(int count, int slots, boolean scaled, int host, int alignment, int program) {
		var bones = skeleton(count);
		if (count > 128) {
			try (var ignored = scaled ? GpuPose.scaled(bones, slots) : new GpuPose(bones, slots)) {
				throw new AssertionError("Uniform path accepted " + count + " bones");
			} catch (IllegalArgumentException expected) {
				// A fixed 16 KiB block cannot address the tail.
			}
		}
		int stride = scaled ? GpuPose.SCALED_LOCAL_STRIDE : GpuPose.LOCAL_STRIDE;
		var locals = BufferUtils.createByteBuffer(PREFIX + count * slots * stride);
		var steps = BufferUtils.createByteBuffer(slots * GpuPose.STEP_STRIDE);
		var result = BufferUtils.createByteBuffer(count * slots * GpuPose.PALETTE_STRIDE);
		float max = 0;
		try (var pose = slots == 1 ? GpuPose.storage(bones, scaled) : GpuPose.storage(bones, slots, scaled)) {
			if (pose.paletteBytesPerInstance() != count * GpuPose.PALETTE_STRIDE)
				throw new AssertionError("Unexpected palette stride");
			for (int frame = 0; frame < 3; frame++) {
				locals.position(PREFIX);
				for (int slot = 0; slot < slots; slot++) sample(locals, count, slot, scaled, frame);
				locals.position(PREFIX);
				int buffer = slots == 1 ? pose.solve(locals, 0, 0, 0, 0, frame == 0) : pose.solveBatch(locals, steps);
				verifyState(host, alignment, program);
				glBindBuffer(GL_COPY_READ_BUFFER, buffer);
				if (glGetBufferParameteri(GL_COPY_READ_BUFFER, GL_BUFFER_SIZE) != result.capacity())
					throw new AssertionError("Expected " + result.capacity() + " palette bytes");
				glGetBufferSubData(GL_COPY_READ_BUFFER, 0, result);
				glBindBuffer(GL_COPY_READ_BUFFER, 0);
				for (int slot = 0; slot < slots; slot++)
					max = Math.max(max, compare(bones, locals, result, count, slot, scaled));
			}
		}
		verifyState(host, alignment, program);
		System.out.printf(Locale.ROOT, "WIDE_POSE_PASS bones=%d slots=%d scaled=%s bytes=%d maxError=%g%n",
				count, slots, scaled, result.capacity(), max);
	}

	private static void run() {
		int host = glGenBuffers(), program = glCreateProgram(), shader = glCreateShader(GL_COMPUTE_SHADER);
		try {
			glShaderSource(shader, "#version 430 core\nlayout(local_size_x=1) in; void main() {}");
			glCompileShader(shader);
			glAttachShader(program, shader);
			glLinkProgram(program);
			if (glGetProgrami(program, GL_LINK_STATUS) == GL_FALSE) throw new AssertionError(glGetProgramInfoLog(program));
			glUseProgram(program);
			int alignment = glGetInteger(GL_SHADER_STORAGE_BUFFER_OFFSET_ALIGNMENT);
			glBindBuffer(GL_SHADER_STORAGE_BUFFER, host);
			glBufferData(GL_SHADER_STORAGE_BUFFER, SLOTS * (long) alignment + 64, GL_STATIC_DRAW);
			for (int i = 0; i < SLOTS; i++)
				glBindBufferRange(GL_SHADER_STORAGE_BUFFER, i, host, (i + 1L) * alignment, 64);
			glBindBuffer(GL_SHADER_STORAGE_BUFFER, 0);
			for (boolean scaled : new boolean[]{false, true}) {
				for (int count : new int[]{21, 128, 129, 573, 1157})
					check(count, 1, scaled, host, alignment, program);
				check(21, 2, scaled, host, alignment, program);
				check(573, 2, scaled, host, alignment, program);
			}
		} finally {
			glUseProgram(0);
			glDeleteProgram(program);
			glDeleteShader(shader);
			glDeleteBuffers(host);
		}
	}

	public static void main(String[] args) {
		if (!glfwInit()) throw new IllegalStateException("GLFW unavailable");
		try {
			glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
			glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 4);
			glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3);
			glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
			long window = glfwCreateWindow(16, 16, "Wide pose", 0, 0);
			if (window == 0) throw new IllegalStateException("OpenGL 4.3 required");
			glfwMakeContextCurrent(window);
			GL.createCapabilities();
			System.out.println(glGetString(GL_RENDERER) + " / " + glGetString(GL_VERSION));
			run();
		} finally {
			glfwTerminate();
		}
	}
}
