package dev.engine_room.flywheel.protectedprobe;

import static org.lwjgl.opengl.GL33C.*;

import java.util.Arrays;

import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import dev.engine_room.flywheel.backend.engine.TextureBinder;

/** One pair per client frame. No screenshots, query reads or clears in the timed interval. */
public final class DrawTiming {
	/** One render-thread counter per probe. Count actual submissions, including unexpected fallbacks. */
	public static final class Counter {
		int calls, emitted;

		public void draw(int count) {
			calls++;
			emitted += count;
		}

		void reset() {
			calls = emitted = 0;
		}
	}

	private final Counter counter;
	static final int WARM = 20;
	static final int SAMPLES = 120;
	private static final int RING = 8;
	private final String kind;
	private final int size;
	private final long[][] cpu = new long[2][SAMPLES], gpu = new long[2][SAMPLES];
	private final int[][] queries = new int[2][2 * RING];
	private final int warmup;
	private int cursor, coverage, checks;
	private String layout;

	DrawTiming(String kind, int size, Counter counter) {
		this(kind, size, counter, WARM);
	}

	public DrawTiming(String kind, int size, Counter counter, int warmup) {
		if (warmup < 2) throw new IllegalArgumentException("Two warmup checks required");
		this.warmup = warmup;
		this.cursor = -warmup;
		this.counter = counter;
		this.kind = kind;
		this.size = size;
		for (int[] side : queries) glGenQueries(side);
	}

	@FunctionalInterface
	public interface Replay {
		void draw() throws Throwable;
	}

	public boolean next(RenderTarget target, Replay baseline, Replay grouped, int expectedHost, int expectedGroup, String layout) throws Throwable {
		if (cursor >= RING) collect(cursor - RING);
		boolean check = cursor == -warmup || cursor == -1 || cursor == SAMPLES - 1 || cursor > 0 && cursor % 24 == 0;
		int[] firstColor = null, firstDepth = null;
		for (int order = 0; order < 2; order++) {
			// AB then BA. Adjacent pairs have opposite first-use, cache and scheduling bias.
			int side = (cursor & 1) ^ order;
			var run = side == 0 ? baseline : grouped;
			RenderSystem.getDevice().createCommandEncoder().clearColorAndDepthTextures(target.getColorTexture(), 0,
					target.getDepthTexture(), 1);
			// Blaze3D ends clearColorAndDepthTextures on FBO zero. BonePipeline consumes the
			// currently bound target, whereas the item path opens a new render pass.
			if ("ysm".equals(kind)) TextureBinder.bindRenderTarget(target);
			counter.reset();
			if (cursor < 0) {
				run.draw();
			} else {
				int slot = 2 * (cursor % RING);
				glQueryCounter(queries[side][slot], GL_TIMESTAMP);
				long start = System.nanoTime();
				run.draw();
				cpu[side][cursor] = System.nanoTime() - start;
				glQueryCounter(queries[side][slot + 1], GL_TIMESTAMP);
			}
			int expected = side == 0 ? expectedHost : expectedGroup;
			if (counter.calls != expected || counter.emitted != ("tacz".equals(kind) ? size : expected))
				throw new AssertionError(kind + " side=" + side + " calls=" + counter.calls + " instances=" + counter.emitted);
			if (check) {
				var color = read(target, false);
				var depth = read(target, true);
				if (order == 0) {
					firstColor = color;
					firstDepth = depth;
				} else {
					int mismatch = Arrays.mismatch(color, firstColor);
					int z = Arrays.mismatch(depth, firstDepth);
					if (mismatch >= 0 || z >= 0)
						throw new AssertionError(kind + " A/B difference size=" + size + " rgba=" + mismatch + " depth=" + z);
					coverage = 0;
					for (int pixel : color) if (pixel != 0) coverage++;
					if (coverage < 32 * size) throw new AssertionError("Empty " + kind + " target " + coverage);
					checks++;
				}
			}
		}
		if (++cursor < SAMPLES) return false;
		for (int i = SAMPLES - RING; i < SAMPLES; i++) collect(i);
		for (int[] side : queries) glDeleteQueries(side);
		this.layout = layout;
		return true;
	}

	/** Attach once, outside both measured intervals. Includes only storage specific to this path. */
	void memory(String fields) {
		if (cursor != SAMPLES) throw new AssertionError("Incomplete memory sample");
		layout += " " + fields;
	}

	public void report(RenderTarget target) {
		if (cursor != SAMPLES) throw new AssertionError("Incomplete A/B timing");
		LogUtils.getLogger().info("SUBMISSION_PASS kind={} size={} resolution={}x{} pairs={} warm={} exactRGBAandDepth={} pixels={} {} "
						+ "cpuNs={} gpuNs={} cpuPairedDeltaNs={} gpuPairedDeltaNs={}",
				kind, size, target.width, target.height, SAMPLES, warmup, checks, coverage, layout,
				stats(cpu), stats(gpu), delta(cpu), delta(gpu));
	}

	private void collect(int index) {
		for (int side = 0; side < 2; side++) {
			int slot = 2 * (index % RING);
			long elapsed = glGetQueryObjectui64(queries[side][slot + 1], GL_QUERY_RESULT)
					- glGetQueryObjectui64(queries[side][slot], GL_QUERY_RESULT);
			if (elapsed <= 0 || cpu[side][index] <= 0) throw new AssertionError("Invalid timer");
			gpu[side][index] = elapsed;
		}
	}

	static String stats(long[][] pair) {
		return "host/" + percentiles(pair[0].clone()) + ",flywheel/" + percentiles(pair[1].clone());
	}

	static String percentiles(long[] values) {
		Arrays.sort(values);
		return values[SAMPLES / 2] + "/" + values[(SAMPLES * 95 - 1) / 100];
	}

	static long delta(long[][] values) {
		long[] differences = new long[SAMPLES];
		for (int i = 0; i < SAMPLES; i++) differences[i] = values[1][i] - values[0][i];
		Arrays.sort(differences);
		return differences[SAMPLES / 2];
	}

	private static int[] read(RenderTarget target, boolean depth) {
		int old = glGetInteger(GL_TEXTURE_BINDING_2D);
		int[] pixels = new int[target.width * target.height];
		try {
			var texture = depth ? target.getDepthTexture() : target.getColorTexture();
			glBindTexture(GL_TEXTURE_2D, ((GlTexture) texture).glId());
			glGetTexImage(GL_TEXTURE_2D, 0, depth ? GL_DEPTH_COMPONENT : GL_RGBA, depth ? GL_FLOAT : GL_UNSIGNED_BYTE, pixels);
			return pixels;
		} finally {
			glBindTexture(GL_TEXTURE_2D, old);
		}
	}
}
