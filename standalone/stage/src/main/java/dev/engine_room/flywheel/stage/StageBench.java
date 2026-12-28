package dev.engine_room.flywheel.stage;

import static org.lwjgl.opengl.GL43C.*;

import java.util.Arrays;

import com.google.gson.JsonObject;

/** Opt-in, render-thread timings. CEF's separate GPU context is outside the timestamp range. */
final class StageBench implements AutoCloseable {
	private static final int RING = 64, MARKS = 5;
	private final int frames, warmup;
	private final long[] cpu, gpu, actors, ui;
	private final int[] queries;
	private final long mask;
	private int width, height, completed, uploads, waits, mark;
	private long start, previous, bytes;
	private boolean active;

	static boolean enabled() {
		return Integer.parseInt(System.getProperty("aic.bench", "0")) != 0;
	}

	static StageBench open() {
		return enabled() ? new StageBench() : null;
	}

	private StageBench() {
		frames = Integer.parseInt(System.getProperty("aic.bench"));
		warmup = Integer.parseInt(System.getProperty("aic.warmup", "512"));
		if (frames < 1 || frames > 1_000_000 || warmup < 0 || warmup > 1_000_000)
			throw new IllegalArgumentException("Expected aic.bench=1..1000000 and aic.warmup=0..1000000");
		cpu = new long[frames];
		if (Boolean.parseBoolean(System.getProperty("aic.benchGpu", "true"))) {
			int bits = glGetQueryi(GL_TIMESTAMP, GL_QUERY_COUNTER_BITS);
			if (bits <= 0) throw new IllegalStateException("No GPU timer. Use -Daic.benchGpu=false for wall timings");
			mask = -1L >>> (64 - bits);
			gpu = new long[frames];
			actors = new long[frames];
			ui = new long[frames];
			queries = new int[RING * MARKS];
			glGenQueries(queries);
		} else {
			mask = 0;
			gpu = actors = ui = null;
			queries = null;
		}
	}

	/** Call after the CEF upload (if any), just before the first host draw. */
	void begin(int w, int h, int uploadedBytes) {
		if (active || completed >= warmup + frames) throw new IllegalStateException("Unexpected frame boundary");
		if (completed == 0) {
			width = w;
			height = h;
			start = previous = System.nanoTime();
		}
		if (w != width || h != height || w <= 0 || h <= 0)
			throw new IllegalStateException("Benchmark requires a fixed, nonempty framebuffer");
		active = true;
		if (uploadedBytes > 0 && completed >= warmup) {
			uploads++;
			bytes += uploadedBytes;
		}
		if (queries != null && completed >= RING) read(completed - RING, true);
		mark = 0;
		stamp(0);
	}

	void actors() { stamp(1); }
	void afterActors() { stamp(2); }
	void ui() { stamp(3); }
	void afterUi() { stamp(4); }

	private void stamp(int expected) {
		if (!active || queries == null) return;
		if (mark != expected) throw new IllegalStateException("Out-of-order GPU timestamp");
		glQueryCounter(queries[(completed % RING) * MARKS + mark++], GL_TIMESTAMP);
	}

	/** Measure swap-to-swap wall intervals including host work, uploads and event processing. */
	boolean end() {
		if (!active) return false;
		if (queries != null && mark != MARKS) throw new IllegalStateException("Missing GPU timestamp");
		active = false;
		long now = System.nanoTime();
		if (completed >= warmup) cpu[completed - warmup] = now - previous;
		previous = now;
		if (++completed == warmup) start = now;
		if (completed < warmup + frames) return false;
		// Read the tail only after stopping the wall clock. All earlier results are 64 frames old.
		if (queries != null) {
			for (int i = Math.max(warmup, completed - RING); i < completed; i++) read(i, false);
		}
		report(now - start);
		return true;
	}

	private void read(int frame, boolean recycling) {
		int base = frame % RING * MARKS;
		if (recycling && completed >= warmup
				&& glGetQueryObjecti(queries[base + 4], GL_QUERY_RESULT_AVAILABLE) == GL_FALSE) waits++;
		long last = timestamp(base + 4);
		long first = timestamp(base);
		long actorStart = timestamp(base + 1);
		long actorEnd = timestamp(base + 2);
		long uiStart = timestamp(base + 3);
		int index = frame - warmup;
		if (index < 0) return;
		gpu[index] = (last - first) & mask;
		actors[index] = (actorEnd - actorStart) & mask;
		ui[index] = (last - uiStart) & mask;
	}

	private long timestamp(int index) {
		return glGetQueryObjectui64(queries[index], GL_QUERY_RESULT);
	}

	private void report(long nanos) {
		var result = new JsonObject();
		result.addProperty("gpu", glGetString(GL_RENDERER));
		result.addProperty("width", width);
		result.addProperty("height", height);
		result.addProperty("warmup", warmup);
		result.addProperty("frames", frames);
		result.addProperty("elapsedMs", nanos / 1e6);
		result.addProperty("fps", frames * 1e9 / nanos);
		result.addProperty("fullUiUpload", Boolean.getBoolean("aic.fullUiUpload"));
		result.addProperty("cefUploads", uploads);
		result.addProperty("cefBytes", bytes);
		result.addProperty("cefMiBps", bytes * 1e9 / nanos / 1048576);
		result.addProperty("gpuSamples", queries == null ? 0 : frames);
		result.addProperty("gpuRingWaits", waits);
		result.add("cpuFrameMs", stats(cpu));
		if (queries != null) {
			result.add("gpuFrameMs", stats(gpu));
			result.add("gpuActorsMs", stats(actors));
			result.add("gpuUiMs", stats(ui));
		}
		System.out.println("STAGE_BENCH " + result);
	}

	private static JsonObject stats(long[] nanos) {
		Arrays.sort(nanos);
		int n = nanos.length;
		var result = new JsonObject();
		result.addProperty("p50", (nanos[(n - 1) / 2] + nanos[n / 2]) / 2e6);
		result.addProperty("p95", nanos[(95 * n - 1) / 100] / 1e6);
		return result;
	}

	@Override public void close() {
		if (queries != null) glDeleteQueries(queries);
	}
}
