package dev.flywheelui.web;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import java.util.function.Supplier;

import dev.flywheelui.gl.PageCanvas;

/**
 * Render-thread mailbox for interactive hosts. Construct and prepare on the host's
 * loader thread, then hand off once. The executor must run off the render thread
 * and stay available until close. Only one JS update can be in flight.
 */
public final class AsyncPage implements AutoCloseable {
	private static final int EVENT_LIMIT = 256;
	private final WebPage page;
	private final Executor worker;
	private final TextRuns fonts = new TextRuns();
	private Batch events = new Batch();
	private Batch collecting;
	private final ArrayDeque<String> actions = new ArrayDeque<>();
	private CompletableFuture<Update> running;
	private PreparedFrame frame;
	private PageCanvas canvas;
	private Viewport requested;
	private boolean repaint, reflow, closed;
	private long wakeup = Long.MAX_VALUE;
	private Timing timing;

	/** Wall timestamps are on the System.nanoTime timebase. Present only with profiling enabled. */
	public record Timing(long input, long start, long ready, long received, PageTrace.Sample sample) {}

	public Timing timing() { return timing; }

	private record Viewport(int width, int height, float scale) {}
	private record Event(boolean motion, Consumer<WebPage> dispatch) {}
	private record Update(PreparedFrame commands, List<String> actions, boolean reflow, long wakeup, Timing timing) {}

	/** Only the not-yet-consumed tail can be coalesced. Never execute page code under this lock. */
	private static final class Batch {
		private final ArrayDeque<Event> items = new ArrayDeque<>();
		private boolean taken;
		private long first;

		synchronized boolean append(Event event) {
			if (taken) return false;
			if (items.isEmpty()) first = System.nanoTime();
			if (event.motion && !items.isEmpty() && items.getLast().motion) items.removeLast();
			if (items.size() == EVENT_LIMIT) {
				if (event.motion) return true;
				throw new IllegalStateException("Web UI input queue is full");
			}
			items.addLast(event);
			return true;
		}

		synchronized List<Event> take() {
			taken = true;
			return List.copyOf(items);
		}
	}

	public static AsyncPage demo(Executor worker) {
		return new AsyncPage(worker, WebPage::demo);
	}

	public AsyncPage(String html, Executor worker) {
		this(worker, () -> new WebPage(html));
	}

	private AsyncPage(Executor worker, Supplier<WebPage> open) {
		this.worker = Objects.requireNonNull(worker);
		this.page = open.get();
	}

	/** Initial load only. Subsequent size changes are submitted by draw(). */
	public void prepare(int width, int height, float scale) {
		if (closed || canvas != null || running != null) throw new IllegalStateException("Not loading");
		requested = new Viewport(width, height, scale);
		accept(update(page, requested, new Batch(), true));
	}

	private static Update update(WebPage page, Viewport view, Batch batch, boolean loading) {
		var trace = page.trace();
		long start = trace == null ? 0 : System.nanoTime();
		if (trace != null) trace.reset();
		var inputs = batch.take();
		if (!loading) page.tick();
		for (Event event : inputs) event.dispatch.accept(page);
		page.prepare(view.width, view.height, view.scale);
		var commands = page.dirty() ? page.snapshot() : null;
		List<String> actions = new ArrayList<>();
		String action;
		while ((action = page.pollAction()) != null) actions.add(action);
		if (loading) page.tick();
		long deadline = page.deadline();
		Timing timing = trace == null ? null :
				new Timing(batch.first, start, System.nanoTime(), 0, trace.sample());
		return new Update(commands, actions, page.dirty(), deadline, timing);
	}

	private void accept(Update update) {
		wakeup = update.wakeup;
		if (update.timing != null) {
			Timing t = update.timing;
			timing = new Timing(t.input, t.start, t.ready, System.nanoTime(), t.sample);
		}
		if (update.commands != null) {
			frame = update.commands;
			repaint = true;
		}
		reflow |= update.reflow;
		for (String action : update.actions) {
			if (actions.size() == 32) break;
			actions.addLast(action);
		}
	}

	private void enqueue(boolean motion, Consumer<WebPage> dispatch) {
		if (closed) throw new IllegalStateException("Page is closed");
		var event = new Event(motion, dispatch);
		if (collecting != null && collecting.append(event)) return;
		events.append(event);
		if (canvas != null && running == null && !repaint) submit();
	}

	private void submit() {
		Batch batch = events;
		events = new Batch();
		collecting = batch;
		reflow = false;
		var view = requested;
		running = CompletableFuture.supplyAsync(() -> update(page, view, batch, false), worker);
	}

	public void mouse(float x, float y, boolean down) { enqueue(false, p -> p.mouse(x, y, down)); }
	public void move(float x, float y) { enqueue(true, p -> p.move(x, y)); }
	public void cancelPointer() { enqueue(false, WebPage::cancelPointer); }
	public void key(String key) { enqueue(false, p -> p.key(key)); }
	public void input(String text) { enqueue(false, p -> p.input(text)); }
	public void key(String key, boolean shift, boolean ctrl) { enqueue(false, p -> p.key(key, shift, ctrl)); }
	public void composition(String type, String data) { enqueue(false, p -> p.composition(type, data)); }
	public void wheel(float x, float y, float dx, float dy, int mode) { enqueue(false, p -> p.wheel(x,y,dx,dy,mode)); }
	public void pause() { enqueue(false, WebPage::pause); }
	public void resume() { enqueue(false, WebPage::resume); }
	public void present(String json) { enqueue(false, p -> p.present(json)); }
	public void lighting(String json) { enqueue(false, p -> p.lighting(json)); }
	public String pollAction() { return actions.pollFirst(); }

	/** Poll once per frame, even while idle. A queued event alone never clears the host texture. */
	public boolean dirty() {
		if (closed || requested == null) throw new IllegalStateException("Page is not prepared");
		collecting = null;
		if (running != null && running.isDone()) {
			var finished = running;
			running = null;
			accept(finished.join());
		}
		if (running == null && !repaint && (reflow || !events.items.isEmpty() || System.nanoTime() >= wakeup))
			submit();
		return repaint;
	}

	/** A test barrier. The render loop should use dirty() to collect completed work. */
	public boolean settled() {
		return running == null && events.items.isEmpty() && !reflow && !repaint && System.nanoTime() < wakeup;
	}

	public void draw(int width, int height, float scale) {
		if (closed || frame == null) throw new IllegalStateException("Page is not prepared");
		if (width <= 0 || height <= 0 || scale <= 0 || !Float.isFinite(scale))
			throw new IllegalArgumentException("Invalid viewport");
		var next = new Viewport(width, height, scale);
		if (!next.equals(requested)) {
			// Present the previous list at the new pixel density immediately. The worker
			// then delivers any responsive layout or resize-handler changes.
			requested = next;
			reflow = true;
		}
		if (canvas == null) canvas = new PageCanvas();
		canvas.draw(width, height, scale, () -> frame.paint(canvas, fonts, scale));
		repaint = false;
		if (running == null && (!events.items.isEmpty() || reflow)) submit();
	}

	public int lastDrawCalls() { return canvas == null ? 0 : canvas.lastDrawCalls(); }
	public long lastUploadBytes() { return canvas == null ? 0 : canvas.lastUploadBytes(); }

	@Override
	public void close() {
		if (closed) return;
		closed = true;
		try {
			if (canvas != null) canvas.close();
		} finally {
			collecting = null;
			events.items.clear();
			actions.clear();
			frame = null;
			if (running != null && !running.isDone()) {
				running.whenComplete((result, failure) -> page.close());
			} else if (canvas == null) {
				// An unpublished page is still on the loader.
				page.close();
			} else {
				try {
					worker.execute(page::close);
				} catch (RejectedExecutionException stopping) {
					page.close();
				}
			}
		}
	}
}
