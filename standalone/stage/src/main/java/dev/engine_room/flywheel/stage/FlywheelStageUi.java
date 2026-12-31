package dev.engine_room.flywheel.stage;

import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.regex.Pattern;

import dev.flywheelui.web.WebPage;

/** Build JS and Wasm off-thread, then hand the page exclusively to the GLFW thread before drawing. */
final class FlywheelStageUi implements StageUi {
	private static final Executor WORKER = task -> Thread.ofPlatform().daemon().name("stage-web-page").start(task);
	private static final Pattern ACTION = Pattern.compile("next|choice:(?:0|[1-9][0-9]{0,5})|action:[a-z][a-z0-9_]{0,47}");
	private String document, presentation, lighting, sentPresentation, sentLighting;
	private String diagnostic;
	private CompletableFuture<WebPage> opening;
	private String openingDocument;
	private Snapshot initial;
	private WebPage page;
	private int width = Stage.W, height = Stage.H;
	private boolean resized;

	FlywheelStageUi(String document) {
		this.document = document;
		prepare();
	}

	public Backend backend() { return Backend.FLYWHEEL; }
	public String phase() { return initial == null ? "OPENING" : "LAYOUT"; }
	public boolean fallback() { return diagnostic != null; }
	public String diagnostic() { return diagnostic == null ? "" : diagnostic; }
	public void present(String json) { presentation = json; }
	public void lighting(String json) { lighting = json; }

	private void prepare() {
		String source = openingDocument = document;
		initial = null;
		opening = CompletableFuture.supplyAsync(() -> source.isEmpty() ? WebPage.stage() : new WebPage(source), WORKER);
	}

	/** Initial layout is expensive. This worker owns the unpublished page and immutable JSON, never GL. */
	private record Snapshot(String presentation, String lighting, float scale) {
		WebPage layout(WebPage page) {
			try {
				page.present(presentation);
				if (lighting != null) page.lighting(lighting);
				page.prepare(Stage.W, Stage.H, scale);
				return page;
			} catch (RuntimeException | Error failure) {
				page.close();
				throw failure;
			}
		}
	}

	public void tick() {
		if (page != null) {
			try {
				page.tick();
			} catch (RuntimeException | LinkageError failure) {
				fail(failure);
			}
			return;
		}
		if (opening == null || !opening.isDone()) return;
		var finished = opening;
		if (!document.equals(openingDocument)) {
			// Coalesce edits during startup. An unpublished page has no GL objects.
			finished.thenAccept(WebPage::close);
			prepare();
			return;
		}
		if (initial == null && !finished.isCompletedExceptionally()) {
			if (presentation == null) return;
			initial = new Snapshot(presentation, lighting, width / (float) Stage.W);
			opening = finished.thenApplyAsync(initial::layout, WORKER);
			return;
		}
		opening = null;
		try {
			page = finished.join();
			sentPresentation = initial.presentation;
			sentLighting = initial.lighting;
			resized = true;
		} catch (CompletionException failed) {
			if (failed.getCause() instanceof Error error && !(error instanceof LinkageError)) throw error;
			fail(failed.getCause());
		}
	}

	public void retry() {
		if (!fallback()) return;
		diagnostic = null;
		prepare();
	}

	public void replacePage(String document) {
		releasePage();
		this.document = document;
		diagnostic = null;
		if (opening == null) prepare();
	}

	public void resize(int width, int height) {
		if (this.width == width && this.height == height) return;
		cancelPointer();
		this.width = width;
		this.height = height;
		resized = true;
	}

	public Paint paint(Screen screen) {
		if (page == null || presentation == null) return null;
		try {
			if (!presentation.equals(sentPresentation)) {
				// The story changed during first layout. Discard actions from the unseen state.
				if (initial != null) {
					while (page.pollAction() != null) { /* discard */ }
				}
				page.present(presentation);
				sentPresentation = presentation;
			}
			if (!Objects.equals(lighting, sentLighting)) {
				page.lighting(lighting);
				sentLighting = lighting;
			}
			if (!resized && !page.dirty()) return null;
			screen.paint(page, width, height);
			initial = null;
			resized = false;
			return new Paint(0, page.lastDrawCalls(), page.lastUploadBytes());
		} catch (RuntimeException | LinkageError failure) {
			fail(failure);
			return null;
		}
	}

	public void move(int x, int y) {
		if (page == null || resized) return;
		try {
			page.move(logicalX(x), logicalY(y));
		} catch (RuntimeException | LinkageError failure) {
			fail(failure);
		}
	}

	public void mouse(int x, int y, boolean down) {
		if (page == null || resized) return;
		try {
			page.mouse(logicalX(x), logicalY(y), down);
		} catch (RuntimeException | LinkageError failure) {
			fail(failure);
		}
	}

	public void wheel(int x, int y, float dx, float dy) {
		if (page == null || resized) return;
		try {
			page.wheel(logicalX(x), logicalY(y), dx, dy, 1);
		} catch (RuntimeException | LinkageError failure) {
			fail(failure);
		}
	}

	public void cancelPointer() {
		if (page == null || resized) return;
		try {
			page.cancelPointer();
		} catch (RuntimeException | LinkageError failure) {
			fail(failure);
		}
	}

	public boolean key(String key, boolean shift, boolean ctrl) {
		if (page == null || resized) return true;
		try {
			return page.handleKey(key, shift, ctrl);
		} catch (RuntimeException | LinkageError failure) {
			fail(failure);
			return true;
		}
	}

	public void input(String text) {
		if (page == null || resized) return;
		try {
			page.input(text);
		} catch (RuntimeException | LinkageError failure) {
			fail(failure);
		}
	}

	private float logicalX(int x) { return x < 0 ? -1 : x * (float) Stage.W / width; }
	private float logicalY(int y) { return y < 0 ? -1 : y * (float) Stage.H / height; }

	public String pollAction() {
		if (page == null || initial != null) return null;
		try {
			String action;
			while ((action = page.pollAction()) != null) {
				if (ACTION.matcher(action).matches()) return action;
			}
		} catch (RuntimeException | LinkageError failure) {
			fail(failure);
		}
		return null;
	}

	private void fail(Throwable failure) {
		diagnostic = "Flywheel UI: " + failure;
		initial = null;
		releasePage();
	}

	public void close() {
		if (opening != null) {
			// Do not cancel the future and lose the handle to an in-flight JS context.
			opening.thenAccept(WebPage::close);
			opening = null;
		}
		releasePage();
	}

	private void releasePage() {
		if (page == null) return;
		try {
			page.close();
		} finally {
			page = null;
			sentPresentation = sentLighting = null;
		}
	}
}
