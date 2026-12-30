package dev.engine_room.flywheel.webui;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;

/**
 * The child loads the standalone UI and Graal languages. Its parent supplies Minecraft's
 * LWJGL classes and the current capabilities. No JS engine goes on the mod discovery path.
 */
final class BundledPage implements AutoCloseable {
	private final URLClassLoader loader;
	private final Object page;
	private final Method draw, dirty, mouse, move, key, input, pollAction, drawCalls, uploadBytes, close;

	/** Truffle's native library must stay with one loader across screen lifetimes. */
	static final class Bundle implements AutoCloseable {
		private final URLClassLoader loader;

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
		}

		BundledPage open() {
			String path = System.getProperty("flywheel.webui.page");
			try {
				return new BundledPage(loader, path == null ? null : Files.readString(Path.of(path)));
			} catch (IOException error) {
				throw new UncheckedIOException("Could not read Web UI page " + path, error);
			} catch (ReflectiveOperationException error) {
				throw new IllegalStateException("Web UI runtime API mismatch", error);
			}
		}

		@Override
		public void close() {
			try {
				loader.close();
			} catch (IOException error) {
				throw new UncheckedIOException(error);
			}
		}
	}

	private BundledPage(URLClassLoader loader, String html) throws ReflectiveOperationException {
		this.loader = loader;
		var type = loader.loadClass("dev.flywheelui.web.WebPage");
		this.draw = type.getMethod("draw", int.class, int.class, float.class);
		this.dirty = type.getMethod("dirty");
		this.mouse = type.getMethod("mouse", float.class, float.class, boolean.class);
		this.move = type.getMethod("move", float.class, float.class);
		this.key = type.getMethod("key", String.class);
		this.input = type.getMethod("input", String.class);
		this.pollAction = type.getMethod("pollAction");
		this.drawCalls = type.getMethod("lastDrawCalls");
		this.uploadBytes = type.getMethod("lastUploadBytes");
		this.close = type.getMethod("close");
		this.page = html == null ? invoke(null, type.getMethod("demo"))
				: invoke(null, type.getConstructor(String.class), html);
	}

	void draw(int width, int height, float scale) {
		invoke(page, draw, width, height, scale);
	}

	boolean dirty() {
		return (boolean) invoke(page, dirty);
	}

	void mouse(float x, float y, boolean down) {
		invoke(page, mouse, x, y, down);
	}

	void move(float x, float y) {
		invoke(page, move, x, y);
	}

	void key(String value) {
		invoke(page, key, value);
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
