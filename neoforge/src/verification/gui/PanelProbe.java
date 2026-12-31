import dev.engine_room.flywheel.api.gui.BundledPage;

import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import javax.imageio.ImageIO;

import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL33C;

/** Renders a real, private mod page through the packaged mod API on a hidden GLFW context. */
public final class PanelProbe implements AutoCloseable {
    private final BundledPage page;
    private final int w = 960, h = 540;
    private final long window;
    private final long end = System.nanoTime() + 75_000_000_000L;

    public PanelProbe(String path) throws Exception {
        if (!GLFW.glfwInit()) throw new AssertionError("No GLFW");
        GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
        window = GLFW.glfwCreateWindow(w,h,"Panel verification",0,0);
        if (window == 0) throw new AssertionError("No window");
        GLFW.glfwMakeContextCurrent(window);
        GL.createCapabilities();
        GL33C.glViewport(0,0,w,h);
        var load = BundledPage.runtime().loadHtml(Files.readString(Path.of(path)), w,h,1);
        BundledPage result;
        while ((result=load.poll())==null) waitForWorker();
        page = result;
        settle();
    }

    private void waitForWorker() throws Exception {
        if (System.nanoTime() > end) throw new AssertionError("Timeout");
        Thread.sleep(3);
    }

    private void settle() throws Exception {
        do {
            if (page.dirty()) {
                GL33C.glClear(GL33C.GL_COLOR_BUFFER_BIT);
                page.draw(w,h,1);
            }
            waitForWorker();
        } while(!page.settled());
        if (GL33C.glGetError()!=0) throw new AssertionError("OpenGL error");
    }

    public void present(String json) throws Exception {
        page.present(json);
        settle();
        expect(null);
    }

    public void click(int x,int y,String action) throws Exception {
        page.move(x,y);
        page.mouse(x,y,true);
        page.mouse(x,y,false);
        settle();
        expect(action);
    }

    public void input(String input,String action) throws Exception {
        page.input(input);
        settle();
        expect(action);
    }

    public void key(String key,String action) throws Exception {
        page.key(key,false,false);
        settle();
        expect(action);
    }

    public void wheel(int x,int y,int dy,String action) throws Exception {
        page.wheel(x,y,0,dy);
        settle();
        expect(action);
    }

    private void expect(String action) {
        String actual=page.pollAction();
        if (!Objects.equals(actual,action)) throw new AssertionError("Expected " + action + " received " + actual);
        if (page.pollAction()!=null) throw new AssertionError("Extra request");
    }

    public void capture(String file) throws Exception {
        var out=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
        var buffer=ByteBuffer.allocateDirect(w*h*4);
        GL33C.glReadPixels(0,0,w,h,GL33C.GL_RGBA,GL33C.GL_UNSIGNED_BYTE,buffer);
        for(int y=0;y<h;++y) for(int x=0;x<w;++x) {
            int p=((h-1-y)*w+x)*4;
            out.setRGB(x,y,((buffer.get(p)&255)<<16)|((buffer.get(p+1)&255)<<8)|(buffer.get(p+2)&255));
        }
        ImageIO.write(out,"PNG",Path.of(file).toFile());
    }

    @Override public void close() {
        try { page.close(); }
        finally {
            BundledPage.shutdown();
            GL.setCapabilities(null);
            GLFW.glfwDestroyWindow(window);
            GLFW.glfwTerminate();
        }
    }
}
