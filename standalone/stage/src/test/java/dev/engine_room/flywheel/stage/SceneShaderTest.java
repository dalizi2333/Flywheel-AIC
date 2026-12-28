package dev.engine_room.flywheel.stage;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL43C.*;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.lwjgl.opengl.GL;

class SceneShaderTest {
	@Test
	void noShaderNeedsNoGlContext(@TempDir Path root) throws IOException {
		try (var shader = new SceneShader(root)) {
			assertNull(shader.reload());
			assertFalse(shader.active());
			shader.begin(16, 16);
			shader.end(0);
			Path file = Files.createDirectory(root.resolve("shaders")).resolve("scene.frag");
			Files.writeString(file, "a".repeat(1_048_577));
			assertTrue(shader.reload().contains("1 MiB"));
			Files.writeString(file, "a\0b");
			assertTrue(shader.reload().contains("NUL"));
			assertFalse(shader.active());
		}
	}

	@Test
	@EnabledIfEnvironmentVariable(named = "AIC_STAGE_GL_TEST", matches = "1")
	void captureReloadResizeAndDisable(@TempDir Path root) throws IOException {
		assertTrue(glfwInit());
		glfwDefaultWindowHints();
		glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
		glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 4);
		glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3);
		glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
		long window = glfwCreateWindow(64, 64, "SceneShaderTest", 0, 0);
		try {
			assertNotEquals(0L, window);
			glfwMakeContextCurrent(window);
			GL.createCapabilities();
			Path file = Files.createDirectory(root.resolve("shaders")).resolve("scene.frag");
			try (var shader = new SceneShader(root)) {
				Files.writeString(file, "#version 430 core\nwrong");
				assertTrue(shader.reload().contains("Compile failed"));
				assertFalse(shader.active());
				String fragment = """
						#version 430 core
						in vec2 uv;
						uniform sampler2D sceneColor, sceneDepth;
						uniform vec2 resolution;
						uniform float seconds;
						out vec4 color;
						void main() {
						    color = vec4(texture(sceneColor,uv).g, texture(sceneDepth,uv).r,
						                 seconds * resolution.x / resolution.y, 1.0);
						}
						""";
				Files.writeString(file, fragment);
				assertNull(shader.reload());
				assertTrue(shader.active());
				int first = checkFrame(shader, 32, 16, 0.25f, 128);
				Files.writeString(file, fragment.replace("in vec2 uv", "in vec3 uv").replace(",uv)", ",uv.xy)"));
				assertTrue(shader.reload().contains("Link failed"));
				Files.writeString(file, fragment.replace("float seconds", "int seconds"));
				assertTrue(shader.reload().contains("seconds"));
				assertTrue(shader.active());
				assertEquals(first, checkFrame(shader, 32, 16, 0.125f, 64));
				Files.writeString(file, fragment.replace("seconds *", "0.25 * seconds *"));
				assertNull(shader.reload());
				int second = checkFrame(shader, 48, 48, 1.0f, 64);
				assertFalse(glIsFramebuffer(first));
				shader.begin(0, 0);
				shader.end(0);
				Files.delete(file);
				assertNull(shader.reload());
				assertFalse(shader.active());
				assertFalse(glIsFramebuffer(second));
				Files.writeString(file, fragment);
				assertNull(shader.reload());
				shader.begin(32, 32); // Interrupted before end().
			}
			assertEquals(0, glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING));
			assertEquals(GL_NO_ERROR, glGetError());
		} finally {
			GL.setCapabilities(null);
			if (window != 0) glfwDestroyWindow(window);
			glfwTerminate();
		}
	}

	private static int checkFrame(SceneShader shader, int w, int h, float seconds, int blue) {
		glViewport(2, 3, w, h);
		glActiveTexture(GL_TEXTURE3);
		glEnable(GL_DEPTH_TEST);
		glEnable(GL_BLEND);
		shader.begin(w, h);
		int fbo = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
		assertNotEquals(0, fbo);
		assertEquals(0, glGetInteger(GL_READ_FRAMEBUFFER_BINDING));
		glClearDepth(0.25);
		glClearColor(0.0f, 0.5f, 1.0f, 1.0f);
		glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
		shader.end(seconds);
		assertEquals(0, glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING));
		assertEquals(GL_TEXTURE3, glGetInteger(GL_ACTIVE_TEXTURE));
		assertTrue(glIsEnabled(GL_DEPTH_TEST));
		assertTrue(glIsEnabled(GL_BLEND));
		int[] viewport = new int[4];
		glGetIntegerv(GL_VIEWPORT, viewport);
		assertArrayEquals(new int[]{2, 3, w, h}, viewport);
		ByteBuffer pixel = ByteBuffer.allocateDirect(4);
		glReadPixels(4, 4, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixel);
		assertEquals(128, Byte.toUnsignedInt(pixel.get(0)), 1);
		assertEquals(64, Byte.toUnsignedInt(pixel.get(1)), 1);
		assertEquals(blue, Byte.toUnsignedInt(pixel.get(2)), 1);
		assertEquals(GL_NO_ERROR, glGetError());
		return fbo;
	}
}
