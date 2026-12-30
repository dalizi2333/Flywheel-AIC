import java.nio.file.Files;
import java.nio.file.Path;

import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL43C;

import dev.flywheelui.web.WebPage;

/** A minimal host. Design pixels stay fixed as the window moves between different DPI monitors. */
public final class DesktopDemo {
	private final WebPage page;
	private final long window;
	private final int[] windowW = new int[1], windowH = new int[1];
	private final int[] fbW = new int[1], fbH = new int[1];
	private final double[] mouseX = new double[1], mouseY = new double[1];
	private int width, height, left, bottom;
	private float scale;
	private boolean repaint = true;

	private DesktopDemo(WebPage page, long window) {
		this.page = page;
		this.window = window;
	}

	public static void main(String[] args) throws Exception {
		if (args.length > 1) throw new IllegalArgumentException("Expected an optional self-contained HTML file");
		boolean test = args.length == 1 && args[0].equals("--smoke");
		if (!test) System.out.println("Loading Vue and WebAssembly…");
		try (var window = new ProbeWindow(false);
				var page = args.length == 0 || test ? WebPage.demo() : new WebPage(Files.readString(Path.of(args[0])))) {
			if (test) {
				smoke(window.handle, page);
				System.out.println("PASS desktop distribution");
				return;
			}
			var demo = new DesktopDemo(page, window.handle);
			demo.bind();
			GLFW.glfwSwapInterval(1);
			demo.paint();
			GLFW.glfwShowWindow(window.handle);
			while (!GLFW.glfwWindowShouldClose(window.handle)) {
				demo.paint();
				if (page.dirty() && demo.scale > 0) GLFW.glfwPollEvents();
				else GLFW.glfwWaitEvents();
			}
		}
	}

	static void smoke(long window, WebPage page) {
		var demo = new DesktopDemo(page, window);
		demo.paint();
		if (demo.paint()) throw new AssertionError("Static desktop repainted");
		// Window coordinates and framebuffer pixels can have different scales.
		double x = (demo.left + 745 * demo.scale) * demo.windowW[0] / demo.fbW[0];
		double y = (demo.fbH[0] - demo.bottom - demo.height + 410 * demo.scale) * demo.windowH[0] / demo.fbH[0];
		demo.pointer(x, y, GLFW.GLFW_PRESS);
		demo.pointer(x, y, GLFW.GLFW_RELEASE);
		if (!"count:1".equals(page.pollAction()) || !demo.paint()) throw new AssertionError("Desktop input");
	}

	private void bind() {
		GLFW.glfwSetWindowRefreshCallback(window, w -> repaint = true);
		GLFW.glfwSetFramebufferSizeCallback(window, (w, width, height) -> repaint = true);
		GLFW.glfwSetWindowFocusCallback(window, (w, focused) -> {
			if (!focused) page.mouse(-1, -1, false);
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
		GLFW.glfwSetCharCallback(window, (w, codepoint) -> page.input(Character.toString(codepoint)));
		GLFW.glfwSetKeyCallback(window, (w, key, scan, action, mods) -> {
			if (action == GLFW.GLFW_RELEASE) return;
			switch (key) {
				case GLFW.GLFW_KEY_ESCAPE -> GLFW.glfwSetWindowShouldClose(w, true);
				case GLFW.GLFW_KEY_TAB -> page.key("Tab");
				case GLFW.GLFW_KEY_SPACE -> page.key(" ");
				case GLFW.GLFW_KEY_ENTER -> page.key("Enter");
				case GLFW.GLFW_KEY_BACKSPACE -> page.key("Backspace");
			}
		});
	}

	private void pointer(double x, double y, int action) {
		if (windowW[0] <= 0 || windowH[0] <= 0 || scale <= 0) return;
		float px = (float) ((x * fbW[0] / windowW[0] - left) / scale);
		float py = (float) ((y * fbH[0] / windowH[0] - (fbH[0] - bottom - height)) / scale);
		if (action == -1) page.move(px, py);
		else page.mouse(px, py, action == GLFW.GLFW_PRESS);
	}

	private boolean paint() {
		String action;
		while ((action = page.pollAction()) != null) System.out.println(action);
		if (!repaint && !page.dirty()) return false;
		GLFW.glfwGetWindowSize(window, windowW, windowH);
		GLFW.glfwGetFramebufferSize(window, fbW, fbH);
		scale = Math.min(fbW[0] / 960f, fbH[0] / 540f);
		if (scale <= 0) return false;
		width = Math.round(960 * scale);
		height = Math.round(540 * scale);
		left = (fbW[0] - width) / 2;
		bottom = (fbH[0] - height) / 2;
		GL43C.glViewport(left, bottom, width, height);
		GL43C.glClearColor(.83f, .87f, .87f, 1);
		GL43C.glClear(GL43C.GL_COLOR_BUFFER_BIT);
		page.draw(960, 540, scale);
		GLFW.glfwSwapBuffers(window);
		repaint = false;
		return true;
	}
}
