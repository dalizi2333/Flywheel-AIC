package dev.engine_room.flywheel.protectedprobe;

/** Checks the combined world gun and YSM draw counts in both arms of the same timing experiment. */
final class FrameTiming {
	final int size;
	private final PairedFrames frames = new PairedFrames(DrawTiming.WARM, false);
	private int guns, avatars;

	FrameTiming(int size) {
		this.size = size;
	}

	boolean done() {
		return frames.done();
	}

	boolean grouped() {
		return frames.grouped();
	}

	void begin() {
		guns = avatars = 0;
		frames.begin();
	}

	void drawn(boolean gun) {
		int calls = gun ? (grouped() ? 1 : size) : (grouped() ? 2 * size + 1 : 3 * size);
		if (!frames.active() || SubmissionProbe.COUNTER.calls != calls || SubmissionProbe.COUNTER.emitted != (gun ? size : calls))
			throw new AssertionError("Unexpected frame draw count gun=" + gun + " grouped=" + grouped()
					+ " calls=" + SubmissionProbe.COUNTER.calls + " instances=" + SubmissionProbe.COUNTER.emitted);
		if (gun) guns++;
		else avatars++;
	}

	void end() {
		if (guns != 1 || avatars != 1)
			throw new AssertionError("Frame path changed: guns=" + guns + " avatars=" + avatars);
		frames.end();
		if (done()) {
			SubmissionActors.release();
			frames.report("SUBMISSION_FRAME_PASS", size, 4 * size, 2 * size + 2);
		}
	}
}
