import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Locale;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL;

import dev.engine_room.flywheel.backend.pose.GpuPose;

import static dev.engine_room.flywheel.backend.pose.GpuPose.PALETTE_BYTES;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL43C.*;

/**
 * Optional wall-time comparison of rigid hierarchy composition through palette binding.
 * Both paths start with the same precomputed local samples. No draws, readback or spring simulation.
 * The crowd shares a rig. Each side binds a full 16 KiB palette range per actor. The CPU uploads
 * only the aligned used prefixes in one contiguous array, with extra space reserved after it.
 * Batch throughput includes driver overhead and queue drain, not single-frame latency or game FPS.
 */
public final class PoseBench {
	private static final int FRAMES = 16;
	private static final int WARMUP = 4;
	private static final int SAMPLES = 9;
	private final int actors;
	private final int iterations;
	private final int cpuStride;
	private final ByteBuffer skeleton;
	private final ByteBuffer steps;
	private final ByteBuffer[] locals = new ByteBuffer[FRAMES];
	private final ByteBuffer output;
	private final Matrix3f normal = new Matrix3f();
	private final Matrix4f[] world;
	private final Vector3f[] pivots;
	private final int[] parents;

	public static void main(String[] args) {
		if (!glfwInit()) throw new IllegalStateException("GLFW initialization failed");
		glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
		glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, Integer.getInteger("pose.major", 4));
		glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3);
		glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
		long window = glfwCreateWindow(16, 16, "Pose benchmark", 0, 0);
		try {
			if (window == 0) throw new IllegalStateException("Requested GL context unavailable");
			glfwMakeContextCurrent(window);
			GL.createCapabilities();
			System.out.println(glGetString(GL_RENDERER) + " / " + glGetString(GL_VERSION));
			for (int actors : new int[] {1, 64}) {
				new PoseBench(23, actors).measure();
				new PoseBench(128, actors).measure();
			}
		} finally {
			if (window != 0) glfwDestroyWindow(window);
			glfwTerminate();
		}
	}

	private PoseBench(int count, int actors) {
		this.actors = actors;
		iterations = actors == 1 ? 512 : 64;
		skeleton = buffer(count * 48);
		int alignment = glGetInteger(GL_UNIFORM_BUFFER_OFFSET_ALIGNMENT);
		cpuStride = (count * 128 + alignment - 1) / alignment * alignment;
		output = buffer((actors - 1) * cpuStride + count * 128);
		steps = buffer(actors * GpuPose.STEP_STRIDE);
		for (int actor = 0; actor < actors; actor++) {
			// Zero displacement, reset flag and padding. The first dispatch initializes history.
			steps.putFloat(actor * GpuPose.STEP_STRIDE + 12, 1f / 60);
		}
		world = new Matrix4f[count];
		pivots = new Vector3f[count];
		parents = new int[count];
		for (int i = 0; i < count; i++) {
			world[i] = new Matrix4f();
			parents[i] = i == 0 ? -1 : (i - 1) / 2;
			pivots[i] = new Vector3f(i * 0.05f, i * -0.01f, i % 5);
			pivots[i].get(i * 48, skeleton);
			skeleton.putInt(i * 48 + 12, parents[i]).putInt(i * 48 + 44, 31 - Integer.numberOfLeadingZeros(i + 1));
		}
		for (int frame = 0; frame < FRAMES; frame++) {
			var data = locals[frame] = buffer(actors * count * 48);
			for (int actor = 0; actor < actors; actor++) {
				for (int i = 0; i < count; i++) {
					int base = (actor * count + i) * 48;
					float phase = (frame + i) * 0.12f + actor * 0.03f;
					new Vector3f(phase * 0.3f, phase * -0.6f, phase).get(base, data);
					new Vector3f(phase / 40, -0.14f, 0.02f).get(base + 16, data);
					data.putInt(base + 32, 0xff804020 + i).putInt(base + 36, 0xf000f0 - i).putInt(base + 40, 1);
				}
			}
		}
	}

	private void measure() {
		int ubo = glGenBuffers();
		try (var pose = new GpuPose(skeleton, actors)) {
			glBindBuffer(GL_UNIFORM_BUFFER, ubo);
			glBufferData(GL_UNIFORM_BUFFER, actors * PALETTE_BYTES, GL_STREAM_DRAW);
			var cpu = new long[SAMPLES];
			var gpu = new long[SAMPLES];
			// Alternate order to spread warmup and clock changes across both paths.
			for (int i = -WARMUP; i < SAMPLES; i++) {
				for (int pass = 0; pass < 2; pass++) {
					boolean compute = (i + pass) % 2 == 0;
					long elapsed = batch(compute, ubo, pose);
					if (i >= 0) (compute ? gpu : cpu)[i] = elapsed;
				}
			}
			System.out.printf(Locale.ROOT,
					"%d actors x %d rigid bones, median of %d x %d steps: CPU+upload %.3f us/pose, GPU solve %.3f us/pose%n",
					actors, world.length, SAMPLES, iterations, medianMicros(cpu), medianMicros(gpu));
		} finally {
			glBindBufferBase(GL_UNIFORM_BUFFER, 0, 0);
			glDeleteBuffers(ubo);
		}
	}

	private long batch(boolean compute, int ubo, GpuPose pose) {
		glFinish();
		long start = System.nanoTime();
		for (int i = 0; i < iterations; i++) {
			var data = locals[i % FRAMES];
			int palette;
			if (compute) {
				palette = actors == 1 ? pose.solve(data, 1f / 60, 0, 0, 0, false) : pose.solveBatch(data, steps);
			} else {
				for (int actor = 0; actor < actors; actor++) {
					compose(data, actor * world.length * 48, actor * cpuStride);
				}
				palette = ubo;
			}
			if (actors == 1) {
				glBindBufferBase(GL_UNIFORM_BUFFER, 0, palette);
				if (!compute) glBufferSubData(GL_UNIFORM_BUFFER, 0L, output);
			} else {
				if (!compute) {
					glBindBuffer(GL_UNIFORM_BUFFER, ubo);
					glBufferSubData(GL_UNIFORM_BUFFER, 0L, output);
				}
				for (int actor = 0; actor < actors; actor++) {
					glBindBufferRange(GL_UNIFORM_BUFFER, 0, palette, (long) actor * (compute ? PALETTE_BYTES : cpuStride), PALETTE_BYTES);
				}
			}
		}
		glFinish();
		long elapsed = System.nanoTime() - start;
		if (glGetError() != GL_NO_ERROR) throw new IllegalStateException("GL error during benchmark");
		return elapsed;
	}

	private void compose(ByteBuffer data, int localBase, int paletteBase) {
		for (int i = 0; i < world.length; i++) {
			int src = localBase + i * 48;
			int dst = paletteBase + i * 128;
			var m = world[i];
			if (parents[i] < 0) m.identity();
			else m.set(world[parents[i]]);
			var pivot = pivots[i];
			m.translate(data.getFloat(src + 16), data.getFloat(src + 20), data.getFloat(src + 24))
					.translate(pivot).rotateZYX(data.getFloat(src + 8), data.getFloat(src + 4), data.getFloat(src))
					.translate(-pivot.x, -pivot.y, -pivot.z).get(dst, output);
			normal.set(m).get3x4(dst + 64, output);
			output.putLong(dst + 112, data.getLong(src + 32)).putLong(dst + 120, data.getLong(src + 40));
		}
	}

	private double medianMicros(long[] times) {
		Arrays.sort(times);
		return times[times.length / 2] / (1000.0 * iterations * actors);
	}

	private static ByteBuffer buffer(int bytes) {
		return ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder());
	}
}
