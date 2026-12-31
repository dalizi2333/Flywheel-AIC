package dev.engine_room.flywheel.api.gui;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * The child loads the standalone UI and Graal languages. Its parent supplies Minecraft's
 * LWJGL classes and the current capabilities. No JS engine goes on the mod discovery path.
 */
public final class BundledPage implements AutoCloseable {
	private static Bundle shared;

	/** One runtime per client, shared by all mods. Only open a trusted JVM-configured bundle. */
	public static synchronized Bundle runtime() {
		if (shared == null) {
			String directory = System.getProperty("flywheel.webui.bundle");
			if (directory == null || directory.isBlank())
				throw new IllegalStateException("Set -Dflywheel.webui.bundle to the trusted Flywheel GUI lib directory");
			shared = new Bundle(Path.of(directory), System.getProperty("flywheel.webui.page"));
		}
		return shared;
	}

	/** Client host only. Close individual pages first. */
	public static synchronized void shutdown() {
		if (shared != null) {
			shared.close();
			shared = null;
		}
	}

	private final URLClassLoader loader;
	private final Object page;
	private final String sourceSha256;
	private final Method prepare, draw, dirty, settled, mouse, move, key, input, pollAction, drawCalls, uploadBytes, close;
	private final Method present, composition, pause, resume, cancelPointer, wheel, timing;

	/** Truffle's native library must stay with one loader across screen lifetimes. */
	public static final class Bundle {
		private final URLClassLoader loader;
		private final ThreadPoolExecutor worker;
		private final String path;
		private final CompletableFuture<?> warmed;
		private volatile boolean retired;

		private Bundle(Path directory, String defaultPage) {
			path = defaultPage;
			try (var entries = Files.list(directory)) {
				var urls = new ArrayList<URL>();
				for (Path path : entries.filter(p -> p.toString().endsWith(".jar")).sorted().toList()) {
					urls.add(path.toUri().toURL());
				}
				loader = new URLClassLoader("Flywheel Web UI", urls.toArray(URL[]::new), BundledPage.class.getClassLoader());
			} catch (IOException error) {
				throw new IllegalStateException("Could not load standalone Web UI bundle from " + directory, error);
			}
			Method shutdown;
			Method warm;
			try {
				var runtime = loader.loadClass("dev.flywheelui.web.WebPage");
				shutdown = runtime.getMethod("shutdown");
				warm = runtime.getMethod("warmUpAsync", Executor.class, int.class);
			} catch (ReflectiveOperationException error) {
				try {
					loader.close();
				} catch (IOException closeError) {
					error.addSuppressed(closeError);
				}
				throw new IllegalStateException("Web UI runtime API mismatch", error);
			}
			worker = new ThreadPoolExecutor(1, 1, 30, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), task -> {
				Thread thread = Thread.ofPlatform().name("Flywheel Web UI worker").daemon(true).unstarted(task);
				thread.setContextClassLoader(loader);
				return thread;
			}) {
				@Override
				protected void terminated() {
					// The last abandoned context must finish closing before its JARs are released.
					try (loader) {
						invokeWithLoader(loader, null, shutdown);
					} catch (IOException error) {
						throw new UncheckedIOException(error);
					}
					retired = true;
				}
			};
			worker.allowCoreThreadTimeOut(true);
			int count = Integer.getInteger("flywheelui.preheat", 0);
			warmed = count == 0 ? CompletableFuture.completedFuture(null)
					: (CompletableFuture<?>) invokeWithLoader(loader, null, warm, worker, count);
		}

		public boolean custom() {
			return path != null;
		}

		public Load load(int width, int height, float scale) {
			return loadHtml(null, width, height, scale);
		}

		/** Trusted inline HTML. Dimensions are CSS pixels, scale is pixels per CSS pixel. */
		public Load loadHtml(String html, int width, int height, float scale) {
			var load = new Load(this, html, width, height, scale);
			worker.execute(load.task);
			return load;
		}

		private BundledPage open(String html) {
			// The optional warm-up precedes this load on the same FIFO worker.
			warmed.join();
			try {
				if (html != null) return new BundledPage(loader, html, worker);
				return new BundledPage(loader, path == null ? null : Files.readString(Path.of(path)), worker);
			} catch (IOException error) {
				throw new UncheckedIOException("Could not read Web UI page " + path, error);
			} catch (ReflectiveOperationException error) {
				throw new IllegalStateException("Web UI runtime API mismatch", error);
			}
		}

		private void close() {
			worker.shutdown();
			// ClientStoppedEvent is immediately followed by JVM shutdown.
			try {
				if (!worker.awaitTermination(15, TimeUnit.SECONDS) || !retired)
					throw new IllegalStateException("Web UI worker or runtime failed to stop");
			} catch (InterruptedException error) {
				Thread.currentThread().interrupt();
				throw new IllegalStateException("Interrupted while stopping Web UI", error);
			}
		}
	}

	/**
	 * Single-owner handoff. Only the worker touches an unfinished page. A successful
	 * completion publishes it to the render thread, which either takes it or discards it.
	 * Never interrupt the shared interpreter during initialization.
	 */
	public static final class Load {
		private final Runnable task = this::run;
		private boolean consumed;
		private final CompletableFuture<BundledPage> ready = new CompletableFuture<>();
		private final Bundle bundle;
		private final String html;
		private final int width, height;
		private volatile float scale;

		private Load(Bundle bundle, String html, int width, int height, float scale) {
			this.bundle = bundle;
			this.html = html;
			this.width = width;
			this.height = height;
			this.scale = scale;
		}

		public void resize(float scale) {
			this.scale = scale;
		}

		private void run() {
			if (ready.isCancelled()) return;
			BundledPage page = null;
			try {
				page = bundle.open(html);
				float requested;
				do {
					if (ready.isCancelled()) return;
					if (Thread.currentThread().isInterrupted()) throw new CancellationException("Page loader interrupted");
					requested = scale;
					page.prepare(width, height, requested);
				} while (scale != requested);
				if (ready.complete(page)) page = null;
			} catch (Throwable error) {
				ready.completeExceptionally(error);
			} finally {
				if (page != null) page.close();
			}
		}

		/** Returns null while loading. Take ownership once, or abandon before taking. */
		public BundledPage poll() {
			if (consumed) throw new IllegalStateException("Page already taken or abandoned");
			var result = ready.getNow(null);
			if (result != null) consumed = true;
			return result;
		}

		public void abandon() {
			if (consumed) return;
			consumed = true;
			bundle.worker.remove(task);
			if (!ready.cancel(false) && !ready.isCompletedExceptionally()) {
				// Completion won the race with Esc, but no draw consumed this page.
				bundle.worker.execute(ready.getNow(null)::close);
			}
		}
	}

	private BundledPage(URLClassLoader loader, String html, Executor worker) throws ReflectiveOperationException {
		this.loader = loader;
		this.sourceSha256 = html != null && Boolean.getBoolean("flywheel.webui.motion") ? sha256(html) : null;
		var type = loader.loadClass("dev.flywheelui.web.AsyncPage");
		this.prepare = type.getMethod("prepare", int.class, int.class, float.class);
		this.draw = type.getMethod("draw", int.class, int.class, float.class);
		this.dirty = type.getMethod("dirty");
		this.settled = type.getMethod("settled");
		this.mouse = type.getMethod("mouse", float.class, float.class, boolean.class);
		this.move = type.getMethod("move", float.class, float.class);
		this.key = type.getMethod("key", String.class, boolean.class, boolean.class);
		this.wheel = type.getMethod("wheel", float.class, float.class, float.class, float.class, int.class);
		this.present = type.getMethod("present", String.class);
		this.composition = type.getMethod("composition", String.class, String.class);
		this.pause = type.getMethod("pause");
		this.resume = type.getMethod("resume");
		this.cancelPointer = type.getMethod("cancelPointer");
		this.timing = type.getMethod("timing");
		this.input = type.getMethod("input", String.class);
		this.pollAction = type.getMethod("pollAction");
		this.drawCalls = type.getMethod("lastDrawCalls");
		this.uploadBytes = type.getMethod("lastUploadBytes");
		this.close = type.getMethod("close");
		this.page = html == null ? invoke(null, type.getMethod("demo", Executor.class), worker)
				: invoke(null, type.getConstructor(String.class, Executor.class), html, worker);
	}

	// Fingerprint the exact script input. A later file read could see a new export.
	private static String sha256(String html) {
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(html.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().withUpperCase().formatHex(digest);
		} catch (NoSuchAlgorithmException impossible) {
			throw new AssertionError(impossible);
		}
	}

	public String sourceSha256() {
		return sourceSha256;
	}

	private void prepare(int width, int height, float scale) {
		invoke(page, prepare, width, height, scale);
	}

	public void draw(int width, int height, float scale) {
		invoke(page, draw, width, height, scale);
	}

	public boolean dirty() {
		return (boolean) invoke(page, dirty);
	}

	public boolean settled() {
		return (boolean) invoke(page, settled);
	}

	public void mouse(float x, float y, boolean down) {
		invoke(page, mouse, x, y, down);
	}

	public void move(float x, float y) {
		invoke(page, move, x, y);
	}

	public void key(String value, boolean shift, boolean control) {
		invoke(page, key, value, shift, control);
	}

	public void wheel(float x, float y, float dx, float dy) {
		invoke(page, wheel, x, y, dx, dy, 1);
	}

	public void paused(boolean paused) {
		if (paused) invoke(page, cancelPointer);
		invoke(page, paused ? pause : resume);
	}

	public Object timing() {
		return invoke(page, timing);
	}

	public void present(String json) {
		invoke(page, present, json);
	}

	public void composition(String type, String value) {
		invoke(page, composition, type, value);
	}

	public void input(String value) {
		invoke(page, input, value);
	}

	public String pollAction() {
		return (String) invoke(page, pollAction);
	}

	public int drawCalls() {
		return (int) invoke(page, drawCalls);
	}

	public long uploadBytes() {
		return (long) invoke(page, uploadBytes);
	}

	@Override
	public void close() {
		invoke(page, close);
	}

	private Object invoke(Object target, Executable method, Object... args) {
		return invokeWithLoader(loader, target, method, args);
	}

	private static Object invokeWithLoader(URLClassLoader loader, Object target, Executable method, Object... args) {
		// Graal discovers language providers through the thread context loader.
		Thread thread = Thread.currentThread();
		ClassLoader previous = thread.getContextClassLoader();
		thread.setContextClassLoader(loader);
		try {
			if (method instanceof Constructor<?> constructor) return constructor.newInstance(args);
			return ((Method) method).invoke(target, args);
		} catch (IllegalAccessException | InstantiationException error) {
			throw new IllegalStateException(error);
		} catch (InvocationTargetException error) {
			throw new IllegalStateException("Web UI call failed: " + method.getName(), error.getCause());
		} finally {
			thread.setContextClassLoader(previous);
		}
	}
}
