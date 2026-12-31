package dev.engine_room.flywheel.webui;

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
final class BundledPage implements AutoCloseable {
	private final URLClassLoader loader;
	private final Object page;
	private final String sourceSha256;
	private final Method prepare, draw, dirty, settled, mouse, move, key, input, pollAction, drawCalls, uploadBytes, close;
	private final Method pause, resume, cancelPointer, wheel, timing;

	/** Truffle's native library must stay with one loader across screen lifetimes. */
	static final class Bundle implements AutoCloseable {
		private final URLClassLoader loader;
		private final ThreadPoolExecutor worker;
		private final String path = System.getProperty("flywheel.webui.page");
		private final CompletableFuture<?> warmed;
		private volatile boolean retired;

		Bundle() {
			Path directory = Path.of(System.getProperty("flywheel.webui.bundle"));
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

		boolean custom() {
			return path != null;
		}

		Load load(int width, int height, float scale) {
			var load = new Load(this, width, height, scale);
			worker.execute(load);
			return load;
		}

		private BundledPage open() {
			// The optional warm-up precedes this load on the same FIFO worker.
			warmed.join();
			try {
				return new BundledPage(loader, path == null ? null : Files.readString(Path.of(path)), worker);
			} catch (IOException error) {
				throw new UncheckedIOException("Could not read Web UI page " + path, error);
			} catch (ReflectiveOperationException error) {
				throw new IllegalStateException("Web UI runtime API mismatch", error);
			}
		}

		@Override
		public void close() {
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
	static final class Load implements Runnable {
		private final CompletableFuture<BundledPage> ready = new CompletableFuture<>();
		private final Bundle bundle;
		private final int width, height;
		private volatile float scale;

		private Load(Bundle bundle, int width, int height, float scale) {
			this.bundle = bundle;
			this.width = width;
			this.height = height;
			this.scale = scale;
		}

		void resize(float scale) {
			this.scale = scale;
		}

		@Override
		public void run() {
			if (ready.isCancelled()) return;
			BundledPage page = null;
			try {
				page = bundle.open();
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

		BundledPage poll() {
			return ready.getNow(null);
		}

		void abandon() {
			bundle.worker.remove(this);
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

	String sourceSha256() {
		return sourceSha256;
	}

	private void prepare(int width, int height, float scale) {
		invoke(page, prepare, width, height, scale);
	}

	void draw(int width, int height, float scale) {
		invoke(page, draw, width, height, scale);
	}

	boolean dirty() {
		return (boolean) invoke(page, dirty);
	}

	boolean settled() {
		return (boolean) invoke(page, settled);
	}

	void mouse(float x, float y, boolean down) {
		invoke(page, mouse, x, y, down);
	}

	void move(float x, float y) {
		invoke(page, move, x, y);
	}

	void key(String value, boolean shift, boolean control) {
		invoke(page, key, value, shift, control);
	}

	void wheel(float x, float y, float dx, float dy) {
		invoke(page, wheel, x, y, dx, dy, 1);
	}

	void paused(boolean paused) {
		if (paused) invoke(page, cancelPointer);
		invoke(page, paused ? pause : resume);
	}

	Object timing() {
		return invoke(page, timing);
	}

	void input(String value) {
		invoke(page, input, value);
	}

	String pollAction() {
		return (String) invoke(page, pollAction);
	}

	int drawCalls() {
		return (int) invoke(page, drawCalls);
	}

	long uploadBytes() {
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
