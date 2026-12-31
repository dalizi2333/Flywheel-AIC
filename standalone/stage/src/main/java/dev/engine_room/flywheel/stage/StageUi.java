package dev.engine_room.flywheel.stage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import dev.engine_room.flywheel.cef.CefRuntime;
import dev.engine_room.flywheel.cef.WebLayer;

/** Render-thread boundary shared by the OSR mailbox and in-process WebPage. */
interface StageUi extends AutoCloseable {
	enum Backend {
		CEF("cef", "ui.html"), FLYWHEEL("flywheel", "flywheel.html");

		final String id, filename;

		Backend(String id, String filename) {
			this.id = id;
			this.filename = filename;
		}

		static Backend selected() {
			return switch (System.getProperty("aic.ui", "cef")) {
				case "cef" -> CEF;
				case "flywheel" -> FLYWHEEL;
				default -> throw new IllegalArgumentException("Expected -Daic.ui=cef or -Daic.ui=flywheel");
			};
		}

		String document(Path input) throws IOException {
			if (this == CEF) return StageProject.html(input);
			// Never execute an adjacent script just because a model or scene was opened.
			Path file = input.resolveSibling(filename);
			if ((StageProject.isGame(input) || input.getFileName().toString().endsWith(".js")) && Files.exists(file))
				return StageGame.read(input.getParent(), file);
			return ""; // Bundled Vue page.
		}

		StageUi open(String document) {
			if (this == FLYWHEEL) return new FlywheelStageUi(document);
			Path cache = Path.of(System.getProperty("aic.cache", Path.of(System.getProperty("user.home"), ".flywheel-aic").toString()));
			String bundle = System.getProperty("aic.archive");
			var runtime = new CefRuntime(cache, bundle == null ? null : Path.of(bundle), Boolean.getBoolean("aic.offline"), List.of());
			return new Cef(runtime, cache.resolve("stage-profile"), document);
		}

		void shutdown() {
			if (this == FLYWHEEL) dev.flywheelui.web.WebPage.shutdown();
		}
	}

	record Paint(int cefBytes, int drawCalls, long uploadBytes) {}

	Backend backend();
	String phase();
	boolean fallback();
	String diagnostic();
	void present(String json);
	void lighting(String json);
	void tick();
	/** Returns null while waiting for a new surface or reusing a cached one. */
	Paint paint(Screen screen);
	void resize(int width, int height);
	void replacePage(String document);
	void retry();
	void move(int x, int y);
	void mouse(int x, int y, boolean down);
	default void cancelPointer() { mouse(-1, -1, false); }
	default void wheel(int x, int y, float dx, float dy) {}
	default boolean key(String key, boolean shift, boolean ctrl) { return false; }
	default void input(String text) {}
	String pollAction();
	@Override void close();

	final class Cef implements StageUi {
		private final CefRuntime runtime;
		private final WebLayer web;
		private final UiFrames frames = new UiFrames();

		Cef(CefRuntime runtime, Path profile, String document) {
			this.runtime = runtime;
			web = new WebLayer(runtime, profile, document, Stage.W, Stage.H, frames::offer);
		}

		public Backend backend() { return Backend.CEF; }
		public String phase() { return runtime.progress().phase().name(); }
		public boolean fallback() { return web.state() == WebLayer.State.FALLBACK; }
		public String diagnostic() { return web.diagnostic(); }
		public void present(String json) { web.present(json); }
		public void lighting(String json) { web.lighting(json); }
		public void tick() { web.tick(); }
		public void retry() { web.retry(); }
		public void move(int x, int y) { web.move(x, y); }
		public void mouse(int x, int y, boolean down) { web.mouse(x, y, down); }
		public String pollAction() { return web.pollAction(); }
		public void close() { web.close(); }

		boolean interactive() { return web.interactive(); }
		UiFrames.Patch poll() { return interactive() ? frames.poll() : null; }

		public Paint paint(Screen screen) {
			var patch = poll();
			if (patch == null) return null;
			screen.upload(patch);
			return new Paint(patch.pixels().remaining(), 0, 0);
		}

		public void resize(int width, int height) {
			frames.resize(width, height);
			web.resize(width, height);
		}

		public void replacePage(String document) {
			web.replacePage(document);
			frames.clear();
		}
	}
}
