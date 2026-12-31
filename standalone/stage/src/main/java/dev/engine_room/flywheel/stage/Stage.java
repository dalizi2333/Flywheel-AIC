package dev.engine_room.flywheel.stage;

import static org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MAJOR;
import static org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MINOR;
import static org.lwjgl.glfw.GLFW.GLFW_FALSE;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_0;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_1;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_9;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_A;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_DELETE;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_END;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_F11;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_F5;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_F6;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_F7;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_F8;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_F9;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_HOME;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_INSERT;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_KP_0;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_KP_9;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_P;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_PAGE_DOWN;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_PAGE_UP;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_R;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_SPACE;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_TAB;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_UP;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_Z;
import static org.lwjgl.glfw.GLFW.GLFW_MOD_CONTROL;
import static org.lwjgl.glfw.GLFW.GLFW_MOD_SHIFT;
import static org.lwjgl.glfw.GLFW.GLFW_MOD_SUPER;
import static org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT;
import static org.lwjgl.glfw.GLFW.GLFW_OPENGL_CORE_PROFILE;
import static org.lwjgl.glfw.GLFW.GLFW_OPENGL_PROFILE;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;
import static org.lwjgl.glfw.GLFW.GLFW_REPEAT;
import static org.lwjgl.glfw.GLFW.GLFW_RESIZABLE;
import static org.lwjgl.glfw.GLFW.GLFW_TRUE;
import static org.lwjgl.glfw.GLFW.GLFW_VISIBLE;
import static org.lwjgl.glfw.GLFW.glfwCreateWindow;
import static org.lwjgl.glfw.GLFW.glfwGetCurrentContext;
import static org.lwjgl.glfw.GLFW.glfwGetCursorPos;
import static org.lwjgl.glfw.GLFW.glfwGetKey;
import static org.lwjgl.glfw.GLFW.glfwGetTime;
import static org.lwjgl.glfw.GLFW.glfwInit;
import static org.lwjgl.glfw.GLFW.glfwMakeContextCurrent;
import static org.lwjgl.glfw.GLFW.glfwPollEvents;
import static org.lwjgl.glfw.GLFW.glfwSetCharCallback;
import static org.lwjgl.glfw.GLFW.glfwSetCursorEnterCallback;
import static org.lwjgl.glfw.GLFW.glfwSetCursorPosCallback;
import static org.lwjgl.glfw.GLFW.glfwSetKeyCallback;
import static org.lwjgl.glfw.GLFW.glfwSetMouseButtonCallback;
import static org.lwjgl.glfw.GLFW.glfwSetScrollCallback;
import static org.lwjgl.glfw.GLFW.glfwSetWindowFocusCallback;
import static org.lwjgl.glfw.GLFW.glfwSetWindowTitle;
import static org.lwjgl.glfw.GLFW.glfwSwapBuffers;
import static org.lwjgl.glfw.GLFW.glfwSwapInterval;
import static org.lwjgl.glfw.GLFW.glfwTerminate;
import static org.lwjgl.glfw.GLFW.glfwWaitEventsTimeout;
import static org.lwjgl.glfw.GLFW.glfwWindowHint;
import static org.lwjgl.glfw.GLFW.glfwWindowShouldClose;
import static org.lwjgl.opengl.GL43C.GL_BGRA;
import static org.lwjgl.opengl.GL43C.GL_COLOR_BUFFER_BIT;
import static org.lwjgl.opengl.GL43C.GL_DEPTH_BUFFER_BIT;
import static org.lwjgl.opengl.GL43C.GL_DEPTH_TEST;
import static org.lwjgl.opengl.GL43C.GL_NO_ERROR;
import static org.lwjgl.opengl.GL43C.GL_UNSIGNED_BYTE;
import static org.lwjgl.opengl.GL43C.glClear;
import static org.lwjgl.opengl.GL43C.glClearColor;
import static org.lwjgl.opengl.GL43C.glEnable;
import static org.lwjgl.opengl.GL43C.glGetError;
import static org.lwjgl.opengl.GL43C.glReadPixels;

import java.awt.Color;
import java.awt.Font;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import javax.imageio.ImageIO;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL;

import dev.engine_room.flywheel.api.render.Renderer;
import dev.engine_room.flywheel.render.gl.ActorMesh;
import dev.engine_room.flywheel.scene.Preset;

/** Desktop sample. A native dialogue is present from frame zero, including offline first run. */
public final class Stage {
	static final int W = 960, H = 540;

	private static void mark(String phase) {
		if (Boolean.getBoolean("aic.timings"))
			System.out.println("STAGE_START " + phase + " " + (System.currentTimeMillis()
					- ProcessHandle.current().info().startInstant().orElseThrow().toEpochMilli()));
	}

	private record Options(Path input, Path screenshot, boolean console, boolean headless, int port) {
		static Options parse(String[] args) {
			var paths = new ArrayList<Path>();
			int port = -1;
			boolean console = false, headless = false;
			for (String arg : args) {
				if ("--console".equals(arg)) console = true;
				else if ("--headless".equals(arg)) headless = true;
				else if ("--debug".equals(arg)) port = 0;
				else if (arg.startsWith("--debug=")) {
					port = Integer.parseInt(arg.substring(8));
					if (port < 0 || port > 65535) throw new IllegalArgumentException("Invalid debug port");
				} else if (arg.startsWith("--")) throw new IllegalArgumentException("Unknown flag " + arg);
				else paths.add(Path.of(arg));
			}
			if (paths.size() > 2 || headless && (paths.size() > 1 || !console && port < 0))
				throw new IllegalArgumentException("Expected a project and optional PNG. Headless needs --console or --debug.");
			return new Options(paths.isEmpty() ? Path.of(java.nio.file.Files.exists(Path.of("game.json")) ? "game.json" : "story.js") : paths.getFirst(),
					paths.size() == 2 ? paths.get(1) : null, console, headless, port);
		}
	}

	public static void main(String[] args) throws Exception {
		if (List.of(args).contains("--help")) {
			System.out.println("stage [--console] [--debug[=port]] [--headless] game.json|story.js|scene.json|model [frame.png]");
			System.out.println("Stage uses Flywheel UI. Supply a self-contained flywheel.html beside game.json or story.js to customize it.");
			return;
		}
		if (!StageUi.ID.equals(System.getProperty("aic.ui", StageUi.ID)))
			throw new IllegalArgumentException("Stage uses Flywheel UI. Remove -Daic.ui and port custom pages to flywheel.html.");
		var options = Options.parse(args);
		if (options.headless) {
			try (var project = new StageProject(options.input, data -> new VirtualModel());
					var control = new StageControl(project, options.console, options.port)) {
				project.view = "headless";
				long previous = System.nanoTime();
				while (!project.quitting) {
					long now = System.nanoTime();
					if (project.drawing() && !project.paused) project.time += (now - previous) * 1e-9;
					previous = now;
					if (project.drawing()) project.scene().draw((float)project.time);
					control.drain();
					Thread.sleep(16);
				}
			}
			return;
		}

		if (!glfwInit()) throw new IllegalStateException("GLFW unavailable");
		try {
			boolean visible = options.screenshot == null && !StageBench.enabled() && !Boolean.getBoolean("aic.hidden");
			glfwWindowHint(GLFW_VISIBLE, visible ? GLFW_TRUE : GLFW_FALSE);
			glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 4);
			glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3);
			glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
			glfwWindowHint(GLFW_RESIZABLE, GLFW_TRUE);
			long window = glfwCreateWindow(W, H, "Flywheel-AIC Stage", 0, 0);
			if (window == 0) throw new IllegalStateException("Requires OpenGL 4.3");
			mark("window");
			glfwMakeContextCurrent(window);
			GL.createCapabilities();
			glfwSwapInterval(StageBench.enabled() ? 0 : 1);
			glClearColor(1, .82f, .58f, 1);
			glClear(GL_COLOR_BUFFER_BIT);
			glfwSwapBuffers(window);
			glfwPollEvents();
			runWindow(window, options);
		} finally {
			if (glfwGetCurrentContext() != 0) org.lwjgl.glfw.Callbacks.glfwFreeCallbacks(glfwGetCurrentContext());
			glfwTerminate();
		}
	}

	/** Console-only runs still validate the cast and sample motion, without creating a window or UI page. */
	static final class VirtualModel implements Renderer.Model, Renderer.Instance {
		public Renderer.Instance instantiate() { return this; }
		public void update(ByteBuffer locals, float seconds, boolean reset) {}
		public void draw(float[] viewProjection) {}
		public void drawAttached(Renderer.Model prop, int bone, float[] socket, float[] viewProjection) {}
		public void close() {}
	}

	private static StageProject open(Path path, long window, StageWindow desktop, Screen screen, StageUi web, StageShaders shaders, StagePage source) throws IOException {
		if (!StageProject.isGame(path)) return new StageProject(path, ActorMesh::new, source);
		// Title pages have no scene. Only the GLFW thread will instantiate the renderer, on chapter entry.
		var pending = CompletableFuture.supplyAsync(() -> {
			try { return new StageProject(path, shaders.actors, source); }
			catch (IOException e) { throw new java.io.UncheckedIOException(e); }
		}, task -> Thread.ofPlatform().daemon().name("stage-pages").start(task));
		String phase = null;
		String loadingShot = System.getProperty("aic.loadingShot");
		var loadingPacer = StageBench.enabled() ? null : new DisplayPacer(window);
		while (!pending.isDone()) {
			if (glfwWindowShouldClose(window) || glfwGetKey(window, GLFW_KEY_ESCAPE) == GLFW_PRESS) {
				pending.thenAccept(StageProject::close);
				return null;
			}
			if (loadingPacer != null) loadingPacer.begin(DisplaySettings.DEFAULTS);
			web.tick();
			String status = web.phase();
			if (!status.equals(phase)) {
				phase = status;
				screen.upload(StageOverlay.loading(phase));
			}
			var picture = desktop.measure();
			if (!picture.valid() || loadingPacer != null && loadingPacer.minimized()) {
				glfwWaitEventsTimeout(.02);
				continue;
			}
			picture.apply();
			screen.loading((float)glfwGetTime());
			screen.draw(true);
			if (loadingShot != null) {
				capture(Path.of(loadingShot), picture.framebufferWidth(), picture.framebufferHeight());
				loadingShot = null;
			}
			glfwSwapBuffers(window);
			if (loadingPacer == null) glfwWaitEventsTimeout(.008);
			else {
				glfwPollEvents();
				loadingPacer.finish();
			}
		}
		mark("menu_script");
		return pending.join();
	}

	private static void runWindow(long window, Options options) throws Exception {
		Path screenshot = options.screenshot;
		Path path = options.input.toRealPath();
		var desktop = new StageWindow(window);
		try (var screen = new Screen()) {
			desktop.measure().apply();
			screen.loading(0);
			glfwSwapBuffers(window);
			glfwPollEvents();
			mark("first_frame");
			var source = StagePage.read(path);
			try (var effects = StageProject.isGame(path) ? new StageShaders(path.getParent()) : null;
				 var web = new StageUi(source.html());
				 var project = open(path, window, desktop, screen, web, effects, source)) {
				if (project == null) return;
				project.window(effects, options.screenshot == null && !Boolean.getBoolean("aic.mute"));
				try (var control = new StageControl(project, options.console, options.port);
					 var bench = StageBench.open()) {
					play(window, desktop, screenshot, project, control, screen, web, source.html(), effects, bench);
				}
			}
		} finally {
			StageUi.shutdown();
		}
	}

	private static void play(long window, StageWindow desktop, Path screenshot, StageProject project, StageControl control, Screen screen,
			StageUi web, String document, StageShaders effects, StageBench bench) throws Exception {
		boolean smoke = screenshot != null;
		var pacer = bench == null ? new DisplayPacer(window) : null;
		if (smoke && bench != null) throw new IllegalArgumentException("Use either benchmark or screenshot");
		int sweepHz = bench == null ? 0 : Integer.getInteger("aic.sweepHz",0);
		if (sweepHz < 0 || sweepHz > 120) throw new IllegalArgumentException("Expected sweep rate 0..120 Hz");
		double nextLight = 0;
		StageLight sent = null;
		boolean ready = false;
		String loading = null;
		var input = new Controls(project, web, desktop);
		input.bind(window);
		if (smoke || bench != null) {
			for (String a : System.getProperty("aic.buttons","").split(",")) {
				if (!a.isBlank()) project.button(a);
			}
			project.time = Double.parseDouble(System.getProperty("aic.time","1.95"));
			for (String a : System.getProperty("aic.answers","").split(",")) {
				if (!a.isBlank()) project.advance(Integer.parseInt(a));
			}
		}
		double previous = glfwGetTime();
		double uiClock = smoke ? project.time : 0;
		int revision = -1;
		String lastTitle = "";
		long deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(5);
		while (!glfwWindowShouldClose(window) && !project.quitting) {
			control.drain();
			for (var event = web.pollAction(); event != null; event = web.pollAction()) input.event(event);
			boolean lightChanged = false;
			if (effects != null) {
				if (sweepHz > 0 && project.drawing() && project.time >= nextLight) {
					var sun = StageLight.SUN;
					project.previewLight(new StageLight(List.of((float)Math.sin(project.time * 2), .5f,.68f),
							sun.radiance(),sun.ambient(),project.light().pbr()));
					nextLight = project.time + 1.0 / sweepHz;
				}
				StageLight current = project.light();
				effects.lighting(current);
				if (!current.equals(sent)) {
					web.lighting(StageProject.JSON.toJson(project.webLight(current)));
					sent = current;
					lightChanged = true;
				}
			}
			boolean screenChanged = desktop.update(project.windowSettings(), web);
			project.windowStatus = desktop.status();
			var picture = desktop.viewport();
			if (pacer != null) {
				screenChanged |= pacer.begin(project.display());
				project.displayStatus = pacer.status();
			}
			boolean changed = revision != project.revision() || screenChanged;
			if (changed) {
				revision = project.revision();
				if (!Objects.equals(document, project.page())) {
					document = project.page();
					web.replacePage(document);
					input.html = false;
				}
				web.present(StageProject.JSON.toJson(project.presentation()));
				if (!input.html) {
					loading = null;
					if (!project.game() && !web.fallback())
						screen.upload(nativeText(project));
				}
			}
			control.sync();
			web.tick();
			// Keep processing input, page and debug requests, but leave the last complete texture intact.
			if (!picture.valid() || pacer != null && !smoke && pacer.minimized()) {
				if (pacer != null && pacer.minimized()) {
					glfwPollEvents();
					pacer.finish();
				} else glfwWaitEventsTimeout(.02);
				continue;
			}
			if (bench != null) bench.beforePaint();
			var frame = web.paint(screen);
			if (bench != null) bench.afterPaint();
			if (web.fallback()) {
				if (changed || input.html || !project.view.equals("native")) screen.upload(nativeText(project));
				input.html = false;
			} else if (frame != null) {
				input.html = true;
			}
			project.view = input.html ? StageUi.ID : web.fallback() ? "native" : "loading";
			String title = "Flywheel-AIC Stage    /    " + project.view + (project.paused ? "    /    PAUSED" : "")
					+ (input.html && effects != null && effects.ui.active() ? "    /    UI " + project.filter().mode() : "")
					+ (effects != null && project.drawing() ? (project.light().pbr() ? "    /    PBR" : "    /    CEL") : "")
					+ (input.error == null ? "" : "    /    " + input.error);
			if (!title.equals(lastTitle)) {
				glfwSetWindowTitle(window, title);
				lastTitle = title;
				if (project.view.equals("native")) System.err.println(web.diagnostic());
			}
			picture.apply();
			double now = glfwGetTime();
			if (!smoke && project.drawing() && !project.paused) project.time += now - previous;
			boolean processScene = effects != null && project.drawing() && !project.view.equals("loading");
			if (bench != null) {
				if (web.fallback() || !project.drawing())
					throw new IllegalStateException("Benchmark requires a story and working Web UI. Use -Daic.buttons=start");
				if (input.html) bench.begin(picture.framebufferWidth(), picture.framebufferHeight(), frame, lightChanged);
			}
			if (processScene) effects.scene.begin(desktop.sceneWidth(), desktop.sceneHeight(),
					desktop.sceneWidth() != picture.width() || desktop.sceneHeight() != picture.height());
			glClear(GL_DEPTH_BUFFER_BIT);
			if (project.game() && project.view.equals("loading")) {
				String phase = web.phase();
				if (!phase.equals(loading)) {
					loading = phase;
					screen.upload(StageOverlay.loading(phase));
				}
				screen.loading((float)now);
			} else screen.draw(false);
			if (bench != null) bench.actors();
			if (project.drawing()) {
				glEnable(GL_DEPTH_TEST);
				project.scene().draw((float)project.time);
			}
			if (bench != null) bench.afterActors();
			if (processScene) effects.scene.end((float)project.time);
			if (!smoke && !project.paused) uiClock += now - previous;
			if (bench != null) bench.ui();
			if (input.html && effects != null) {
				var filter = project.filter();
				screen.drawUi(effects.ui, filter.mode(), filter.strength(), (float)uiClock);
			} else screen.draw(true);
			if (bench != null) bench.afterUi();
			previous = now;
			if (smoke && (input.html || web.fallback())) {
				capture(screenshot, picture.framebufferWidth(), picture.framebufferHeight());
				System.out.println("STAGE_WINDOW " + project.windowStatus);
				if (input.html == Boolean.getBoolean("aic.expectFallback")) throw new AssertionError(title + " " + web.diagnostic());
				System.out.println(input.html ? "STAGE_FLYWHEEL_PASS" : "STAGE_NATIVE_FALLBACK_PASS");
				return;
			}
			if ((smoke || bench != null && !ready) && System.nanoTime() > deadline) throw new AssertionError("Web UI timeout");
			glfwSwapBuffers(window);
			if (!ready && !project.view.equals("loading")) {
				ready = true;
				mark(project.view);
			}
			glfwPollEvents();
			if (bench != null && bench.end()) break;
			if (pacer != null && !smoke && !project.quitting) pacer.finish();
		}
	}

	static final class Controls {
		final StageProject project;
		final StageUi web;
		boolean html;
		String error;
		final StageWindow desktop;
		final double[] cursorX = new double[1], cursorY = new double[1];

		Controls(StageProject project, StageUi web, StageWindow desktop) {
			this.project = project;
			this.web = web;
			this.desktop = desktop;
		}

		void bind(long window) {
			glfwSetKeyCallback(window, (w, key, scan, action, mods) -> {
				if (action != GLFW_PRESS && action != GLFW_REPEAT) return;
				if (project.game() && project.view.equals("loading") && key != GLFW_KEY_ESCAPE && key != GLFW_KEY_F5) return;
				try {
					if (html) {
						boolean shift = (mods & GLFW_MOD_SHIFT) != 0;
						boolean ctrl = (mods & (GLFW_MOD_CONTROL | GLFW_MOD_SUPER)) != 0;
						String name = keyName(key, shift);
						if (name != null && web.key(name, shift, ctrl)) return;
					}
					if (action != GLFW_PRESS) return;
					error = null;
					switch (key) {
						case GLFW_KEY_ESCAPE -> project.previousPage();
						case GLFW_KEY_R -> web.retry();
						case GLFW_KEY_F5 -> project.reload();
						case GLFW_KEY_F11 -> project.toggleFullscreen();
						case GLFW_KEY_F6 -> {
							if (project.graphical()) {
								String diagnostic = project.reloadShaders().get("diagnostic").getAsString();
								if (!diagnostic.isEmpty()) error = diagnostic.lines().findFirst().orElse("Shader error");
							}
						}
						case GLFW_KEY_F8 -> {
							if (project.graphical()) project.cycleLight((mods & GLFW_MOD_SHIFT) != 0);
						}
						case GLFW_KEY_F9 -> {
							if (project.graphical()) project.previewLight(project.light().enabled(!project.light().pbr()));
						}
						case GLFW_KEY_F7 -> {
							if (html && project.graphical()) project.cycleFilter((mods & GLFW_MOD_SHIFT) != 0);
						}
						case GLFW_KEY_BACKSPACE -> { if (project.menu()) project.previousPage(); else if (project.story()) project.back(); }
						case GLFW_KEY_P -> { if (project.drawing()) project.pause(!project.paused); }
						case GLFW_KEY_SPACE, GLFW_KEY_ENTER -> {
							if (project.menu()) clickIndex(0);
							else if (!project.story()) project.pause(!project.paused);
							else if (project.dialogue().choices().isEmpty()) event("next");
						}
						case GLFW_KEY_LEFT -> project.time = Math.max(0, project.time - 1);
						case GLFW_KEY_RIGHT -> project.time++;
						default -> {
							int i = key - GLFW_KEY_1;
							if (project.menu()) clickIndex(i);
							else if (project.story()) {
								if (i >= 0 && i < project.dialogue().choices().size()) event("choice:" + i);
							} else if (key == GLFW_KEY_0) project.scene().resume(project.scene().firstId());
							else if (i >= 0 && i < Preset.values().length)
								project.scene().play(project.scene().firstId(), Preset.values()[i]);
						}
					}
				} catch (Exception e) { fail(e); }
			});
			// GLFW supplies committed Unicode scalars, including IME output.
			// Do not derive text from the layout-independent key callback.
			glfwSetCharCallback(window, (w, codepoint) -> {
				if (html && !Character.isISOControl(codepoint)) web.input(Character.toString(codepoint));
			});
			glfwSetScrollCallback(window, (w, dx, dy) -> {
				if (!html) return;
				glfwGetCursorPos(w,cursorX,cursorY);
				scroll(cursorX[0],cursorY[0],dx,dy);
			});
			glfwSetWindowFocusCallback(window, (w, focused) -> {
				// Cancel before GLFW sends synthetic button releases on focus loss.
				if (!focused && html) web.cancelPointer();
			});
			glfwSetCursorPosCallback(window, (w, cx, cy) -> move(cx,cy));
			glfwSetCursorEnterCallback(window, (w, inside) -> {
				if (html && !inside) web.move(-1,-1);
			});
			glfwSetMouseButtonCallback(window, (w, button, action, mods) -> {
				if (button != GLFW_MOUSE_BUTTON_LEFT) return;
				glfwGetCursorPos(w,cursorX,cursorY);
				mouse(cursorX[0],cursorY[0],action);
			});
		}

		// Function keys remain host shortcuts even while editing a web control.
		private static String keyName(int key, boolean shift) {
			if (key >= GLFW_KEY_A && key <= GLFW_KEY_Z)
				return Character.toString((shift ? 'A' : 'a') + key - GLFW_KEY_A);
			if (key >= GLFW_KEY_0 && key <= GLFW_KEY_9) return Character.toString(key);
			if (key >= GLFW_KEY_KP_0 && key <= GLFW_KEY_KP_9) return Character.toString('0' + key - GLFW_KEY_KP_0);
			return switch (key) {
				case GLFW_KEY_TAB -> "Tab";
				case GLFW_KEY_ENTER, GLFW_KEY_KP_ENTER -> "Enter";
				case GLFW_KEY_ESCAPE -> "Escape";
				case GLFW_KEY_SPACE -> " ";
				case GLFW_KEY_BACKSPACE -> "Backspace";
				case GLFW_KEY_DELETE -> "Delete";
				case GLFW_KEY_INSERT -> "Insert";
				case GLFW_KEY_HOME -> "Home";
				case GLFW_KEY_END -> "End";
				case GLFW_KEY_PAGE_UP -> "PageUp";
				case GLFW_KEY_PAGE_DOWN -> "PageDown";
				case GLFW_KEY_LEFT -> "ArrowLeft";
				case GLFW_KEY_RIGHT -> "ArrowRight";
				case GLFW_KEY_UP -> "ArrowUp";
				case GLFW_KEY_DOWN -> "ArrowDown";
				default -> null;
			};
		}

		void scroll(double cx, double cy, double dx, double dy) {
			if (!html) return;
			var p = desktop.map(cx,cy,true);
			if (p.inside()) web.wheel(p.x(), p.y(), (float)(-3*dx), (float)(-3*dy));
		}

		void move(double cx, double cy) {
			if (html) {
				var p = desktop.map(cx,cy,true);
				web.move(p.x(),p.y());
			}
		}

		void mouse(double cx, double cy, int action) {
			if (project.game() && project.view.equals("loading")) return;
			var p = desktop.map(cx,cy,html);
			int x = p.x(), y = p.y();
			if (html) {
				if (p.inside() || action == GLFW_RELEASE) web.mouse(x, y, action == GLFW_PRESS);
				return;
			}
			if (!p.inside()) return;
			if (action == GLFW_PRESS && project.menu()) {
				if (x >= 56 && x < 430 && y >= 170 && (y-170)%59 < 51) clickIndex((y-170)/59);
			} else if (project.story() && action == GLFW_PRESS) {
				if (y >= 27 && y < 64 && x >= 548 && (x-548)%124 < 114) clickIndex((x-548)/124);
				int count = project.dialogue().choices().size();
				if (count == 0 && y >= 380) event("next");
				if (count > 0 && x >= 470 && x < 920 && y >= 360-count*50 && y < 360)
					event("choice:" + ((y-360+count*50)/50));
			}
		}

		void clickIndex(int i) {
			if (i >= 0 && i < project.actions().size()) event("action:" + project.actions().get(i).name());
		}

		void event(String action) {
			try {
				error = null;
				if (action.startsWith("action:")) project.button(action.substring(7));
				else if (!project.story()) return;
				else if (action.equals("next") && project.dialogue().ended()) project.restart();
				else project.advance(action.equals("next") ? -1 : Integer.parseInt(action.substring(7)));
			} catch (Exception e) { fail(e); }
		}

		void fail(Exception e) {
			error = String.valueOf(e.getMessage()).lines().findFirst().orElse("Project error");
			System.err.println(error);
			if (project.game()) project.report(error);
		}
	}

	private static ByteBuffer nativeText(StageProject project) {
		if (project.menu()) return StageOverlay.menu(project);
		var d = project.dialogue();
		var image = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB_PRE);
		var g = image.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		var paper = new Color(255, 251, 235, 248);
		var ink = new Color(0x402619);
		g.setColor(paper);
		g.fillRoundRect(42, 383, 876, 132, 26, 26);
		g.setColor(new Color(0xa94b20));
		g.fillRoundRect(64, 360, 322, 37, 22, 22);
		g.setColor(Color.WHITE);
		g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 19));
		if (d.speaker().length() > 14) g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
		var state = project.presentation();
		var strings = state.getAsJsonObject("strings");
		String end = strings != null && strings.has("uiEnd") ? strings.get("uiEnd").getAsString() : "终幕";
		g.drawString(d.ended() ? end : d.speaker(), 87, 386);
		g.setColor(ink);
		int size = state.has("scale") && state.get("scale").getAsDouble() > 1 ? 23 : 20;
		g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, size));
		String finish = strings != null && strings.has("uiEndText") ? strings.get("uiEndText").getAsString() : "本段结束。按回车重新开始。";
		String line = d.ended() ? finish : d.text();
		int x = 80, y = 433;
		for (int i = 0; i < line.length();) {
			int code = line.codePointAt(i);
			i += Character.charCount(code);
			int width = g.getFontMetrics().charWidth(code);
			if (code == 10 || x + width > 877) { x = 80; y += 27; }
			if (code == 10) continue;
			g.drawString(Character.toString(code), x, y);
			x += width;
		}
		for (int i = 0; i < d.choices().size(); i++) {
			y = 360 + (i - d.choices().size()) * 50;
			g.setColor(paper);
			g.fillRoundRect(470, y, 450, 43, 18, 18);
			g.setColor(ink);
			int font = 17;
			do g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, font--));
			while (font >= 12 && g.getFontMetrics().stringWidth(d.choices().get(i)) > 380);
			g.drawString((i+1) + "   " + d.choices().get(i), 486, y+29);
		}
		StageOverlay.toolbar(g, project);
		g.dispose();
		var pixels = BufferUtils.createByteBuffer(W * H * 4);
		pixels.asIntBuffer().put(((java.awt.image.DataBufferInt) image.getRaster().getDataBuffer()).getData());
		return pixels;
	}

	private static void capture(Path path, int w, int h) throws IOException {
		var image = new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
		var buffer = BufferUtils.createByteBuffer(w*h*4);
		glReadPixels(0,0,w,h,GL_BGRA,GL_UNSIGNED_BYTE,buffer);
		if (glGetError() != GL_NO_ERROR) throw new AssertionError("GL error");
		for (int y=0; y<h; y++) for (int x=0; x<w; x++) image.setRGB(x,h-y-1,buffer.getInt((y*w+x)*4));
		ImageIO.write(image, "png", path.toFile());
	}
}
