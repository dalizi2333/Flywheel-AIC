package dev.engine_room.flywheel.protectedprobe;

import static org.lwjgl.opengl.GL33C.*;

import com.mojang.logging.LogUtils;

/** Alternating production-target submissions. No FBO reads or synchronous occlusion queries within these frames. */
final class FrameTiming {
	private static final int PAIRS = DrawTiming.SAMPLES;
	private static final int WARM = 2 * DrawTiming.WARM;
	private static final int RING = 16;
	final int size;
	private final long[][] wall = new long[2][PAIRS];
	private final long[][] gpu = new long[2][PAIRS];
	private final int[] queries = new int[RING * 2];
	private int frame = -WARM;
	private boolean started;
	private long start;
	private int guns, avatars;

	FrameTiming(int size) {
		this.size = size;
		glGenQueries(queries);
	}

	boolean done() {
		return frame == PAIRS * 2;
	}

	boolean grouped() {
		return side(frame) != 0;
	}

	// One method per real frame. Alternate which side leads each pair.
	private static int side(int frame) {
		return (frame ^ (frame >> 1)) & 1;
	}

	void begin() {
		if (started || done()) throw new AssertionError("Overlapping frame timers");
		guns = avatars = 0;
		started = true;
		if (frame >= RING) collect(frame - RING);
		if (frame >= 0) {
			glQueryCounter(queries[(frame % RING) * 2], GL_TIMESTAMP);
			start = System.nanoTime();
		}
	}

	void drawn(boolean gun) {
		int calls = gun ? (grouped() ? 1 : size) : (grouped() ? 2 * size + 1 : 3 * size);
		if (!started || SubmissionProbe.calls != calls || SubmissionProbe.emitted != (gun ? size : calls))
			throw new AssertionError("Unexpected frame draw count gun=" + gun + " grouped=" + grouped()
					+ " calls=" + SubmissionProbe.calls + " instances=" + SubmissionProbe.emitted);
		if (gun) guns++;
		else avatars++;
	}

	void end() {
		if (!started || guns != 1 || avatars != 1)
			throw new AssertionError("Frame path changed: frame=" + frame + " guns=" + guns + " avatars=" + avatars);
		if (frame >= 0) {
			wall[side(frame)][frame / 2] = System.nanoTime() - start;
			glQueryCounter(queries[(frame % RING) * 2 + 1], GL_TIMESTAMP);
		}
		started = false;
		if (++frame < PAIRS * 2) return;
		for (int i = frame - RING; i < frame; i++) collect(i);
		glDeleteQueries(queries);
		SubmissionActors.release();
		int faster = 0;
		for (int i = 0; i < PAIRS; i++) if (gpu[1][i] < gpu[0][i]) faster++;
		LogUtils.getLogger().info("SUBMISSION_FRAME_PASS size={} pairs={} perArmWarm={} draws={}/{} wallNs={} gpuNs={} wallPairedDeltaNs={} gpuPairedDeltaNs={} fasterGpuPairs={} fallback=0",
				size, PAIRS, DrawTiming.WARM, 4 * size, 2 * size + 2, DrawTiming.stats(wall), DrawTiming.stats(gpu),
				DrawTiming.delta(wall), DrawTiming.delta(gpu), faster);
	}

	private void collect(int i) {
		int slot = (i % RING) * 2;
		long elapsed = glGetQueryObjectui64(queries[slot + 1], GL_QUERY_RESULT)
				- glGetQueryObjectui64(queries[slot], GL_QUERY_RESULT);
		if (elapsed <= 0 || wall[side(i)][i / 2] <= 0) throw new AssertionError("Invalid frame timestamp");
		gpu[side(i)][i / 2] = elapsed;
	}
}
