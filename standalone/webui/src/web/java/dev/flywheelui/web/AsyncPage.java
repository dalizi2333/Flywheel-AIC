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
	private final ArrayDeque<Event> events = new ArrayDeque<>();
	private final ArrayDeque<String> actions = new ArrayDeque<>();
	private CompletableFuture<Update> running;
	private PreparedFrame frame;
	private PageCanvas canvas;
	private Viewport requested;
	private boolean repaint, reflow, closed;

	private record Viewport(int width, int height, float scale) {}
	private record Event(boolean motion, Consumer<WebPage> dispatch) {}
	private record Update(PreparedFrame commands, List<String> actions, boolean reflow) {}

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
		accept(update(page, requested, List.of()));
	}

	private static Update update(WebPage page, Viewport view, List<Event> batch) {
		for (Event event : batch) event.dispatch.accept(page);
		page.prepare(view.width, view.height, view.scale);
		var commands = page.dirty() ? page.snapshot() : null;
		List<String> actions = new ArrayList<>();
		String action;
		while ((action = page.pollAction()) != null) actions.add(action);
		return new Update(commands, actions, page.dirty());
	}

	private void accept(Update update) {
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
		if (motion && !events.isEmpty() && events.getLast().motion) events.removeLast();
		if (events.size() == EVENT_LIMIT) {
			if (motion) return;
			throw new IllegalStateException("Web UI input queue is full");
		}
		events.addLast(new Event(motion, dispatch));
	}

	public void mouse(float x, float y, boolean down) { enqueue(false, p -> p.mouse(x, y, down)); }
	public void move(float x, float y) { enqueue(true, p -> p.move(x, y)); }
	public void key(String key) { enqueue(false, p -> p.key(key)); }
	public void input(String text) { enqueue(false, p -> p.input(text)); }
	public void present(String json) { enqueue(false, p -> p.present(json)); }
	public void lighting(String json) { enqueue(false, p -> p.lighting(json)); }
	public String pollAction() { return actions.pollFirst(); }

	/** Poll once per frame, even while idle. A queued event alone never clears the host texture. */
	public boolean dirty() {
		if (closed || requested == null) throw new IllegalStateException("Page is not prepared");
		if (running != null && running.isDone()) {
			var finished = running;
			running = null;
			accept(finished.join());
		}
		if (running == null && !repaint && (reflow || !events.isEmpty())) {
			var batch = List.copyOf(events);
			events.clear();
			reflow = false;
			var view = requested;
			running = CompletableFuture.supplyAsync(() -> update(page, view, batch), worker);
		}
		return repaint;
	}

	/** A test barrier. The render loop should use dirty() to collect completed work. */
	public boolean settled() {
		return running == null && events.isEmpty() && !reflow && !repaint;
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
			events.clear();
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
