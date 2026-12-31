package dev.engine_room.flywheel.webui;

import dev.engine_room.flywheel.api.gui.BundledPage;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.RecordComponent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.ToLongFunction;

import static dev.engine_room.flywheel.webui.WebUiProbe.check;

/**
 * Check the actual colors in separate frames before timing. Inside a sample we
 * retain the immutable worker trace and mark host boundaries without readback.
 */
final class WebUiLatency {
	private static final int WARMUP = 20;
	private static final int SAMPLES = 120;
	private static final int BUTTON_X = 745, BUTTON_Y = 410, COLOR_X = 670;
	private static final int BEVEL_X = 576, ROUND_X = 720, NAV_Y = 225;
	private static final int HOVER = 0xffd1e1de, NAV = 0xffe8ede9;
	private final Path csv;
	private final List<Sample> samples = new ArrayList<>(2 * (WARMUP + SAMPLES));
	private Step step = Step.PRESS;
	private int ordinal;
	private String action;
	private Sample current;

	private enum Step {
		PRESS, CANCEL, PRESS_AGAIN, RELEASE, BEVEL, ROUND, HOVERS, CLICKS
	}

	static final class Sample {
		private final Step mode;
		private final int id, x, y;
		private long input, drawStart, drawEnd, composite, stable;
		private int draws, frames;
		private int firstCalls, lastCalls, totalCalls;
		private long firstBytes, lastBytes, totalBytes;
		private BundledPage pending;
		private Object first, last;

		private Sample(Step mode, int id, int x, int y) {
			this.mode = mode;
			this.id = id;
			this.x = x;
			this.y = y;
		}

		static Sample functional(int index, int x, int y) {
			var sample = new Sample(Step.CLICKS, index, x, y);
			sample.start();
			return sample;
		}

		private void start() {
			input = System.nanoTime();
		}

		long finish(long post) {
			stable = post;
			check(draws > 0 && drawStart >= input && drawEnd >= drawStart
					&& composite >= drawEnd && post >= composite, "Missing presentation " + mode + " " + id);
			return post - input;
		}

		void draw(long start, long end, BundledPage page) {
			check(pending == null, "Missed the last presentation");
			pending = page;
			if (draws++ == 0) {
				drawStart = start;
				drawEnd = end;
			}
		}

		boolean present(long post) {
			frames++;
			if (pending == null) return false;
			// Fetch page-owned counters after the Post timestamp, before dirty()
			// can receive another worker batch. This does not query OpenGL.
			last = pending.timing();
			lastCalls = pending.drawCalls();
			lastBytes = pending.uploadBytes();
			pending = null;
			check(lastCalls > 0 && lastBytes > 0, "Missing page uploads");
			totalCalls += lastCalls;
			totalBytes += lastBytes;
			if (draws == 1) {
				composite = post;
				first = last;
				firstCalls = lastCalls;
				firstBytes = lastBytes;
			}
			return true;
		}

		int lastCalls() {
			return lastCalls;
		}

		long lastBytes() {
			return lastBytes;
		}

		void record(StringBuilder out, boolean functional) throws ReflectiveOperationException {
			var row = new LinkedHashMap<String, Object>();
			row.put("mode", x < 0 ? "enter" : mode == Step.HOVERS ? "hover" : "click");
			row.put("phase", functional ? "functional" : id < WARMUP ? "warmup" : "sample");
			row.put("round", functional || id < WARMUP ? id + 1 : id + 1 - WARMUP);
			row.put("x", x);
			row.put("y", y);
			row.put("input_ns", input);
			row.put("first_draw_start_ns", drawStart);
			row.put("first_draw_end_ns", drawEnd);
			row.put("first_composite_ns", composite);
			row.put("stable_composite_ns", stable);
			row.put("draws", draws);
			row.put("frames", frames);
			metrics(row, "first_", first);
			metrics(row, "last_", last);
			row.put("first_gl_draw_calls", firstCalls);
			row.put("first_upload_bytes", firstBytes);
			row.put("last_gl_draw_calls", lastCalls);
			row.put("last_upload_bytes", lastBytes);
			row.put("total_gl_draw_calls", totalCalls);
			row.put("total_upload_bytes", totalBytes);
			if (out.isEmpty()) out.append(String.join(",", row.keySet())).append('\n');
			out.append(String.join(",", row.values().stream().map(Object::toString).toList())).append('\n');
		}

		// No record reflection during measurement. Preserve the units and field
		// names of both AsyncPage.Timing and its nested PageTrace.Sample.
		private static void metrics(Map<String, Object> out, String prefix, Object trace) throws ReflectiveOperationException {
			check(trace != null && trace.getClass().isRecord(), "Missing worker profiling data");
			for (RecordComponent component : trace.getClass().getRecordComponents()) {
				Object value = component.getAccessor().invoke(trace);
				if (component.getType().isRecord()) metrics(out, prefix, value);
				else out.put(prefix + component.getName() + (component.getType() == long.class ? "_ns" : ""), value);
			}
		}
	}

	WebUiLatency(Path report, WebUiProbe.View view) {
		csv = report.resolveSibling(report.getFileName().toString().replace(".txt", "-latency.csv"));
		check(view.screen().mouseClicked(view.mouse(BUTTON_X, BUTTON_Y), false), "Press rejected");
	}

	boolean measuring() {
		return current != null;
	}

	void action(String value) {
		check(action == null, "Multiple actions from one interaction");
		action = value;
	}

	void draw(long start, long end, BundledPage page) {
		current.draw(start, end, page);
	}

	boolean present(WebUiProbe.View view, long post, boolean settled) {
		if (current != null) current.present(post);
		if (!settled) return false;
		if (step == Step.PRESS) {
			check(action == null, "Click fired on press");
			check(view.color(COLOR_X, BUTTON_Y) == 0xff346f75, "Missing :active feedback");
			step = Step.CANCEL;
			view.screen().windowActive(false);
		} else if (step == Step.CANCEL) {
			check(action == null && view.color(COLOR_X, BUTTON_Y) == 0xff275b9b, "Lost focus produced click or left :active");
			check(!view.screen().mouseReleased(view.mouse(BUTTON_X, BUTTON_Y)), "Stale release after focus loss");
			view.screen().windowActive(true);
			step = Step.PRESS_AGAIN;
			check(view.screen().mouseClicked(view.mouse(BUTTON_X, BUTTON_Y), false), "Press rejected after focus gain");
		} else if (step == Step.PRESS_AGAIN) {
			check(action == null && view.color(COLOR_X, BUTTON_Y) == 0xff346f75, "Missing :active after focus gain");
			step = Step.RELEASE;
			check(view.screen().mouseReleased(view.mouse(BUTTON_X, BUTTON_Y)), "Release rejected");
		} else if (step == Step.RELEASE) {
			check("count:2".equals(action), "Unexpected release action " + action);
			action = null;
			check(view.color(COLOR_X, BUTTON_Y) == 0xff133f46, "Missing release feedback");
			step = Step.BEVEL;
			view.hover(BEVEL_X, NAV_Y);
		} else if (step == Step.BEVEL) {
			check(view.color(BEVEL_X, NAV_Y) == HOVER && view.color(ROUND_X, NAV_Y) == NAV, "Bevel hover mismatch");
			step = Step.ROUND;
			view.hover(ROUND_X, NAV_Y);
		} else if (step == Step.ROUND) {
			check(view.color(BEVEL_X, NAV_Y) == NAV && view.color(ROUND_X, NAV_Y) == HOVER, "Round hover mismatch");
			step = Step.HOVERS;
			start(view);
		} else {
			current.finish(post);
			if (step == Step.CLICKS) {
				check(("count:" + (ordinal + 3)).equals(action), "Unexpected click action " + action);
			} else check(action == null, "Unexpected hover action " + action);
			action = null;
			samples.add(current);
			current = null;
			if (++ordinal == WARMUP + SAMPLES) {
				if (step == Step.CLICKS) {
					// The final even count must have restored the original button.
					check(view.color(COLOR_X, BUTTON_Y) == 0xff133f46, "Wrong color after click series");
					write(csv, samples, false);
					return true;
				}
				step = Step.CLICKS;
				ordinal = 0;
			}
			start(view);
		}
		return false;
	}

	private void start(WebUiProbe.View view) {
		boolean hover = step == Step.HOVERS;
		int x = hover ? (ordinal % 2 == 0 ? BEVEL_X : ROUND_X) : BUTTON_X;
		int y = hover ? NAV_Y : BUTTON_Y;
		current = new Sample(step, ordinal, x, y);
		var event = view.mouse(x, y);
		var screen = view.screen();
		current.start();
		if (hover) check(screen.movePointer(event.x(), event.y()), "Hover rejected");
		else check(screen.mouseClicked(event, false) && screen.mouseReleased(event), "Click rejected");
	}

	static void write(Path csv, List<Sample> samples, boolean functional) {
		var out = new StringBuilder();
		try {
			for (var sample : samples) sample.record(out, functional);
			Files.writeString(csv, out);
		} catch (ReflectiveOperationException error) {
			throw new IllegalStateException("Failed to read the worker profile", error);
		} catch (IOException error) {
			throw new UncheckedIOException(error);
		}
	}

	private String distribution(Step mode, ToLongFunction<Sample> time) {
		long[] nanos = samples.stream().filter(s -> s.mode == mode && s.id >= WARMUP)
				.mapToLong(s -> time.applyAsLong(s) - s.input).sorted().toArray();
		check(nanos.length == SAMPLES, "Incomplete latency samples");
		double median = (nanos[(SAMPLES - 1) / 2] + nanos[SAMPLES / 2]) / 2.0;
		return String.format(Locale.ROOT, "%.4f/%.4f/%.4f", median / 1e6,
				nanos[(int) Math.ceil(.95 * SAMPLES) - 1] / 1e6, nanos[(int) Math.ceil(.99 * SAMPLES) - 1] / 1e6);
	}

	String summary() {
		var result = new StringBuilder("\nPASS held :active, focus cancel, release and two :hover pixels, warmup=")
				.append(WARMUP).append(", samples per mode=").append(SAMPLES).append(", CSV=").append(csv.getFileName());
		for (var mode : List.of(Step.HOVERS, Step.CLICKS)) {
			result.append('\n').append(mode).append(" p50/p95/p99 ms, first draw=").append(distribution(mode, s -> s.drawEnd))
					.append(", first composite=").append(distribution(mode, s -> s.composite))
					.append(", stable composite=").append(distribution(mode, s -> s.stable));
		}
		return result.toString();
	}
}
