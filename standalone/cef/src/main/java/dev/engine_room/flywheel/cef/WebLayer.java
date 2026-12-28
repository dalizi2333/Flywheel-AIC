package dev.engine_room.flywheel.cef;

import java.awt.Rectangle;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import org.cef.CefApp;
import org.cef.CefClient;
import org.cef.CefSettings;
import org.cef.browser.CefBrowser;
import org.cef.browser.CefBrowserOsr;
import org.cef.event.CefMouseEvent;
import org.cef.handler.CefScreenInfo;

/**
 * Owns one process-wide JCEF lifecycle. Call all public methods on the desktop host thread.
 * Supply trusted self-contained HTML as a data:text/html;base64, URL. In the page, implement
 * window.aicRender(object) and invoke window.aicSend("next") or window.aicSend("choice:0").
 * Until a frame arrives the host keeps its built-in UI. Frames arrive on the CEF
 * callback thread and are valid only until the sink returns.
 */
public final class WebLayer implements AutoCloseable {
	public enum State { PREPARING, STARTING, READY, FALLBACK, CLOSED }
	/** BGRA always covers the entire surface. Dirty bounds share its callback lifetime. */
	public record Frame(int width, int height, ByteBuffer bgra, Rectangle[] dirtyRects) {
		public Frame(int width, int height, ByteBuffer bgra) {
			this(width, height, bgra, null);
		}
	}

	private final CefRuntime runtime;
	private final Path profile;
	private final LocalPage page;
	private record View(int width, int height) {
		View {
			if (width < 1 || height < 1 || (long) width * height > Integer.MAX_VALUE / 4)
				throw new IllegalArgumentException("Expected a positive, addressable BGRA surface");
		}
		boolean contains(int x, int y) { return x >= 0 && x < width && y >= 0 && y < height; }
	}
	private volatile View view;
	private final Consumer<Frame> sink;
	private CompletableFuture<CefRuntime.Result> install;
	private CompletableFuture<Void> starting;
	private CefApp app;
	private CefClient client;
	private Surface browser;
	private boolean pressed;
	private String pendingPage;
	private long deadline;
	private volatile View painted;
	private volatile RuntimeException paintError;
	private volatile State state = State.PREPARING;
	private boolean attemptedStartup;
	private String diagnostic = "";

	public WebLayer(CefRuntime runtime, Path profile, String url, int width, int height, Consumer<Frame> sink) {
		this.runtime = runtime;
		this.profile = profile.toAbsolutePath();
		this.page = new LocalPage(url);
		view = new View(width, height);
		this.sink = sink;
		install = runtime.prepare();
	}

	public State state() { return state; }
	public String diagnostic() { return diagnostic; }
	public boolean canRetry() { return state == State.FALLBACK && !attemptedStartup; }

	/** Retain only the latest JSON object and replay it when the local page finishes loading. */
	public void present(String json) { page.present(json); }
	/** A small independent lighting update. Page logic need not rebuild the DOM. */
	public void lighting(String json) { page.lighting(json); }
	public String pollAction() { return page.pollAction(); }
	public boolean interactive() { return state == State.READY && painted == view && pendingPage == null && page.loaded(); }

	/** Request an OSR surface in physical pixels. Safe before and during asynchronous startup. */
	public void resize(int width, int height) {
		if (width == view.width && height == view.height) return;
		var next = new View(width, height);
		cancelPress();
		view = next;
		if (state == State.READY) state = State.STARTING;
	}

	/** Schedule local HTML replacement without restarting the native singleton. */
	public void replacePage(String dataUrl) {
		cancelPress();
		pendingPage = LocalPage.wrap(dataUrl);
	}

	/** Coordinates are in page pixels from the top left, independent of host framebuffer scaling. */
	public void move(int x, int y) {
		if (!interactive()) return;
		boolean inside = view.contains(x, y);
		browser.send(new CefMouseEvent(inside ? CefMouseEvent.MOUSE_MOVED : CefMouseEvent.MOUSE_EXIT,
				x, y, 0, 0, pressed ? CefMouseEvent.BUTTON1_MASK : 0));
	}

	public void mouse(int x, int y, boolean down) {
		if (!down && (!interactive() || !view.contains(x, y))) {
			cancelPress();
			return;
		}
		if (!interactive() || pressed == down) return;
		if (down) {
			if (!view.contains(x, y)) return;
			browser.setFocus(true);
		}
		pressed = down;
		// Rinku's MCEF event contract uses 1/0 for press/release and 0 for left.
		browser.send(new CefMouseEvent(down ? 1 : 0, x, y, 1, 0, down ? CefMouseEvent.BUTTON1_MASK : 0));
	}

	private void cancelPress() {
		if (!pressed) return;
		pressed = false;
		if (browser != null) {
			// Release outside the old layout so a resize cannot activate the button under the pointer.
			browser.send(new CefMouseEvent(CefMouseEvent.MOUSE_EXIT, -1, -1, 0, 0, CefMouseEvent.BUTTON1_MASK));
			browser.send(new CefMouseEvent(0, -1, -1, 1, 0, 0));
		}
	}

	private static final class Surface extends CefBrowserOsr {
		private View current;

		Surface(CefClient client, String url, View view) {
			super(client, url, true, null);
			setBounds(view);
		}

		// JCEF reads browser_rect_ on its UI thread. Replace the rectangle rather than modifying it in place.
		private synchronized void setBounds(View view) {
			current = view;
			browser_rect_ = new Rectangle(0, 0, view.width, view.height);
		}

		@Override public synchronized Rectangle getViewRect(CefBrowser browser) {
			return super.getViewRect(browser);
		}

		@Override public synchronized boolean getScreenInfo(CefBrowser browser, CefScreenInfo info) {
			return super.getScreenInfo(browser, info);
		}

		boolean apply(View view) {
			if (current == view) return false;
			setBounds(view);
			notifyScreenInfoChanged();
			wasResized(view.width, view.height);
			invalidate();
			return true;
		}

		void send(CefMouseEvent event) { sendMouseEvent(event); }
	}

	/** Installation failures are retryable. An initialized native singleton needs a process restart. */
	public boolean retry() {
		if (!canRetry()) return false;
		diagnostic = "";
		state = State.PREPARING;
		install = runtime.prepare();
		return true;
	}

	public void tick() {
		if (state == State.CLOSED || state == State.FALLBACK) return;
		try {
			if (state == State.PREPARING) {
				if (!install.isDone()) return;
				var prepared = install.join();
				if (!prepared.installed()) {
					diagnostic = prepared.diagnostic();
					state = State.FALLBACK;
					return;
				}
				Files.createDirectories(profile);
				state = State.STARTING;
				attemptedStartup = true;
				// Windows DLL loading may take seconds on a cold machine. Rinku JCEF
				// dispatches subsequent operations to its own lifecycle thread.
				if (System.getProperty("os.name").startsWith("Windows")) {
					starting = CompletableFuture.runAsync(() -> start(prepared.directory()),
							task -> Thread.ofPlatform().name("aic-cef-bootstrap").start(task));
				} else start(prepared.directory());
			}
			if (starting != null) {
				if (!starting.isDone()) return;
				starting.join();
				starting = null;
			}
			app.N_DoMessageLoopWork();
			// Once a document exists the native browser is available, including after an async startup race.
			if (page.loaded() && browser.apply(view))
				deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
			if (pendingPage != null && page.loaded()) {
				cancelPress();
				painted = null;
				state = State.STARTING;
				page.replace(browser, pendingPage);
				pendingPage = null;
				deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
			}
			page.flush(browser);
			if (paintError != null) throw paintError;
			if (painted == view && page.loaded()) state = State.READY;
			else if (state == State.STARTING && System.nanoTime() > deadline)
				throw new IllegalStateException("CEF page load or first paint timeout");
		} catch (Exception | LinkageError failure) {
			diagnostic = failure.toString();
			state = State.FALLBACK;
			shutdown();
		}
	}

	private void start(Path directory) {
		System.setProperty("jcef.path", directory.toString());
		System.setProperty("jcef.external_message_pump", "true");
		String[] args = {};
		if (!CefApp.startup(args)) throw new IllegalStateException("JCEF startup failed");
		var settings = new CefSettings();
		settings.windowless_rendering_enabled = true;
		settings.root_cache_path = profile.toString();
		settings.log_file = profile.resolve("cef.log").toString();
		app = CefApp.getInstance(args, settings);
		client = app.createClient();
		page.install(client);
		browser = new Surface(client, page.url(), view);
		browser.addOnPaintListener(event -> {
			if (state != State.STARTING && state != State.READY) return;
			View size = view;
			if (event.getPopup() || event.getWidth() != size.width || event.getHeight() != size.height) return;
			try {
				sink.accept(new Frame(size.width, size.height, event.getRenderedFrame().asReadOnlyBuffer(), event.getDirtyRects()));
				painted = size;
			} catch (RuntimeException failure) {
				paintError = failure;
			}
		});
		deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
		browser.createImmediately();
	}

	private void shutdown() {
		pressed = false;
		if (starting != null) {
			starting.handle((ignored, failure) -> null).join();
			starting = null;
		}
		try {
			if (browser != null) browser.close(true);
			if (client != null) {
				page.dispose(client);
				client.dispose();
			}
			if (app != null) app.dispose();
		} catch (RuntimeException | LinkageError failure) {
			diagnostic += " (shutdown: " + failure + ")";
		} finally {
			app = null;
			client = null;
			browser = null;
		}
	}

	@Override
	public void close() {
		state = State.CLOSED;
		shutdown();
	}
}
