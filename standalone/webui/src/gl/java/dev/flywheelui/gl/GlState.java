package dev.flywheelui.gl;

import static org.lwjgl.opengl.ARBDrawBuffersBlend.glBlendEquationSeparateiARB;
import static org.lwjgl.opengl.ARBDrawBuffersBlend.glBlendFuncSeparateiARB;
import static org.lwjgl.opengl.GL43C.GL_ARRAY_BUFFER;
import static org.lwjgl.opengl.GL43C.GL_ARRAY_BUFFER_BINDING;
import static org.lwjgl.opengl.GL43C.GL_BLEND;
import static org.lwjgl.opengl.GL43C.GL_BLEND_DST_ALPHA;
import static org.lwjgl.opengl.GL43C.GL_BLEND_DST_RGB;
import static org.lwjgl.opengl.GL43C.GL_BLEND_EQUATION_ALPHA;
import static org.lwjgl.opengl.GL43C.GL_BLEND_EQUATION_RGB;
import static org.lwjgl.opengl.GL43C.GL_BLEND_SRC_ALPHA;
import static org.lwjgl.opengl.GL43C.GL_BLEND_SRC_RGB;
import static org.lwjgl.opengl.GL43C.GL_CLIP_DISTANCE0;
import static org.lwjgl.opengl.GL43C.GL_COLOR_LOGIC_OP;
import static org.lwjgl.opengl.GL43C.GL_COLOR_WRITEMASK;
import static org.lwjgl.opengl.GL43C.GL_CULL_FACE;
import static org.lwjgl.opengl.GL43C.GL_CURRENT_PROGRAM;
import static org.lwjgl.opengl.GL43C.GL_DEPTH_TEST;
import static org.lwjgl.opengl.GL43C.GL_DITHER;
import static org.lwjgl.opengl.GL43C.GL_FILL;
import static org.lwjgl.opengl.GL43C.GL_FRONT_AND_BACK;
import static org.lwjgl.opengl.GL43C.GL_FUNC_ADD;
import static org.lwjgl.opengl.GL43C.GL_MAX_CLIP_DISTANCES;
import static org.lwjgl.opengl.GL43C.GL_ONE;
import static org.lwjgl.opengl.GL43C.GL_ONE_MINUS_SRC_ALPHA;
import static org.lwjgl.opengl.GL43C.GL_POLYGON_MODE;
import static org.lwjgl.opengl.GL43C.GL_POLYGON_SMOOTH;
import static org.lwjgl.opengl.GL43C.GL_RASTERIZER_DISCARD;
import static org.lwjgl.opengl.GL43C.GL_SAMPLE_ALPHA_TO_COVERAGE;
import static org.lwjgl.opengl.GL43C.GL_SAMPLE_ALPHA_TO_ONE;
import static org.lwjgl.opengl.GL43C.GL_SAMPLE_COVERAGE;
import static org.lwjgl.opengl.GL43C.GL_SAMPLE_MASK;
import static org.lwjgl.opengl.GL43C.GL_SCISSOR_TEST;
import static org.lwjgl.opengl.GL43C.GL_STENCIL_TEST;
import static org.lwjgl.opengl.GL43C.GL_VERTEX_ARRAY_BINDING;
import static org.lwjgl.opengl.GL43C.glBindBuffer;
import static org.lwjgl.opengl.GL43C.glBindVertexArray;
import static org.lwjgl.opengl.GL43C.glBlendEquationSeparate;
import static org.lwjgl.opengl.GL43C.glBlendEquationSeparatei;
import static org.lwjgl.opengl.GL43C.glBlendFuncSeparate;
import static org.lwjgl.opengl.GL43C.glBlendFuncSeparatei;
import static org.lwjgl.opengl.GL43C.glColorMaski;
import static org.lwjgl.opengl.GL43C.glDisable;
import static org.lwjgl.opengl.GL43C.glDisablei;
import static org.lwjgl.opengl.GL43C.glEnable;
import static org.lwjgl.opengl.GL43C.glEnablei;
import static org.lwjgl.opengl.GL43C.glGetBooleani_v;
import static org.lwjgl.opengl.GL43C.glGetInteger;
import static org.lwjgl.opengl.GL43C.glGetIntegerv;
import static org.lwjgl.opengl.GL43C.glIsEnabled;
import static org.lwjgl.opengl.GL43C.glIsEnabledi;
import static org.lwjgl.opengl.GL43C.glPolygonMode;
import static org.lwjgl.opengl.GL43C.glUseProgram;

import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.system.MemoryStack;

/**
 * Save only the bindings used to construct the renderer. Drawing additionally owns
 * raster state, draw buffer zero and scissor zero. The host selects the FBO and viewport.
 */
final class GlState implements AutoCloseable {
	private static final int[] DISABLE = {
			GL_DEPTH_TEST, GL_STENCIL_TEST, GL_CULL_FACE, GL_RASTERIZER_DISCARD,
			GL_COLOR_LOGIC_OP, GL_DITHER, GL_POLYGON_SMOOTH, GL_SAMPLE_ALPHA_TO_COVERAGE,
			GL_SAMPLE_ALPHA_TO_ONE, GL_SAMPLE_COVERAGE, GL_SAMPLE_MASK
	};

	private final GLCapabilities caps = GL.getCapabilities();
	private final boolean indexedScissor = caps.OpenGL41 || caps.GL_ARB_viewport_array;
	private final int program = glGetInteger(GL_CURRENT_PROGRAM);
	private final int vao = glGetInteger(GL_VERTEX_ARRAY_BINDING);
	private final int array = glGetInteger(GL_ARRAY_BUFFER_BINDING);
	private int equationRgb, equationAlpha, srcRgb, srcAlpha, dstRgb, dstAlpha;
	private boolean red, green, blue, alpha, blend, scissor, prepared;
	private int polygonMode, disabled;
	private int[] clipPlanes;
	private int clipCount;

	private GlState() {
	}

	static GlState capture() {
		return new GlState();
	}

	void prepare() {
		blend = glIsEnabledi(GL_BLEND, 0);
		scissor = indexedScissor ? glIsEnabledi(GL_SCISSOR_TEST, 0) : glIsEnabled(GL_SCISSOR_TEST);
		// Scalar queries read draw buffer zero on drivers with per-buffer blending.
		equationRgb = glGetInteger(GL_BLEND_EQUATION_RGB);
		equationAlpha = glGetInteger(GL_BLEND_EQUATION_ALPHA);
		srcRgb = glGetInteger(GL_BLEND_SRC_RGB);
		srcAlpha = glGetInteger(GL_BLEND_SRC_ALPHA);
		dstRgb = glGetInteger(GL_BLEND_DST_RGB);
		dstAlpha = glGetInteger(GL_BLEND_DST_ALPHA);
		try (var stack = MemoryStack.stackPush()) {
			var channels = stack.malloc(4);
			glGetBooleani_v(GL_COLOR_WRITEMASK, 0, channels);
			red = channels.get(0) != 0;
			green = channels.get(1) != 0;
			blue = channels.get(2) != 0;
			alpha = channels.get(3) != 0;
			// The query writes two values. Core profiles require both faces to match.
			var modes = stack.mallocInt(2);
			glGetIntegerv(GL_POLYGON_MODE, modes);
			polygonMode = modes.get(0);
		}

		prepared = true;
		for (int i = 0; i < DISABLE.length; i++) {
			if (glIsEnabled(DISABLE[i])) {
				disabled |= 1 << i;
				glDisable(DISABLE[i]);
			}
		}
		// The UI vertex shader does not write user clip distances.
		int limit = glGetInteger(GL_MAX_CLIP_DISTANCES);
		for (int i = 0; i < limit; i++) {
			if (glIsEnabled(GL_CLIP_DISTANCE0 + i)) {
				if (clipPlanes == null) clipPlanes = new int[limit];
				clipPlanes[clipCount++] = GL_CLIP_DISTANCE0 + i;
				glDisable(GL_CLIP_DISTANCE0 + i);
			}
		}
		if (scissor) {
			if (indexedScissor) glDisablei(GL_SCISSOR_TEST, 0);
			else glDisable(GL_SCISSOR_TEST);
		}
		if (!blend) glEnablei(GL_BLEND, 0);
		if (polygonMode != GL_FILL) glPolygonMode(GL_FRONT_AND_BACK, GL_FILL);
		if (!allChannels()) glColorMaski(0, true, true, true, true);
		setBlend(GL_FUNC_ADD, GL_FUNC_ADD, GL_ONE, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
	}

	private void setBlend(int rgb, int alpha, int srcRgb, int dstRgb, int srcAlpha, int dstAlpha) {
		if (caps.OpenGL40) {
			glBlendEquationSeparatei(0, rgb, alpha);
			glBlendFuncSeparatei(0, srcRgb, dstRgb, srcAlpha, dstAlpha);
		} else if (caps.GL_ARB_draw_buffers_blend) {
			glBlendEquationSeparateiARB(0, rgb, alpha);
			glBlendFuncSeparateiARB(0, srcRgb, dstRgb, srcAlpha, dstAlpha);
		} else {
			// Plain GL 3.3 shares equations and factors across all outputs.
			glBlendEquationSeparate(rgb, alpha);
			glBlendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
		}
	}

	private boolean allChannels() {
		return red && green && blue && alpha;
	}

	@Override
	public void close() {
		glUseProgram(program);
		glBindVertexArray(vao);
		glBindBuffer(GL_ARRAY_BUFFER, array);
		if (!prepared) return;

		setBlend(equationRgb, equationAlpha, srcRgb, dstRgb, srcAlpha, dstAlpha);
		if (!allChannels()) glColorMaski(0, red, green, blue, alpha);
		if (polygonMode != GL_FILL) glPolygonMode(GL_FRONT_AND_BACK, polygonMode);
		if (!blend) glDisablei(GL_BLEND, 0);
		if (scissor) {
			if (indexedScissor) glEnablei(GL_SCISSOR_TEST, 0);
			else glEnable(GL_SCISSOR_TEST);
		}
		for (int i = 0; i < clipCount; i++) glEnable(clipPlanes[i]);
		for (int i = 0; i < DISABLE.length; i++) {
			if ((disabled & 1 << i) != 0) glEnable(DISABLE[i]);
		}
	}
}
