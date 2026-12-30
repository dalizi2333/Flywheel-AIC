import static org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MAJOR;
import static org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MINOR;
import static org.lwjgl.glfw.GLFW.GLFW_FALSE;
import static org.lwjgl.glfw.GLFW.GLFW_OPENGL_CORE_PROFILE;
import static org.lwjgl.glfw.GLFW.GLFW_OPENGL_PROFILE;
import static org.lwjgl.glfw.GLFW.GLFW_VISIBLE;
import static org.lwjgl.glfw.GLFW.glfwCreateWindow;
import static org.lwjgl.glfw.GLFW.glfwDestroyWindow;
import static org.lwjgl.glfw.GLFW.glfwInit;
import static org.lwjgl.glfw.GLFW.glfwMakeContextCurrent;
import static org.lwjgl.glfw.GLFW.glfwTerminate;
import static org.lwjgl.glfw.GLFW.glfwWindowHint;
import static org.lwjgl.opengl.GL43C.GL_RENDERER;
import static org.lwjgl.opengl.GL43C.GL_VERSION;
import static org.lwjgl.opengl.GL43C.glGetString;

import org.lwjgl.glfw.Callbacks;
import org.lwjgl.opengl.GL;

final class ProbeWindow implements AutoCloseable {
	static final boolean GL33 = Boolean.getBoolean("flywheelui.gl33");
	final long handle;

	ProbeWindow(boolean visible) {
		if (!glfwInit()) throw new IllegalStateException("GLFW unavailable");
		glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, GL33 ? 3 : 4);
		glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3);
		glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
		if (!visible) glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
		handle = glfwCreateWindow(960, 540, "Flywheel UI   /   Shape Studio", 0, 0);
		if (handle == 0) {
			glfwTerminate();
			throw new IllegalStateException("OpenGL " + (GL33 ? "3.3" : "4.3") + " core unavailable");
		}
		try {
			glfwMakeContextCurrent(handle);
			GL.createCapabilities();
			System.out.println(glGetString(GL_RENDERER) + " / " + glGetString(GL_VERSION));
		} catch (RuntimeException | Error e) {
			close();
			throw e;
		}
	}

	@Override
	public void close() {
		Callbacks.glfwFreeCallbacks(handle);
		GL.setCapabilities(null);
		glfwDestroyWindow(handle);
		glfwTerminate();
	}
}
