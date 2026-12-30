import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.lwjgl.opengl.ARBDrawBuffersBlend;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL43C;
import org.lwjgl.system.MemoryStack;

import dev.flywheelui.api.UiFrame;
import dev.flywheelui.gl.GlUiRenderer;

/** Run last in the probe's disposable core context. */
final class HostStateProbe {
	private static final int[] CAPS = {
			GL43C.GL_DEPTH_TEST, GL43C.GL_STENCIL_TEST, GL43C.GL_CULL_FACE, GL43C.GL_RASTERIZER_DISCARD,
			GL43C.GL_COLOR_LOGIC_OP, GL43C.GL_DITHER, GL43C.GL_POLYGON_SMOOTH, GL43C.GL_SAMPLE_ALPHA_TO_COVERAGE,
			GL43C.GL_SAMPLE_ALPHA_TO_ONE, GL43C.GL_SAMPLE_COVERAGE, GL43C.GL_SAMPLE_MASK, GL43C.GL_CLIP_DISTANCE0
	};

	static void run() {
		run(true);
	}

	static void run33() {
		run(false);
	}

	private static void run(boolean indexedViewport) {
		int framebuffer = GL43C.glGenFramebuffers();
		int color = GL43C.glGenRenderbuffers();
		int depth = GL43C.glGenRenderbuffers();
		int vao = GL43C.glGenVertexArrays();
		int vbo = GL43C.glGenBuffers();
		int ebo = GL43C.glGenBuffers();
		int program = GL43C.glCreateProgram();
		try {
			attachShader(program, GL43C.GL_VERTEX_SHADER, "void main() { gl_Position = vec4(0, 0, 0, 1); }");
			attachShader(program, GL43C.GL_FRAGMENT_SHADER, "out vec4 color; void main() { color = vec4(0); }");
			GL43C.glLinkProgram(program);
			if (GL43C.glGetProgrami(program, GL43C.GL_LINK_STATUS) == 0)
				throw new AssertionError(GL43C.glGetProgramInfoLog(program));

			// A larger target makes it possible to detect changes outside the offset viewport.
			GL43C.glBindFramebuffer(GL43C.GL_DRAW_FRAMEBUFFER, framebuffer);
			GL43C.glBindFramebuffer(GL43C.GL_READ_FRAMEBUFFER, 0);
			attach(color, GL43C.GL_COLOR_ATTACHMENT0, GL43C.GL_RGBA8);
			attach(depth, GL43C.GL_DEPTH_STENCIL_ATTACHMENT, GL43C.GL_DEPTH24_STENCIL8);
			if (GL43C.glCheckFramebufferStatus(GL43C.GL_DRAW_FRAMEBUFFER) != GL43C.GL_FRAMEBUFFER_COMPLETE)
				throw new AssertionError("Incomplete host FBO");
			GL43C.glViewport(5, 7, 24, 16);
			if (indexedViewport) GL43C.glViewportIndexedf(1, 1, 2, 8, 6);
			GL43C.glDisable(GL43C.GL_SCISSOR_TEST);
			GL43C.glColorMaski(0, true, true, true, true);
			GL43C.glDepthMask(true);
			GL43C.glStencilMask(0xff);
			GL43C.glClearBufferfv(GL43C.GL_COLOR, 0, new float[] {32 / 255f, 64 / 255f, 96 / 255f, 1});
			GL43C.glClearBufferfi(GL43C.GL_DEPTH_STENCIL, 0, 1, 0x5a);

			GL43C.glUseProgram(program);
			GL43C.glBindVertexArray(vao);
			GL43C.glBindBuffer(GL43C.GL_ARRAY_BUFFER, vbo);
			GL43C.glBindBuffer(GL43C.GL_ELEMENT_ARRAY_BUFFER, ebo);
			for (int cap : CAPS) GL43C.glEnable(cap);
			GL43C.glDepthFunc(GL43C.GL_NEVER);
			GL43C.glStencilFunc(GL43C.GL_NEVER, 1, 0xff);
			GL43C.glStencilOp(GL43C.GL_ZERO, GL43C.GL_ZERO, GL43C.GL_ZERO);
			GL43C.glCullFace(GL43C.GL_FRONT_AND_BACK);
			GL43C.glPolygonMode(GL43C.GL_FRONT_AND_BACK, GL43C.GL_LINE);
			GL43C.glLogicOp(GL43C.GL_CLEAR);
			GL43C.glScissor(1, 1, 1, 1);
			GL43C.glEnable(GL43C.GL_SCISSOR_TEST);
			if (indexedViewport) GL43C.glDisablei(GL43C.GL_SCISSOR_TEST, 1);
			GL43C.glDisablei(GL43C.GL_BLEND, 0);
			GL43C.glEnablei(GL43C.GL_BLEND, 1);
			GL43C.glColorMaski(0, false, true, false, false);
			GL43C.glColorMaski(1, true, false, true, false);
			GL43C.glBlendEquationSeparate(GL43C.GL_FUNC_SUBTRACT, GL43C.GL_FUNC_REVERSE_SUBTRACT);
			GL43C.glBlendFuncSeparate(GL43C.GL_SRC_ALPHA, GL43C.GL_DST_COLOR, GL43C.GL_DST_ALPHA, GL43C.GL_ONE);
			if (GL.getCapabilities().OpenGL40) {
				GL43C.glBlendEquationSeparatei(1, GL43C.GL_MAX, GL43C.GL_MIN);
				GL43C.glBlendFuncSeparatei(1, GL43C.GL_ONE, GL43C.GL_ZERO, GL43C.GL_ZERO, GL43C.GL_ONE);
			} else if (GL.getCapabilities().GL_ARB_draw_buffers_blend) {
				ARBDrawBuffersBlend.glBlendEquationSeparateiARB(1, GL43C.GL_MAX, GL43C.GL_MIN);
				ARBDrawBuffersBlend.glBlendFuncSeparateiARB(1, GL43C.GL_ONE, GL43C.GL_ZERO, GL43C.GL_ZERO, GL43C.GL_ONE);
			}
			var expected = snapshot();
			checkError("setup");
			try (var renderer = new GlUiRenderer()) {
				verify(expected, "construction");
				renderer.draw(new UiFrame(24, 16, 1, List.of()));
				verify(expected, "empty frame");
				renderer.draw(new UiFrame(24, 16, 1, List.of(
						new UiFrame.Box(2, 1, 12, 6, 0, 2, 0x80a06020))));
				verify(expected, "draw");
			}
			verify(expected, "close");
			GL43C.glBindFramebuffer(GL43C.GL_READ_FRAMEBUFFER, framebuffer);
			pixel(8, 20, 96, 80, 64);
			pixel(8, 8, 32, 64, 96);
			pixel(1, 1, 32, 64, 96);
			int[] depthStencil = new int[1];
			GL43C.glReadPixels(8, 20, 1, 1, GL43C.GL_DEPTH_STENCIL, GL43C.GL_UNSIGNED_INT_24_8, depthStencil);
			if (depthStencil[0] != 0xffffff5a)
				throw new AssertionError("Host depth or stencil changed");
			checkError("readback");
		} finally {
			for (int cap : CAPS) GL43C.glDisable(cap);
			GL43C.glDisable(GL43C.GL_SCISSOR_TEST);
			GL43C.glDisablei(GL43C.GL_BLEND, 1);
			GL43C.glColorMask(true, true, true, true);
			GL43C.glBlendFunc(GL43C.GL_ONE, GL43C.GL_ZERO);
			GL43C.glBlendEquation(GL43C.GL_FUNC_ADD);
			GL43C.glPolygonMode(GL43C.GL_FRONT_AND_BACK, GL43C.GL_FILL);
			GL43C.glDepthFunc(GL43C.GL_LESS);
			GL43C.glStencilFunc(GL43C.GL_ALWAYS, 0, -1);
			GL43C.glStencilOp(GL43C.GL_KEEP, GL43C.GL_KEEP, GL43C.GL_KEEP);
			GL43C.glCullFace(GL43C.GL_BACK);
			GL43C.glLogicOp(GL43C.GL_COPY);
			GL43C.glEnable(GL43C.GL_DITHER);
			GL43C.glUseProgram(0);
			GL43C.glDeleteProgram(program);
			GL43C.glDeleteVertexArrays(vao);
			GL43C.glDeleteBuffers(vbo);
			GL43C.glDeleteBuffers(ebo);
			GL43C.glDeleteFramebuffers(framebuffer);
			GL43C.glDeleteRenderbuffers(depth);
			GL43C.glDeleteRenderbuffers(color);
		}
		checkError("cleanup");
		System.out.println("PASS host GL state, indexed outputs, split FBOs, offset viewport and depth/stencil");
	}

	private static void attachShader(int program, int type, String body) {
		int shader = GL43C.glCreateShader(type);
		try {
			GL43C.glShaderSource(shader, "#version 330 core\n" + body);
			GL43C.glCompileShader(shader);
			if (GL43C.glGetShaderi(shader, GL43C.GL_COMPILE_STATUS) == 0)
				throw new AssertionError(GL43C.glGetShaderInfoLog(shader));
			GL43C.glAttachShader(program, shader);
		} finally {
			GL43C.glDeleteShader(shader);
		}
	}

	private static void attach(int buffer, int attachment, int format) {
		GL43C.glBindRenderbuffer(GL43C.GL_RENDERBUFFER, buffer);
		GL43C.glRenderbufferStorage(GL43C.GL_RENDERBUFFER, format, 32, 32);
		GL43C.glFramebufferRenderbuffer(GL43C.GL_DRAW_FRAMEBUFFER, attachment, GL43C.GL_RENDERBUFFER, buffer);
	}

	private static void pixel(int x, int y, int r, int g, int b) {
		try (var stack = MemoryStack.stackPush()) {
			var bytes = stack.malloc(4);
			GL43C.glReadPixels(x, y, 1, 1, GL43C.GL_RGBA, GL43C.GL_UNSIGNED_BYTE, bytes);
			int[] expected = {r, g, b, 255};
			for (int i = 0; i < 4; i++) {
				int actual = bytes.get(i) & 255;
				if (Math.abs(actual - expected[i]) > 1)
					throw new AssertionError("Host (" + x + ", " + y + ") channel " + i
							+ " expected " + expected[i] + ", got " + actual);
			}
		}
	}

	private static Map<String, Object> snapshot() {
		var state = new LinkedHashMap<String, Object>();
		for (int key : new int[] {
				GL43C.GL_CURRENT_PROGRAM, GL43C.GL_VERTEX_ARRAY_BINDING, GL43C.GL_ARRAY_BUFFER_BINDING,
				GL43C.GL_ELEMENT_ARRAY_BUFFER_BINDING, GL43C.GL_DRAW_FRAMEBUFFER_BINDING, GL43C.GL_READ_FRAMEBUFFER_BINDING,
				GL43C.GL_RENDERBUFFER_BINDING, GL43C.GL_DEPTH_FUNC, GL43C.GL_DEPTH_WRITEMASK, GL43C.GL_STENCIL_FUNC,
				GL43C.GL_STENCIL_WRITEMASK, GL43C.GL_LOGIC_OP_MODE, GL43C.GL_CULL_FACE_MODE
		}) state.put("binding/state 0x" + Integer.toHexString(key), GL43C.glGetInteger(key));
		for (int cap : CAPS) state.put("enable 0x" + Integer.toHexString(cap), GL43C.glIsEnabled(cap));
		int[] mode = new int[2];
		GL43C.glGetIntegerv(GL43C.GL_POLYGON_MODE, mode);
		state.put("polygon mode", Arrays.toString(mode));
		var caps = GL.getCapabilities();
		boolean indexedBlend = caps.OpenGL40 || caps.GL_ARB_draw_buffers_blend;
		for (int i = 0; i < (caps.OpenGL41 ? 2 : 1); i++) {
			float[] viewport = new float[4];
			int[] scissor = new int[4];
			if (caps.OpenGL41) {
				GL43C.glGetFloati_v(GL43C.GL_VIEWPORT, i, viewport);
				GL43C.glGetIntegeri_v(GL43C.GL_SCISSOR_BOX, i, scissor);
				state.put("scissor test " + i, GL43C.glIsEnabledi(GL43C.GL_SCISSOR_TEST, i));
			} else {
				GL43C.glGetFloatv(GL43C.GL_VIEWPORT, viewport);
				GL43C.glGetIntegerv(GL43C.GL_SCISSOR_BOX, scissor);
				state.put("scissor test", GL43C.glIsEnabled(GL43C.GL_SCISSOR_TEST));
			}
			state.put("viewport " + i, Arrays.toString(viewport));
			state.put("scissor " + i, Arrays.toString(scissor));
		}
		for (int i = 0; i < 2; i++) {
			state.put("blend " + i, GL43C.glIsEnabledi(GL43C.GL_BLEND, i));
			for (int key : new int[] {GL43C.GL_BLEND_EQUATION_RGB, GL43C.GL_BLEND_EQUATION_ALPHA,
					GL43C.GL_BLEND_SRC_RGB, GL43C.GL_BLEND_DST_RGB, GL43C.GL_BLEND_SRC_ALPHA, GL43C.GL_BLEND_DST_ALPHA})
				state.put("blend 0x" + Integer.toHexString(key) + " at " + i,
						indexedBlend ? GL43C.glGetIntegeri(key, i) : GL43C.glGetInteger(key));
			try (var stack = MemoryStack.stackPush()) {
				var mask = stack.malloc(4);
				GL43C.glGetBooleani_v(GL43C.GL_COLOR_WRITEMASK, i, mask);
				state.put("color mask " + i, mask.getInt(0));
			}
		}
		return state;
	}

	private static void verify(Map<String, Object> expected, String stage) {
		var actual = snapshot();
		checkError(stage);
		expected.forEach((key, value) -> {
			if (!value.equals(actual.get(key)))
				throw new AssertionError(stage + " changed " + key + " from " + value + " to " + actual.get(key));
		});
	}

	private static void checkError(String stage) {
		int error = GL43C.glGetError();
		if (error != GL43C.GL_NO_ERROR)
			throw new AssertionError(stage + " GL error 0x" + Integer.toHexString(error));
	}
}
