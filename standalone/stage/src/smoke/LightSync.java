package dev.engine_room.flywheel.stage;

import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL43C;

/** Check the bundled Vue medal on a real story, including the GPU texture and idle cache. */
public final class LightSync {
	private static final int W = Stage.W, H = Stage.H;

	public static void main(String[] args) throws Exception {
		Path input = Path.of(args[0]).toRealPath().resolve("game.json");
		if (System.getProperty("aic.saves") == null)
			System.setProperty("aic.saves", Files.createTempDirectory("stage-light-").toString());
		if (!GLFW.glfwInit()) throw new AssertionError("GLFW");
		long window = 0;
		try {
			GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
			GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR, 4);
			GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR, 3);
			GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_PROFILE, GLFW.GLFW_OPENGL_CORE_PROFILE);
			window = GLFW.glfwCreateWindow(W, H, "LightSync", 0, 0);
			if (window == 0) throw new AssertionError("OpenGL 4.3");
			GLFW.glfwMakeContextCurrent(window);
			GL.createCapabilities();
			GL43C.glViewport(0, 0, W, H);
			GL43C.glDisable(GL43C.GL_DITHER);
			try (var project = new StageProject(input, data -> new Stage.VirtualModel());
				 var screen = new Screen();
				 var web = new StageUi(project.page())) {
				if (project.page() != null) throw new AssertionError("Use the bundled page for this test");
				project.button("start");
				web.present(StageProject.JSON.toJson(project.presentation()));
				var sun = StageLight.SUN;
				var mirror = new StageLight(List.of(-.64f, .52f, .74f), sun.radiance(), sun.ambient(), true);
				var baseline = draw(web, screen, sun);
				var reflected = draw(web, screen, mirror);
				compare(baseline, reflected, "mirror");
				var dusk = draw(web, screen, StageLight.DUSK);
				compare(baseline, dusk, "dusk");
				compare(dusk, draw(web, screen, StageLight.DUSK.enabled(false)), "disabled");
				if (baseline.mismatch(draw(web, screen, sun)) != -1) throw new AssertionError("Sun not restored");
				System.out.println("LIGHT_SYNC_PASS");
			}
		} finally {
			StageUi.shutdown();
			GL.setCapabilities(null);
			if (window != 0) GLFW.glfwDestroyWindow(window);
			GLFW.glfwTerminate();
		}
	}

	private static ByteBuffer draw(StageUi ui, Screen screen, StageLight light) throws InterruptedException {
		String json = StageProject.JSON.toJson(light);
		ui.lighting(json);
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(45);
		while (true) {
			GLFW.glfwPollEvents();
			ui.tick();
			var paint = ui.paint(screen);
			if (ui.fallback() || System.nanoTime() > deadline) throw new AssertionError("Missing paint " + ui.diagnostic());
			if (paint != null) {
				if (paint.drawCalls() == 0 || paint.uploadBytes() == 0) throw new AssertionError("No GPU update");
				break;
			}
			Thread.sleep(5);
		}
		GL43C.glClear(GL43C.GL_COLOR_BUFFER_BIT);
		screen.draw(true);
		var pixels = ByteBuffer.allocateDirect(W * H * 4);
		GL43C.glReadPixels(0, 0, W, H, GL43C.GL_RGBA, GL43C.GL_UNSIGNED_BYTE, pixels);
		if (GL43C.glGetError() != GL43C.GL_NO_ERROR) throw new AssertionError("GL error");
		ui.lighting(json);
		ui.tick();
		if (ui.paint(screen) != null || ui.fallback()) throw new AssertionError("Repeated light invalidated the page");
		return pixels;
	}

	private static void compare(ByteBuffer old, ByteBuffer current, String label) {
		int changed = 0;
		for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
			int index = ((H - 1 - y) * W + x) * 4;
			if (old.getInt(index) == current.getInt(index)) continue;
			if (x < 830 || x >= 902 || y < 390 || y >= 462)
				throw new AssertionError("Unexpected " + label + " change at " + x + "," + y);
			changed++;
		}
		if (changed < 300) throw new AssertionError("Too few medal pixels changed for " + label + ": " + changed);
		System.out.println("Light " + label + " changed " + changed + " medal pixels");
	}
}
