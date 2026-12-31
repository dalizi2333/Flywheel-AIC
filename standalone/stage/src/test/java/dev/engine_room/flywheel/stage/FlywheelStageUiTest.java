package dev.engine_room.flywheel.stage;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL43C;

@EnabledIfEnvironmentVariable(named = "AIC_STAGE_GL_TEST", matches = "1")
final class FlywheelStageUiTest {
	private static final int W = Stage.W, H = Stage.H;
	private static final String DOC = """
			<!doctype html><html><head><style>
			body { width:960px; height:540px; margin:0; }
			div { position:absolute; left:40px; width:160px; height:40px; }
			#top { top:20px; }
			#bottom { top:60px; }
			</style></head><body><div id="top"></div><div id="bottom"></div>
			<script>
			const panel = document.querySelector('#top');
			window.aicRender = state => {
				panel.style.backgroundColor = state.color;
				if (state.event) window.aicSend(state.event);
			};
			window.aicLight = light => { document.querySelector('#bottom').style.backgroundColor = light.color; };
			panel.addEventListener('click', () => { window.aicSend('invalid'); window.aicSend('next'); });
			</script></body></html>
			""";
	private static final String FILTER = """
			vec3 filterUi(vec3 rgb, vec2 uv) {
			    if (mode == 1) return sampleUi(uv - vec2(0, 25.0/540.0)).rgb;
			    if (mode == 3) return vec3(resolution / 2048.0, 0.0);
			    return 1.0 - rgb;
			}
			""";

	@Test void gpuOverlayPreservesInputFiltersAndNativeRecovery(@TempDir Path root) throws Exception {
		assertTrue(GLFW.glfwInit());
		long window = 0;
		try {
			GLFW.glfwDefaultWindowHints();
			GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
			GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR, 4);
			GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR, 3);
			GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_PROFILE, GLFW.GLFW_OPENGL_CORE_PROFILE);
			window = GLFW.glfwCreateWindow(W, H, "FlywheelStageUiTest", 0, 0);
			assertNotEquals(0L, window);
			GLFW.glfwMakeContextCurrent(window);
			GL.createCapabilities();
			int fbo = GL43C.glGenFramebuffers();
			int color = GL43C.glGenRenderbuffers();
			try (var screen = new Screen(); var ui = new StageUi(DOC); var shader = new UiShader(root)) {
				GL43C.glBindFramebuffer(GL43C.GL_FRAMEBUFFER, fbo);
				GL43C.glBindRenderbuffer(GL43C.GL_RENDERBUFFER, color);
				GL43C.glRenderbufferStorage(GL43C.GL_RENDERBUFFER, GL43C.GL_RGBA8, W, H);
				GL43C.glFramebufferRenderbuffer(GL43C.GL_FRAMEBUFFER, GL43C.GL_COLOR_ATTACHMENT0, GL43C.GL_RENDERBUFFER, color);
				assertEquals(GL43C.GL_FRAMEBUFFER_COMPLETE, GL43C.glCheckFramebufferStatus(GL43C.GL_FRAMEBUFFER));
				GL43C.glViewport(5, 7, 432, 321);
				Files.writeString(Files.createDirectories(root.resolve("shaders")).resolve("ui.glsl"), FILTER);
				assertNull(shader.reload());
				ui.present("{\"color\":\"green\",\"event\":\"action:stale\"}");
				ui.lighting("{\"color\":\"yellow\"}");
				long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(45);
				while (!ui.phase().equals("LAYOUT")) {
					ui.tick();
					if (ui.fallback() || System.nanoTime() >= deadline)
						throw new AssertionError("First layout unavailable " + ui.diagnostic());
					Thread.sleep(5);
				}
				// The immutable layout snapshot must be superseded before the first screen publication.
				ui.present("{\"color\":\"rgba(255,0,0,0.5)\",\"event\":\"action:fresh\"}");
				ui.lighting("{\"color\":\"blue\"}");
				paint(ui, screen);
				assertEquals("action:fresh", ui.pollAction());
				assertNull(ui.pollAction());
				assertEquals(fbo, GL43C.glGetInteger(GL43C.GL_DRAW_FRAMEBUFFER_BINDING));
				assertEquals(fbo, GL43C.glGetInteger(GL43C.GL_READ_FRAMEBUFFER_BINDING));
				int[] viewport = new int[4];
				GL43C.glGetIntegerv(GL43C.GL_VIEWPORT, viewport);
				assertArrayEquals(new int[]{5, 7, 432, 321}, viewport);
				GL43C.glViewport(0, 0, W, H);
				checkOverlay(screen, shader);
				assertNull(ui.paint(screen), "unchanged frames reuse the existing GPU texture");
				// No intervening hover or click may invalidate this style-only lighting update.
				ui.lighting("{\"color\":\"lime\"}");
				var update = ui.paint(screen);
				assertNotNull(update, "aicLight must invalidate an otherwise clean page");
				GL43C.glClear(GL43C.GL_COLOR_BUFFER_BIT);
				screen.draw(true);
				pixel(80, 75, 0, 255, 0, 255);
				ui.lighting("{\"color\":\"blue\"}");
				paint(ui, screen);
				checkClearWithHostMasks(ui, screen);
				ui.mouse(80, 30, true);
				ui.resize(1440, 810);
				paint(ui, screen);
				ui.mouse(120, 45, false);
				assertNull(ui.pollAction(), "resize must cancel the old press");
				click(ui, 120, 45, "next");
				checkOverlay(screen, shader);
				GL43C.glClear(GL43C.GL_COLOR_BUFFER_BIT);
				screen.drawUi(shader, 3, 1, 0);
				pixel(80, 75, 179, 101, 0, 255); // Shader resolution is the new 1440 × 810 UI surface.
				ui.lighting("{\"color\":\"lime\"}");
				paint(ui, screen);
				GL43C.glClear(GL43C.GL_COLOR_BUFFER_BIT);
				screen.draw(true);
				pixel(80, 75, 0, 255, 0, 255);
				checkRecovery(ui, screen);
				checkHandlerFailure(ui, screen);
				checkBundledPage(ui, screen);
			} finally {
				GL43C.glDeleteFramebuffers(fbo);
				GL43C.glDeleteRenderbuffers(color);
			}
			assertEquals(GL43C.GL_NO_ERROR, GL43C.glGetError());
		} finally {
			StageUi.shutdown();
			GL.setCapabilities(null);
			if (window != 0) GLFW.glfwDestroyWindow(window);
			GLFW.glfwTerminate();
		}
	}

	private static void checkClearWithHostMasks(StageUi ui, Screen screen) throws InterruptedException {
		ui.present("{\"color\":\"transparent\"}");
		GL43C.glEnablei(GL43C.GL_SCISSOR_TEST, 0);
		GL43C.glScissor(0, 0, 0, 0);
		GL43C.glEnable(GL43C.GL_RASTERIZER_DISCARD);
		GL43C.glColorMaski(0, false, true, false, true);
		try {
			paint(ui, screen);
			assertTrue(GL43C.glIsEnabledi(GL43C.GL_SCISSOR_TEST, 0));
			assertTrue(GL43C.glIsEnabled(GL43C.GL_RASTERIZER_DISCARD));
			var mask = ByteBuffer.allocateDirect(4);
			GL43C.glGetBooleani_v(GL43C.GL_COLOR_WRITEMASK, 0, mask);
			var actual = new byte[4];
			mask.get(actual);
			assertArrayEquals(new byte[]{0, 1, 0, 1}, actual);
		} finally {
			GL43C.glDisablei(GL43C.GL_SCISSOR_TEST, 0);
			GL43C.glDisable(GL43C.GL_RASTERIZER_DISCARD);
			GL43C.glColorMaski(0, true, true, true, true);
		}
		GL43C.glClear(GL43C.GL_COLOR_BUFFER_BIT);
		screen.draw(true);
		pixel(80, 30, 0, 0, 0, 0);
		pixel(80, 75, 0, 0, 255, 255);
		ui.present("{\"color\":\"rgba(255,0,0,0.5)\"}");
		paint(ui, screen);
	}

	private static void checkOverlay(Screen screen, UiShader shader) {
		GL43C.glClear(GL43C.GL_COLOR_BUFFER_BIT);
		screen.draw(true);
		pixel(80, 30, 128, 0, 0, 128);
		pixel(80, 75, 0, 0, 255, 255);
		pixel(80, H - 31, 0, 0, 0, 0);
		GL43C.glClear(GL43C.GL_COLOR_BUFFER_BIT);
		screen.drawUi(shader, 1, 1, 0);
		pixel(80, 75, 255, 0, 0, 255);
		GL43C.glClear(GL43C.GL_COLOR_BUFFER_BIT);
		screen.drawUi(shader, 2, 1, 0);
		pixel(80, 30, 0, 128, 128, 128);
		pixel(80, 110, 0, 0, 0, 0);
		GL43C.glClearColor(0, 1, 0, 1);
		GL43C.glClear(GL43C.GL_COLOR_BUFFER_BIT);
		screen.draw(true);
		pixel(80, 30, 128, 127, 0, 255);
		GL43C.glClearColor(0, 0, 0, 0);
	}

	private static void checkRecovery(StageUi ui, Screen screen) throws InterruptedException {
		ui.replacePage("<html><body><script>throw Error('bad page')</script></body></html>");
		assertNull(awaitPaint(ui, screen));
		assertTrue(ui.fallback());
		assertTrue(ui.diagnostic().contains("bad page"), ui.diagnostic());
		// A native BGRA upload must restore top-down sampling, even after a scaled GPU page.
		screen.upload(ByteBuffer.allocateDirect(W * H * 4).putInt(0, 0x0000ffff));
		GL43C.glClear(GL43C.GL_COLOR_BUFFER_BIT);
		screen.draw(true);
		pixel(0, 0, 255, 0, 0, 255);
		pixel(0, H - 1, 0, 0, 0, 0);
		ui.retry();
		ui.replacePage(DOC);
		ui.present("{\"color\":\"red\",\"event\":\"action:once\"}");
		paint(ui, screen);
		assertFalse(ui.fallback());
		assertEquals("action:once", ui.pollAction());
		assertNull(ui.pollAction(), "first layout must not invoke aicRender twice");
		GL43C.glClear(GL43C.GL_COLOR_BUFFER_BIT);
		screen.draw(true);
		pixel(80, 75, 0, 255, 0, 255);
	}

	private static void checkHandlerFailure(StageUi ui, Screen screen) throws InterruptedException {
		ui.replacePage("<html><body><script>window.aicRender = () => {}; "
				+ "window.aicLight = () => { throw Error('bad light handler'); };</script></body></html>");
		assertNull(awaitPaint(ui, screen));
		assertTrue(ui.fallback());
		assertTrue(ui.diagnostic().contains("bad light handler"), ui.diagnostic());
		assertNull(ui.pollAction());
		ui.replacePage("<html><body>missing render function</body></html>");
		assertNull(awaitPaint(ui, screen));
		assertTrue(ui.fallback());
		assertTrue(ui.diagnostic().contains("aicRender"), ui.diagnostic());
	}

	private static void checkBundledPage(StageUi ui, Screen screen) throws InterruptedException {
		ui.replacePage(null);
		ui.resize(W, H);
		ui.lighting(StageProject.JSON.toJson(StageLight.SUN));
		ui.present("""
				{"page":"title","title":"Stage","subtitle":"Test","actions":[{"name":"start","label":"Start","detail":""}],
				"speaker":"","text":"","step":0,"choices":[],"ended":false,"scale":1,"strings":{}}
				""");
		paint(ui, screen);
		ui.mouse(180, 194, true);
		ui.mouse(-1, -1, false);
		assertNull(ui.pollAction(), "releasing outside must cancel a click");
		click(ui, 180, 194, "action:start");
		ui.present("""
				{"page":"story","speaker":"A","text":"Hello","step":1,"choices":[],"ended":false,"actions":[],"scale":1,"strings":{}}
				""");
		paint(ui, screen);
		click(ui, 480, 445, "next");
		ui.present("""
				{"page":"story","speaker":"A","text":"Pick","step":2,"choices":["Left","Right"],"ended":false,"actions":[],"scale":1,"strings":{}}
				""");
		paint(ui, screen);
		click(ui, 650, 332, "choice:1");
	}

	private static void click(StageUi ui, int x, int y, String expected) {
		ui.move(x, y);
		ui.mouse(x, y, true);
		ui.mouse(x, y, false);
		assertEquals(expected, ui.pollAction(), ui.diagnostic());
		assertNull(ui.pollAction());
	}

	private static StageUi.Paint awaitPaint(StageUi ui, Screen screen) throws InterruptedException {
		long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(45);
		do {
			ui.tick();
			var result = ui.paint(screen);
			if (result != null || ui.fallback()) return result;
			Thread.sleep(5);
		} while (System.nanoTime() < until);
		throw new AssertionError("Page update timed out");
	}

	private static void paint(StageUi ui, Screen screen) throws InterruptedException {
		var paint = awaitPaint(ui, screen);
		assertNotNull(paint, ui.diagnostic());
		assertTrue(paint.drawCalls() > 0);
		assertTrue(paint.uploadBytes() > 0);
	}

	private static void pixel(int x, int y, int... expected) {
		var rgba = ByteBuffer.allocateDirect(4);
		GL43C.glReadPixels(x, H - 1 - y, 1, 1, GL43C.GL_RGBA, GL43C.GL_UNSIGNED_BYTE, rgba);
		for (int i = 0; i < 4; i++) {
			assertEquals(expected[i], rgba.get(i) & 255, 1, "pixel (" + x + ", " + y + "), channel " + i);
		}
	}
}
