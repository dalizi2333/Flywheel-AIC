package dev.engine_room.flywheel.stage;

import static org.lwjgl.opengl.GL43C.GL_FALSE;
import static org.lwjgl.opengl.GL43C.GL_QUERY_COUNTER_BITS;
import static org.lwjgl.opengl.GL43C.GL_QUERY_RESULT;
import static org.lwjgl.opengl.GL43C.GL_QUERY_RESULT_AVAILABLE;
import static org.lwjgl.opengl.GL43C.GL_RENDERER;
import static org.lwjgl.opengl.GL43C.GL_TIMESTAMP;
import static org.lwjgl.opengl.GL43C.glDeleteQueries;
import static org.lwjgl.opengl.GL43C.glGenQueries;
import static org.lwjgl.opengl.GL43C.glGetQueryObjecti;
import static org.lwjgl.opengl.GL43C.glGetQueryObjectui64;
import static org.lwjgl.opengl.GL43C.glGetQueryi;
import static org.lwjgl.opengl.GL43C.glGetString;
import static org.lwjgl.opengl.GL43C.glQueryCounter;

import java.util.Arrays;

import com.google.gson.JsonObject;

/** Opt-in render-thread timings for the page, scene and final composite. */
final class StageBench implements AutoCloseable {
	private static final int RING = 64, MARKS = 7;
	private final int frames, warmup;
	private final long[] cpu, gpu, actors, ui, cpuPaint, gpuPaint;
	private final boolean[] repainted;
	private final int[] queries;
	private final long mask;
	private int width, height, completed, waits, mark;
	private long start, previous;
	private int repaints, lightUpdates, recycled = -1;
	private long paintStart, paintNanos, drawCalls, uploadBytes;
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
		cpuPaint = new long[frames];
		repainted = new boolean[frames];
		if (Boolean.parseBoolean(System.getProperty("aic.benchGpu", "true"))) {
			int bits = glGetQueryi(GL_TIMESTAMP, GL_QUERY_COUNTER_BITS);
			if (bits <= 0) throw new IllegalStateException("No GPU timer. Use -Daic.benchGpu=false for wall timings");
			mask = -1L >>> (64 - bits);
			gpu = new long[frames];
			actors = new long[frames];
			ui = new long[frames];
			gpuPaint = new long[frames];
			queries = new int[RING * MARKS];
			glGenQueries(queries);
		} else {
			mask = 0;
			gpu = actors = ui = gpuPaint = null;
			queries = null;
		}
	}

	/** Track surface updates separately so the existing scene and compositing intervals stay comparable. */
	void beforePaint() {
		if (queries != null) {
			if (completed >= RING && recycled != completed) {
				read(completed - RING, true);
				recycled = completed;
			}
			glQueryCounter(queries[(completed % RING) * MARKS], GL_TIMESTAMP);
		}
		paintStart = System.nanoTime();
	}

	void afterPaint() {
		paintNanos = System.nanoTime() - paintStart;
		if (queries != null) glQueryCounter(queries[(completed % RING) * MARKS + 1], GL_TIMESTAMP);
	}

	/** Only begin a measured frame once a complete UI surface has arrived. */
	void begin(int w, int h, StageUi.Paint paint, boolean lightChanged) {
		if (active || completed >= warmup + frames) throw new IllegalStateException("Unexpected frame boundary");
		if (completed == 0) {
			width = w;
			height = h;
			start = previous = System.nanoTime();
		}
		if (w != width || h != height || w <= 0 || h <= 0)
			throw new IllegalStateException("Benchmark requires a fixed, nonempty framebuffer");
		active = true;
		if (completed >= warmup) {
			if (lightChanged) lightUpdates++;
			cpuPaint[completed - warmup] = paintNanos;
			if (paint != null) {
				repainted[completed - warmup] = true;
				repaints++;
				drawCalls += paint.drawCalls();
				uploadBytes += paint.uploadBytes();
			}
		}
		mark = 2;
		stamp(2);
	}

	void actors() { stamp(3); }
	void afterActors() { stamp(4); }
	void ui() { stamp(5); }
	void afterUi() { stamp(6); }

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
				&& glGetQueryObjecti(queries[base + 6], GL_QUERY_RESULT_AVAILABLE) == GL_FALSE) waits++;
		long last = timestamp(base + 6);
		long first = timestamp(base + 2);
		long actorStart = timestamp(base + 3);
		long actorEnd = timestamp(base + 4);
		long uiStart = timestamp(base + 5);
		int index = frame - warmup;
		if (index < 0) return;
		gpu[index] = (last - first) & mask;
		actors[index] = (actorEnd - actorStart) & mask;
		ui[index] = (last - uiStart) & mask;
		gpuPaint[index] = (timestamp(base + 1) - timestamp(base)) & mask;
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
		result.addProperty("uiBackend", StageUi.ID);
		result.addProperty("lightUpdates", lightUpdates);
		result.addProperty("uiRepaints", repaints);
		result.addProperty("flywheelDrawCalls", drawCalls);
		result.addProperty("flywheelBytes", uploadBytes);
		result.addProperty("gpuSamples", queries == null ? 0 : frames);
		result.addProperty("gpuRingWaits", waits);
		result.add("cpuFrameMs", stats(cpu));
		if (repaints > 0) {
			result.add("cpuUiRepaintMs", repaintStats(cpuPaint));
			if (queries != null) result.add("gpuUiRepaintMs", repaintStats(gpuPaint));
		}
		result.add("cpuUiPaintMs", stats(cpuPaint));
		if (queries != null) {
			result.add("gpuUiPaintMs", stats(gpuPaint));
			result.add("gpuFrameMs", stats(gpu));
			result.add("gpuActorsMs", stats(actors));
			result.add("gpuUiMs", stats(ui));
		}
		System.out.println("STAGE_BENCH " + result);
	}

	private JsonObject repaintStats(long[] samples) {
		long[] updates = new long[repaints];
		for (int i = 0, j = 0; i < frames; i++) {
			if (repainted[i]) updates[j++] = samples[i];
		}
		return stats(updates);
	}

	/** Sort in place after measurement. Upper percentiles use nearest ranks. */
	static JsonObject stats(long[] nanos) {
		Arrays.sort(nanos);
		int n = nanos.length;
		var result = new JsonObject();
		result.addProperty("p50", (nanos[(n - 1) / 2] + nanos[n / 2]) / 2e6);
		if (n >= 20) result.addProperty("p95", nanos[(95 * n - 1) / 100] / 1e6);
		if (n >= 100) result.addProperty("p99", nanos[(99 * n - 1) / 100] / 1e6);
		else result.addProperty("max", nanos[n - 1] / 1e6);
		return result;
	}

	@Override public void close() {
		if (queries != null) glDeleteQueries(queries);
	}
}
