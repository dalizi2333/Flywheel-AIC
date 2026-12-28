package dev.engine_room.flywheel.stage;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL43C.*;
import org.lwjgl.opengl.GL;

/** Exercise focus loss and minimize/restore on the window thread. Run on an interactive desktop. */
public final class DisplayCheck {
	public static void main(String[] args) {
		if (!glfwInit()) throw new IllegalStateException("GLFW unavailable");
		try {
			glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
			glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR,4);
			glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR,3);
			glfwWindowHint(GLFW_OPENGL_PROFILE,GLFW_OPENGL_CORE_PROFILE);
			long window = glfwCreateWindow(480,270,"Stage display check",0,0);
			if (window == 0) throw new IllegalStateException("No display");
			glfwMakeContextCurrent(window);
			GL.createCapabilities();
			var pacer = new DisplayPacer(window);
			var prefs = DisplaySettings.DEFAULTS;
			measure(window,pacer,prefs,"background",false,false,15);
			glfwShowWindow(window);
			glfwFocusWindow(window);
			measure(window,pacer,prefs,"foreground",true,false,60);
			glfwIconifyWindow(window);
			measure(window,pacer,prefs,"minimized",false,true,0);
			glfwRestoreWindow(window);
			glfwFocusWindow(window);
			measure(window,pacer,prefs,"restored",true,false,60);
			System.out.println("DISPLAY_FOCUS_PASS");
		} finally {
			glfwTerminate();
		}
	}

	private static void measure(long window, DisplayPacer pacer, DisplaySettings prefs, String name,
			boolean focused, boolean minimized, int target) {
		long now = System.nanoTime();
		while (System.nanoTime()-now < 2_350_000_000L) {
			glfwPollEvents();
			pacer.begin(prefs);
			if (!pacer.minimized()) {
				glClearColor(.11f,.09f,.15f,1);
				glClear(GL_COLOR_BUFFER_BIT);
				glfwSwapBuffers(window);
			}
			pacer.finish();
		}
		var status = pacer.status();
		System.out.println(name + " " + status);
		if (pacer.minimized()!=minimized || status.get("focused").getAsBoolean()!=focused
				|| status.get("softwareLimit").getAsInt()!=(focused?60:15)
				|| Math.abs(status.get("measuredFps").getAsDouble()-target)>2)
			throw new AssertionError("Check focus and the desktop refresh rate for " + name);
	}
}
