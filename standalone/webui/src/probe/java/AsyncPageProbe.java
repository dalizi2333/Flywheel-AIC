import java.util.ArrayDeque;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.lwjgl.opengl.GL43C;

import dev.flywheelui.web.AsyncPage;

/** Hold submissions until the test releases them. No sleeps or assumptions about worker speed. */
final class AsyncPageProbe {
	private final ArrayDeque<Runnable> pending = new ArrayDeque<>();

	static void verify() throws Exception {
		new AsyncPageProbe().exercise();
	}

	private void exercise() throws Exception {
		try (var worker = Executors.newSingleThreadExecutor()) {
			try (var page = worker.submit(() -> {
				var result = AsyncPage.demo(pending::addLast);
				try {
					result.prepare(960, 540, 1);
					return result;
				} catch (RuntimeException | Error failure) {
					result.close();
					throw failure;
				}
			}).get(60, TimeUnit.SECONDS)) {
				check(page.dirty(), "missing initial snapshot");
				int before = paint(page);
				check(page.settled() && !page.dirty(), "unexpected idle submission");
				for (int i = 0; i < 1000; i++) page.move(i, 410);
				check(pending.size() == 1, "input must wake the worker before the next render tick");
				page.mouse(745, 410, true);
				page.mouse(745, 410, false);
				check(!page.dirty() && !page.settled(), "worker must not block the render loop");
				page.key("Enter");
				check(!page.dirty() && pending.size() == 1, "more than one update in flight");
				check(page.pollAction() == null && before == paint(page), "premature action or pixels");

				release(worker);
				check(page.dirty() && "count:1".equals(page.pollAction()), "first click");
				check(before != paint(page), "first Vue snapshot");
				check(!page.dirty() && page.pollAction() == null, "premature key event");
				release(worker);
				check(page.dirty() && "count:2".equals(page.pollAction()), "queued keyboard action");
				check(before == paint(page) && page.settled(), "second Vue snapshot");

				GL43C.glViewport(0, 0, 480, 270);
				page.draw(960, 540, 0.5f);
				check(!page.dirty() && !page.settled(), "deferred scale change");
				release(worker);
				check(page.dirty(), "no resized snapshot");
				page.draw(960, 540, 0.5f);
				check(page.settled() && page.lastDrawCalls() == 1, "resized frame did not settle");

				page.key("Enter");
				check(!page.dirty(), "pending disposal");
			}
			// A queued update owns the JS context until its final callback. GL is already released.
			release(worker);
			try (var page = new AsyncPage("<html><body></body></html>", pending::addLast)) {
				page.prepare(960, 540, 1);
				paint(page);
				page.present("{");
				check(!page.dirty(), "malformed JSON ran on the render thread");
				release(worker);
				try {
					page.dirty();
					throw new AssertionError("worker exception lost");
				} catch (CompletionException expected) {
					check(expected.getCause().getMessage().contains("SyntaxError"), "wrong JS error");
				}
			}
			// Closing an idle page releases GL now and the JS context on the worker.
			release(worker);
			check(pending.isEmpty() && GL43C.glGetError() == GL43C.GL_NO_ERROR, "async cleanup");
			System.out.println("PASS async publication, event order, resize, close and error handling");
		}
	}

	private void release(ExecutorService worker) throws Exception {
		check(pending.size() == 1, "expected exactly one queued task");
		worker.submit(pending.removeFirst()).get(60, TimeUnit.SECONDS);
	}

	private static int paint(AsyncPage page) {
		GL43C.glViewport(0, 0, 960, 540);
		GL43C.glClear(GL43C.GL_COLOR_BUFFER_BIT);
		page.draw(960, 540, 1);
		int[] pixel = new int[1];
		GL43C.glReadPixels(650, 540 - 1 - 410, 1, 1, GL43C.GL_BGRA, GL43C.GL_UNSIGNED_BYTE, pixel);
		return pixel[0];
	}

	private static void check(boolean ok, String message) {
		if (!ok) throw new AssertionError(message);
	}
}
