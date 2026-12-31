import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.Executors;

import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL43C;

import dev.flywheelui.web.WebPage;

/** A fixed design or responsive document, with host-driven timers and no idle polling. */
public final class DesktopDemo {
	private final WebPage page;
	private final long window;
	private final boolean responsive;
	private final int[] windowW = new int[1], windowH = new int[1];
	private final int[] fbW = new int[1], fbH = new int[1];
	private final double[] mouseX = new double[1], mouseY = new double[1];
	private int width, height, left, bottom;
	private float scale;
	private boolean repaint = true, minimized, painted;

	private DesktopDemo(WebPage page, long window, boolean responsive) {
		this.responsive = responsive;
		this.page = page;
		this.window = window;
	}

	public static void main(String[] args) throws Exception {
		int clicks = 0;
		if (args.length > 0 && args[0].startsWith("--preheat=")) {
			clicks = Integer.parseInt(args[0].substring("--preheat=".length()));
			if (clicks < 0 || clicks > 512) throw new IllegalArgumentException("Expected --preheat=0..512");
			args = Arrays.copyOfRange(args, 1, args.length);
		}
		boolean responsive = args.length == 2 && args[0].equals("--responsive");
		if (!responsive && (args.length > 1 || args.length == 1 && args[0].startsWith("--") && !args[0].equals("--smoke")))
			throw new IllegalArgumentException("Expected [--preheat=N] followed by [--responsive] <page.html>, --smoke or no arguments");
		boolean test = args.length == 1 && args[0].equals("--smoke");
		if (!test) System.out.println("Loading Vue and WebAssembly…");
		Path path = args.length == 0 || test ? null : Path.of(args[args.length - 1]);
		try (var window = new ProbeWindow(false); var page = open(path, clicks)) {
			if (test) {
				smoke(window.handle, page).smokeResize();
				System.out.println("PASS desktop distribution");
				return;
			}
			var demo = new DesktopDemo(page, window.handle, responsive);
			if (responsive) GLFW.glfwSetWindowTitle(window.handle, "Flywheel UI   /   " + page.evaluate("document.title"));
			demo.bind();
			GLFW.glfwSwapInterval(1);
			demo.paint();
			GLFW.glfwShowWindow(window.handle);
			while (!GLFW.glfwWindowShouldClose(window.handle)) {
				demo.paint();
				double delay = demo.delay();
				if (delay <= 0) GLFW.glfwPollEvents();
				else if (Double.isFinite(delay)) GLFW.glfwWaitEventsTimeout(delay);
				else GLFW.glfwWaitEvents();
			}
		} finally {
			WebPage.shutdown();
		}
	}

	private static WebPage open(Path path, int clicks) throws IOException {
		if (clicks == 0) return path == null ? WebPage.demo() : new WebPage(Files.readString(path));
		// Only the built-in demo runs on the loader. Application code executes once,
		// on the GL owner, after the isolated context and worker have been closed.
		long start = System.nanoTime();
		System.out.printf(Locale.ROOT, "Preheating the isolated sample with %d clicks…%n", clicks);
		String html;
		try (var worker = Executors.newSingleThreadExecutor()) {
			var preheat = WebPage.warmUpAsync(worker, clicks);
			html = path == null ? null : Files.readString(path);
			preheat.join();
		}
		System.out.printf(Locale.ROOT, "Preheat and file read took %.1f ms before opening the page%n",
				(System.nanoTime() - start) * 1e-6);
		return html == null ? WebPage.demo() : new WebPage(html);
	}

	// PageProbe reuses the unchanged 960 × 540 window after exercising pointer input.
	static DesktopDemo smoke(long window, WebPage page) {
		var demo = new DesktopDemo(page, window, false);
		demo.paint();
		if (demo.paint()) throw new AssertionError("Static desktop repainted");
		// Window coordinates and framebuffer pixels can have different scales.
		double x = (demo.left + 745 * demo.scale) * demo.windowW[0] / demo.fbW[0];
		double y = (demo.fbH[0] - demo.bottom - demo.height + 410 * demo.scale) * demo.windowH[0] / demo.fbH[0];
		demo.pointer(x, y, GLFW.GLFW_PRESS);
		demo.pointer(x, y, GLFW.GLFW_RELEASE);
		if (!"count:1".equals(page.pollAction()) || !demo.paint()) throw new AssertionError("Desktop input");
		if (!Double.isInfinite(demo.delay())) throw new AssertionError("Idle desktop must sleep");
		return demo;
	}

	// Only the standalone distribution check owns the window and can resize it.
	private void smokeResize() {
		page.evaluate("requestAnimationFrame(() => { document.body.style.backgroundColor = 'black' })");
		if (delay() > 0 || !paint() || !Double.isInfinite(delay()))
			throw new AssertionError("Wake on frame and return to idle");
		var flexible = new DesktopDemo(page, window, true);
		flexible.bind();
		GLFW.glfwSetWindowSize(window, 640, 480);
		GLFW.glfwPollEvents();
		if (!flexible.paint() || !"640x480".equals(page.evaluate("innerWidth + 'x' + innerHeight")))
			throw new AssertionError("Responsive viewport");
		flexible.iconify(true);
		if (flexible.paint() || !Double.isInfinite(flexible.delay()) || !"hidden".equals(page.evaluate("document.visibilityState")))
			throw new AssertionError("Minimized desktop");
		flexible.iconify(false);
		if (!flexible.paint() || !"visible".equals(page.evaluate("document.visibilityState")))
			throw new AssertionError("Restored desktop");
	}

	private double delay() {
		if (minimized || scale <= 0) return Double.POSITIVE_INFINITY;
		if (page.dirty()) return 0;
		double remaining = page.waitSeconds();
		// A visible swap is paced by vsync. rAF callbacks without drawing should
		// still yield to the OS rather than polling at unbounded speed.
		return remaining <= 0 && !painted ? 1. / 60 : remaining;
	}

	private void iconify(boolean hidden) {
		if (hidden == minimized) return;
		minimized = hidden;
		if (hidden) page.pause();
		else {
			page.resume();
			repaint = true;
		}
	}

	private void bind() {
		GLFW.glfwSetWindowIconifyCallback(window, (w, hidden) -> iconify(hidden));
		GLFW.glfwSetWindowRefreshCallback(window, w -> repaint = true);
		GLFW.glfwSetFramebufferSizeCallback(window, (w, width, height) -> repaint = true);
		GLFW.glfwSetWindowFocusCallback(window, (w, focused) -> {
			if (!focused) page.cancelPointer();
		});
		GLFW.glfwSetCursorEnterCallback(window, (w, inside) -> {
			if (!inside) page.move(-1, -1);
		});
		GLFW.glfwSetCursorPosCallback(window, (w, x, y) -> pointer(x, y, -1));
		GLFW.glfwSetMouseButtonCallback(window, (w, button, action, mods) -> {
			if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) return;
			GLFW.glfwGetCursorPos(w, mouseX, mouseY);
			pointer(mouseX[0], mouseY[0], action);
		});
		GLFW.glfwSetScrollCallback(window, (w, dx, dy) -> {
			if (scale <= 0 || windowW[0] <= 0 || windowH[0] <= 0) return;
			GLFW.glfwGetCursorPos(w, mouseX, mouseY);
			page.wheel(cssX(mouseX[0]), cssY(mouseY[0]), (float) -dx * 3, (float) -dy * 3, 1);
		});
		GLFW.glfwSetCharCallback(window, (w, codepoint) -> page.input(Character.toString(codepoint)));
		GLFW.glfwSetKeyCallback(window, (w, key, scan, action, mods) -> {
			if (action == GLFW.GLFW_RELEASE) return;
			boolean shift = (mods & GLFW.GLFW_MOD_SHIFT) != 0, ctrl = (mods & GLFW.GLFW_MOD_CONTROL) != 0;
			String code = switch (key) {
				case GLFW.GLFW_KEY_ESCAPE -> "Escape";
				case GLFW.GLFW_KEY_TAB -> "Tab";
				case GLFW.GLFW_KEY_SPACE -> " ";
				case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> "Enter";
				case GLFW.GLFW_KEY_BACKSPACE -> "Backspace";
				case GLFW.GLFW_KEY_DELETE -> "Delete";
				case GLFW.GLFW_KEY_LEFT -> "ArrowLeft";
				case GLFW.GLFW_KEY_RIGHT -> "ArrowRight";
				case GLFW.GLFW_KEY_UP -> "ArrowUp";
				case GLFW.GLFW_KEY_DOWN -> "ArrowDown";
				case GLFW.GLFW_KEY_HOME -> "Home";
				case GLFW.GLFW_KEY_END -> "End";
				default -> GLFW.glfwGetKeyName(key, scan);
			};
			if (code != null && !page.handleKey(code, shift, ctrl) && key == GLFW.GLFW_KEY_ESCAPE)
				GLFW.glfwSetWindowShouldClose(w, true);
		});
	}

	private float cssX(double x) { return (float) ((x * fbW[0] / windowW[0] - left) / scale); }
	private float cssY(double y) { return (float) ((y * fbH[0] / windowH[0] - (fbH[0] - bottom - height)) / scale); }

	private void pointer(double x, double y, int action) {
		if (windowW[0] <= 0 || windowH[0] <= 0 || scale <= 0) return;
		float px = cssX(x), py = cssY(y);
		if (action == -1) page.move(px, py);
		else page.mouse(px, py, action == GLFW.GLFW_PRESS);
	}

	private boolean paint() {
		painted = false;
		if (minimized) return false;
		page.tick();
		String action;
		while ((action = page.pollAction()) != null) System.out.println(action);
		if (!repaint && !page.dirty()) return false;
		GLFW.glfwGetWindowSize(window, windowW, windowH);
		GLFW.glfwGetFramebufferSize(window, fbW, fbH);
		int logicalWidth = responsive ? windowW[0] : 960, logicalHeight = responsive ? windowH[0] : 540;
		scale = logicalWidth <= 0 || logicalHeight <= 0 ? 0 :
				Math.min((float) fbW[0] / logicalWidth, (float) fbH[0] / logicalHeight);
		if (scale <= 0) return false;
		width = Math.round(logicalWidth * scale);
		height = Math.round(logicalHeight * scale);
		left = (fbW[0] - width) / 2;
		bottom = (fbH[0] - height) / 2;
		GL43C.glViewport(left, bottom, width, height);
		GL43C.glClearColor(.83f, .87f, .87f, 1);
		GL43C.glClear(GL43C.GL_COLOR_BUFFER_BIT);
		page.draw(logicalWidth, logicalHeight, scale);
		painted = true;
		GLFW.glfwSwapBuffers(window);
		repaint = false;
		return true;
	}
}
