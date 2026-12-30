import dev.flywheelui.api.UiFrame;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.MemoryStack;
import java.util.List;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL43C.*;

/** Standalone hardware sanity check only. Does not invoke Stage or a UI renderer. */
public final class GlProbe {
    public static void main(String[] args) {
        var box = new UiFrame.Box(0,0,64,32,24,4,0xff4080ff);
        var frame = new UiFrame(64,64,1,List.of(box));
        if (box.radius() != 16) throw new AssertionError("radius clamp");
        if (!glfwInit()) throw new IllegalStateException("GLFW unavailable");
        long window = 0;
        try {
            glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 4);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3);
            glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
            window = glfwCreateWindow(frame.width(), frame.height(), "GL probe", 0, 0);
            if (window == 0) throw new IllegalStateException("OpenGL 4.3 core unavailable");
            glfwMakeContextCurrent(window);
            GL.createCapabilities();
            System.out.println(glGetString(GL_RENDERER) + " / " + glGetString(GL_VERSION));
            int c = box.argb();
            glClearColor(((c >>> 16) & 255)/255f, ((c >>> 8) & 255)/255f, (c & 255)/255f, 1f);
            glClear(GL_COLOR_BUFFER_BIT);
            try (var stack = MemoryStack.stackPush()) {
                var pixel = stack.malloc(4);
                glReadPixels(1,1,1,1,GL_RGBA,GL_UNSIGNED_BYTE,pixel);
                if (glGetError()!=GL_NO_ERROR || (pixel.get(0)&255)!=64 ||
                        (pixel.get(1)&255)!=128 || (pixel.get(2)&255)!=255)
                    throw new AssertionError("Unexpected GL readback");
            }
            System.out.println("PASS hidden OpenGL framebuffer RGB 64 128 255");
        } finally {
            if (window != 0) glfwDestroyWindow(window);
            glfwTerminate();
        }
    }
}
