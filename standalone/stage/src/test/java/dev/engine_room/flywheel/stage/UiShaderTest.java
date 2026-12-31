package dev.engine_room.flywheel.stage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MAJOR;
import static org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MINOR;
import static org.lwjgl.glfw.GLFW.GLFW_FALSE;
import static org.lwjgl.glfw.GLFW.GLFW_OPENGL_CORE_PROFILE;
import static org.lwjgl.glfw.GLFW.GLFW_OPENGL_PROFILE;
import static org.lwjgl.glfw.GLFW.GLFW_VISIBLE;
import static org.lwjgl.glfw.GLFW.glfwCreateWindow;
import static org.lwjgl.glfw.GLFW.glfwDefaultWindowHints;
import static org.lwjgl.glfw.GLFW.glfwDestroyWindow;
import static org.lwjgl.glfw.GLFW.glfwInit;
import static org.lwjgl.glfw.GLFW.glfwMakeContextCurrent;
import static org.lwjgl.glfw.GLFW.glfwTerminate;
import static org.lwjgl.glfw.GLFW.glfwWindowHint;
import static org.lwjgl.opengl.GL43C.GL_COLOR_ATTACHMENT0;
import static org.lwjgl.opengl.GL43C.GL_COLOR_BUFFER_BIT;
import static org.lwjgl.opengl.GL43C.GL_DITHER;
import static org.lwjgl.opengl.GL43C.GL_FRAMEBUFFER;
import static org.lwjgl.opengl.GL43C.GL_FRAMEBUFFER_COMPLETE;
import static org.lwjgl.opengl.GL43C.GL_NO_ERROR;
import static org.lwjgl.opengl.GL43C.GL_RENDERBUFFER;
import static org.lwjgl.opengl.GL43C.GL_RGBA8;
import static org.lwjgl.opengl.GL43C.GL_RGBA;
import static org.lwjgl.opengl.GL43C.GL_UNSIGNED_BYTE;
import static org.lwjgl.opengl.GL43C.glBindFramebuffer;
import static org.lwjgl.opengl.GL43C.glBindRenderbuffer;
import static org.lwjgl.opengl.GL43C.glCheckFramebufferStatus;
import static org.lwjgl.opengl.GL43C.glClear;
import static org.lwjgl.opengl.GL43C.glClearColor;
import static org.lwjgl.opengl.GL43C.glDeleteFramebuffers;
import static org.lwjgl.opengl.GL43C.glDeleteRenderbuffers;
import static org.lwjgl.opengl.GL43C.glDisable;
import static org.lwjgl.opengl.GL43C.glFramebufferRenderbuffer;
import static org.lwjgl.opengl.GL43C.glGenFramebuffers;
import static org.lwjgl.opengl.GL43C.glGenRenderbuffers;
import static org.lwjgl.opengl.GL43C.glGetError;
import static org.lwjgl.opengl.GL43C.glReadPixels;
import static org.lwjgl.opengl.GL43C.glRenderbufferStorage;
import static org.lwjgl.opengl.GL43C.glViewport;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.lwjgl.opengl.GL;

class UiShaderTest {
	private static final int W = Stage.W, H = Stage.H;
	private static final String FILTER = """
			vec3 filterUi(vec3 rgb, vec2 uv) {
			    if (mode == 2) return vec3(uv, seconds);
			    if (mode == 3) return sampleUi(uv - vec2(1, 0) / resolution).rgb;
			    if (mode == 4) return sampleUi(uv - vec2(0, 1) / resolution).rgb;
			    return 1.0 - rgb;
			}
			""";

	@Test
	void missingAndInvalidPathsNeedNoGlContext(@TempDir Path temp) throws IOException {
		Path root = Files.createDirectory(temp.resolve("project"));
		try (var shader = new UiShader(root)) {
			assertNull(shader.reload());
			assertFalse(shader.active());
			Path file = Files.createDirectory(root.resolve("shaders")).resolve("ui.glsl");
			Files.createDirectory(file);
			assertNotNull(shader.reload(), "A directory cannot be compiled as a UI filter");
			assertFalse(shader.active());
			Files.delete(file);
			Files.writeString(file, "invalid\0source");
			assertTrue(shader.reload().contains("NUL"));
			Files.delete(file);
			Path outside = Files.writeString(temp.resolve("outside.glsl"), FILTER);
			assertThrows(IOException.class, () -> StageProgram.source(root, "../outside.glsl"));
			try {
				Files.createSymbolicLink(file, outside);
			} catch (UnsupportedOperationException | FileSystemException unavailable) {
				// Creating a symlink can require Developer Mode or privileges on Windows.
				return;
			}
			assertNotNull(shader.reload(), "An external target must be rejected before GL compilation");
			assertFalse(shader.active());
		}
	}

	@Test
	@EnabledIfEnvironmentVariable(named = "AIC_STAGE_GL_TEST", matches = "1")
	void premultipliedOverlayAndLiveEdits(@TempDir Path root) throws IOException {
		assertTrue(glfwInit());
		glfwDefaultWindowHints();
		glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
		glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 4);
		glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3);
		glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
		long window = glfwCreateWindow(64, 64, "UiShaderTest", 0, 0);
		try {
			assertNotEquals(0L, window);
			glfwMakeContextCurrent(window);
			GL.createCapabilities();
			// A dedicated RGBA8 attachment avoids window alpha format and desktop scaling differences.
			int fbo = glGenFramebuffers();
			int color = glGenRenderbuffers();
			try (var screen = new Screen(); var shader = new UiShader(root)) {
				glBindFramebuffer(GL_FRAMEBUFFER, fbo);
				glBindRenderbuffer(GL_RENDERBUFFER, color);
				glRenderbufferStorage(GL_RENDERBUFFER, GL_RGBA8, W, H);
				glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_RENDERBUFFER, color);
				assertEquals(GL_FRAMEBUFFER_COMPLETE, glCheckFramebufferStatus(GL_FRAMEBUFFER));
				glViewport(0, 0, W, H);
				glDisable(GL_DITHER);
				screen.upload(overlay());
				Path file = Files.createDirectory(root.resolve("shaders")).resolve("ui.glsl");
				Files.writeString(file, "invalid GLSL");
				assertNotNull(shader.reload());
				assertFalse(shader.active());
				original(screen, shader, 1, 1);
				Files.writeString(file, FILTER);
				assertNull(shader.reload());
				assertTrue(shader.active());

				checkFilter(screen, shader);
				original(screen, null, 1, 1);
				original(screen, shader, 0, 1);
				original(screen, shader, 1, 0);

				Files.writeString(file, "vec3 filterUi(vec3 rgb, vec2 uv) { return ; }");
				assertNotNull(shader.reload());
				assertTrue(shader.active());
				draw(screen, shader, 1, 1);
				pixel(0, 0, 32, 96, 128, 128);
				Files.writeString(file, "vec3 filterUi(vec3 rgb, vec2 uv) { return rgb.bgr; }");
				assertNull(shader.reload());
				draw(screen, shader, 1, 1);
				pixel(0, 0, 0, 32, 96, 128);
				Files.delete(file);
				assertNull(shader.reload());
				assertFalse(shader.active());
				original(screen, shader, 1, 1);

				assertThrows(IllegalArgumentException.class, () -> screen.upload(ByteBuffer.allocateDirect(4)));
				assertThrows(IllegalArgumentException.class, () -> screen.upload(ByteBuffer.allocateDirect(W * H * 4 + 4)));
				original(screen, null, 0, 1);
			} finally {
				glDeleteRenderbuffers(color);
				glDeleteFramebuffers(fbo);
			}
			assertEquals(GL_NO_ERROR, glGetError());
		} finally {
			GL.setCapabilities(null);
			if (window != 0) glfwDestroyWindow(window);
			glfwTerminate();
		}
	}

	private static void checkFilter(Screen screen, UiShader shader) {
		// Invert straight RGB and premultiply exactly once. An empty neighbor must stay empty.
		draw(screen, shader, 1, 1);
		pixel(0, 0, 32, 96, 128, 128);
		pixel(1, 0, 0, 0, 0, 0);
		pixel(W - 1, 0, 255, 255, 0, 255);
		draw(screen, shader, 1, 0.25f);
		pixel(0, 0, 80, 48, 32, 128);

		// Verify source-over against a non-black scene, not just writes to an empty buffer.
		glClearColor(128 / 255f, 64 / 255f, 32 / 255f, 1);
		glClear(GL_COLOR_BUFFER_BIT);
		screen.drawUi(shader, 1, 1, 0.25f);
		pixel(0, 0, 96, 128, 144, 255);
		pixel(1, 0, 128, 64, 32, 255);
		glClearColor(0, 0, 0, 0);

		draw(screen, shader, 2, 1);
		pixel(0, 0, 0, 0, 32, 128);
		pixel(W - 1, 0, 255, 0, 64, 255);
		pixel(0, H - 1, 0, 255, 64, 255);
		pixel(W - 1, H - 1, 255, 255, 64, 255);

		// A one-texel offset must not wrap to the opposite edge or borrow a neighbor's alpha.
		draw(screen, shader, 3, 1);
		pixel(0, 0, 96, 32, 0, 128);
		pixel(1, 0, 0, 0, 0, 0);
		pixel(3, 0, 64, 128, 191, 255);
		draw(screen, shader, 4, 1);
		pixel(0, 0, 96, 32, 0, 128);
	}

	private static ByteBuffer overlay() {
		ByteBuffer bgra = ByteBuffer.allocateDirect(W * H * 4);
		// Premultiplied BGRA with the first row on top, matching the native recovery screen.
		bgra.put(0, new byte[]{0, 32, 96, (byte)128});
		bgra.put(2 * 4, new byte[]{96, 64, 32, (byte)128});
		bgra.put(3 * 4, new byte[]{0, 0, 0, (byte)255});
		bgra.put((W - 1) * 4, new byte[]{(byte)255, 0, 0, (byte)255});
		bgra.put((H - 1) * W * 4, new byte[]{0, (byte)255, 0, (byte)255});
		bgra.put((W * H - 1) * 4, new byte[]{0, 0, (byte)255, (byte)255});
		return bgra;
	}

	private static void original(Screen screen, UiShader shader, int mode, float strength) {
		draw(screen, shader, mode, strength);
		pixel(0, 0, 96, 32, 0, 128);
		pixel(1, 0, 0, 0, 0, 0);
		pixel(0, H - 1, 0, 255, 0, 255);
	}

	private static void draw(Screen screen, UiShader shader, int mode, float strength) {
		glClear(GL_COLOR_BUFFER_BIT);
		screen.drawUi(shader, mode, strength, 0.25f);
		assertEquals(GL_NO_ERROR, glGetError());
	}

	private static void pixel(int x, int y, int... rgba) {
		var value = ByteBuffer.allocateDirect(4);
		glReadPixels(x, H - 1 - y, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, value);
		for (int c = 0; c < 4; c++) {
			assertEquals(rgba[c], Byte.toUnsignedInt(value.get(c)), 1,
					"pixel (" + x + ", " + y + "), channel " + "RGBA".charAt(c));
		}
	}
}
