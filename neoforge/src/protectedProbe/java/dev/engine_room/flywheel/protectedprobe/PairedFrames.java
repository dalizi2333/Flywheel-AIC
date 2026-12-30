package dev.engine_room.flywheel.protectedprobe;

import static org.lwjgl.opengl.GL33C.*;

import com.mojang.logging.LogUtils;

/** Alternating production-target submissions. No FBO reads or synchronous occlusion queries within these frames. */
public final class PairedFrames {
	private static final int PAIRS = DrawTiming.SAMPLES;
	private static final int RING = 16;
	private final int warmup;
	private final boolean reverse;
	private final boolean idleBaseline;
	private final long[][] wall = new long[2][PAIRS];
	private final long[][] gpu = new long[2][PAIRS];
	private final int[] queries = new int[RING * 2];
	private int frame;
	private boolean started;
	private long start;

	public PairedFrames(int warmup, boolean reverse) {
		this(warmup, reverse, false);
	}

	/** A cache hit may issue no GPU commands. Keep below-resolution deltas in that distribution. */
	public static PairedFrames atlas(int warmup, boolean reverse) {
		return new PairedFrames(warmup, reverse, true);
	}

	private PairedFrames(int warmup, boolean reverse, boolean idleBaseline) {
		this.idleBaseline = idleBaseline;
		if (warmup < 1) throw new IllegalArgumentException("Expected warmup frames");
		this.warmup = warmup;
		this.frame = -2 * warmup;
		this.reverse = reverse;
		glGenQueries(queries);
	}

	boolean active() {
		return started;
	}

	public boolean done() {
		return frame == PAIRS * 2;
	}

	public boolean grouped() {
		return side(frame) != 0;
	}

	public boolean nextGrouped() {
		return frame + 1 < PAIRS * 2 && side(frame + 1) != 0;
	}

	// AB then BA, or BA then AB. The order is fixed for the whole frame.
	private int side(int index) {
		return (index ^ (index >> 1) ^ (reverse ? 1 : 0)) & 1;
	}

	public void begin() {
		if (started || done()) throw new AssertionError("Overlapping frame timers");
		started = true;
		if (frame >= RING) collect(frame - RING);
		if (frame >= 0) {
			glQueryCounter(queries[(frame % RING) * 2], GL_TIMESTAMP);
			start = System.nanoTime();
		}
	}

	public void end() {
		if (!started) throw new AssertionError("Missing frame timer");
		if (frame >= 0) {
			wall[side(frame)][frame / 2] = System.nanoTime() - start;
			glQueryCounter(queries[(frame % RING) * 2 + 1], GL_TIMESTAMP);
		}
		started = false;
		if (++frame < PAIRS * 2) return;
		for (int i = frame - RING; i < frame; i++) collect(i);
		glDeleteQueries(queries);
	}

	public void report(String name, int size, int baselineDraws, int groupedDraws) {
		if (!done()) throw new AssertionError("Incomplete frame timing");
		int faster = 0;
		for (int i = 0; i < PAIRS; i++) if (gpu[1][i] < gpu[0][i]) faster++;
		LogUtils.getLogger().info("{} size={} pairs={} perArmWarm={} draws={}/{} wallNs={} gpuNs={} wallPairedDeltaNs={} gpuPairedDeltaNs={} fasterGpuPairs={} fallback=0",
				name, size, PAIRS, warmup, baselineDraws, groupedDraws, DrawTiming.stats(wall), DrawTiming.stats(gpu),
				DrawTiming.delta(wall), DrawTiming.delta(gpu), faster);
	}

	public void reportAtlas() {
		if (!idleBaseline || !done()) throw new AssertionError("Incomplete atlas timing");
		int zeroGpuHits = 0;
		for (long value : gpu[0]) if (value == 0) zeroGpuHits++;
		LogUtils.getLogger().info("HAND_ATLAS_TIMES pairs={} perSideWarm={} cpuReady={} cpuRedraw={} gpuReady={} gpuRedraw={} "
						+ "cpuPairedDeltaNs={} gpuPairedDeltaNs={} zeroGpuHits={}",
				PAIRS, warmup, DrawTiming.percentiles(wall[0].clone()), DrawTiming.percentiles(wall[1].clone()),
				DrawTiming.percentiles(gpu[0].clone()), DrawTiming.percentiles(gpu[1].clone()),
				DrawTiming.delta(wall), DrawTiming.delta(gpu), zeroGpuHits);
	}

	private void collect(int i) {
		int slot = (i % RING) * 2;
		long elapsed = glGetQueryObjectui64(queries[slot + 1], GL_QUERY_RESULT)
				- glGetQueryObjectui64(queries[slot], GL_QUERY_RESULT);
		long minimum = idleBaseline && side(i) == 0 ? 0 : 1;
		if (elapsed < minimum || wall[side(i)][i / 2] < minimum) throw new AssertionError("Invalid frame timestamp");
		gpu[side(i)][i / 2] = elapsed;
	}
}
