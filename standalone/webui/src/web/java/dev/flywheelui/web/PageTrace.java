package dev.flywheelui.web;

/**
 * Optional counters owned by the page thread. The outer wall intervals include the
 * corresponding nested bridge/callback measurements. They must not be added together.
 */
public final class PageTrace {
	private long mark, eventStart;
	private long eventEnd;
	private long dispatch, checkpoint, style, layout, emit, paint, measure, raster, submit;
	private int commands, measures, layouts, visits, painted, passes;

	public record Sample(long dispatch, long checkpoint, long style, long layout, long emit,
			long paint, long measure, long raster, long submit, int commands, int measures,
			int layouts, int visits, int painted, int passes) {}

	public void reset() {
		dispatch = checkpoint = style = layout = emit = paint = measure = raster = submit = 0;
		commands = measures = layouts = visits = painted = passes = 0;
	}

	public Sample sample() {
		return new Sample(dispatch, checkpoint, style, layout, emit, paint, measure, raster, submit,
				commands, measures, layouts, visits, painted, passes);
	}

	void startEvent() {
		eventEnd = 0;
		eventStart = System.nanoTime();
	}

	void endEvent() {
		long now = System.nanoTime();
		dispatch += now - eventStart;
		if (eventEnd != 0) checkpoint += now - eventEnd;
	}

	void step(int stage, int count) {
		long now = System.nanoTime();
		switch (stage) {
			case 0 -> passes++;
			case 1 -> { style += now - mark; visits += count; }
			case 2 -> { layout += now - mark; layouts += count; }
			case 3 -> { emit += now - mark; painted += count; }
			case 4 -> { eventEnd = now; return; }
			default -> throw new IllegalArgumentException("Unknown page phase");
		}
		mark = now;
	}

	void command(long start) {
		commands++;
		paint += System.nanoTime() - start;
	}

	void measurement(long start) {
		measures++;
		measure += System.nanoTime() - start;
	}

	void prepared(long start) { raster += System.nanoTime() - start; }
	void submitted(long start) { submit += System.nanoTime() - start; }
}
