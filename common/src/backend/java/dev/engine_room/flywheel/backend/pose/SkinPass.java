package dev.engine_room.flywheel.backend.pose;

import static org.lwjgl.opengl.ARBDrawBuffersBlend.*;
import static org.lwjgl.opengl.GL43C.*;

import org.lwjgl.opengl.GL;

/**
 * Render-thread submission for a borrowed triangle VAO and independent SSBO palettes. The caller
 * supplies and restores the surrounding GL state, including binding 0 and texture units 0..4.
 * Only co-resolve transparent actors when they can share a weighted OIT layer. Overlapping actors
 * that require separate compositing must be submitted in separate calls, in the original order.
 */
public final class SkinPass {
	private static final float[] ZERO = { 0, 0, 0, 0 };
	private static final float[] ONE = { 1, 1, 1, 1 };

	private SkinPass() {
	}

	public record Material(int sampler, int base, int overlay, int light, int normal, int specular) {
	}

	/** The accumulation framebuffer shares the destination's depth texture. Zero selects opaque only. */
	public record Target(int render, int width, int height, int accumulation, int weightedColor, int revealage) {
	}

	/** The host owns its shader variants, vertex layout and uniform semantics. No callbacks draw. */
	public interface Programs {
		void bind(int slot, boolean translucent);
		void resolve();
	}

	public static void draw(Target target, Material material, int vao, int vertices, int firstTranslucent,
			int[] palettes, Programs shaders) {
		if (vao == 0 || vertices <= 0 || vertices % 3 != 0 || firstTranslucent < 0 || firstTranslucent > vertices
				|| firstTranslucent % 3 != 0 || target.width <= 0 || target.height <= 0 || palettes.length == 0
				|| shaders == null || material.base == 0 || (material.normal == 0) != (material.specular == 0)
				|| (target.accumulation == 0) != (firstTranslucent == vertices)
				|| target.accumulation != 0 && (target.weightedColor == 0 || target.revealage == 0
						|| target.weightedColor == target.revealage || target.accumulation == target.render)) {
			throw new IllegalArgumentException("Incompatible skinned submission");
		}
		for (int id : palettes) {
			if (id == 0) throw new IllegalArgumentException("Missing GPU palette");
		}
		glBindFramebuffer(GL_DRAW_FRAMEBUFFER, target.render);
		glViewport(0, 0, target.width, target.height);
		glBindVertexArray(vao);
		texture(material.sampler, 0, material.base);
		texture(material.sampler, 1, material.overlay);
		texture(material.sampler, 2, material.light);
		if (material.normal != 0) {
			texture(material.sampler, 3, material.normal);
			texture(material.sampler, 4, material.specular);
		}
		glEnable(GL_DEPTH_TEST);
		glDepthFunc(GL_LEQUAL);
		glDepthMask(true);
		glDisable(GL_CULL_FACE);
		glDisablei(GL_BLEND, 0);
		glColorMaski(0, true, true, true, true);
		for (int i = 0; i < palettes.length; i++) {
			glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, palettes[i]);
			shaders.bind(i, false);
			glDrawArrays(GL_TRIANGLES, 0, vertices);
		}
		if (target.accumulation == 0) return;

		glBindFramebuffer(GL_DRAW_FRAMEBUFFER, target.accumulation);
		glColorMaski(1, true, true, true, true);
		glClearBufferfv(GL_COLOR, 0, ZERO);
		glClearBufferfv(GL_COLOR, 1, ONE);
		glDepthMask(false);
		blend(0, GL_ONE, GL_ONE, GL_ONE, GL_ONE);
		blend(1, GL_ZERO, GL_ONE_MINUS_SRC_COLOR, GL_ZERO, GL_ONE_MINUS_SRC_ALPHA);
		for (int i = 0; i < palettes.length; i++) {
			if (palettes.length > 1) glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, palettes[i]);
			shaders.bind(i, true);
			glDrawArrays(GL_TRIANGLES, firstTranslucent, vertices - firstTranslucent);
		}
		glBindFramebuffer(GL_DRAW_FRAMEBUFFER, target.render);
		glDisable(GL_DEPTH_TEST);
		blend(0, GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
		texture(material.sampler, 0, target.weightedColor);
		texture(material.sampler, 1, target.revealage);
		shaders.resolve();
		glDrawArrays(GL_TRIANGLES, 0, 3);
	}

	private static void blend(int slot, int src, int dst, int srcAlpha, int dstAlpha) {
		glEnablei(GL_BLEND, slot);
		if (GL.getCapabilities().OpenGL40) {
			glBlendEquationSeparatei(slot, GL_FUNC_ADD, GL_FUNC_ADD);
			glBlendFuncSeparatei(slot, src, dst, srcAlpha, dstAlpha);
		} else {
			glBlendEquationSeparateiARB(slot, GL_FUNC_ADD, GL_FUNC_ADD);
			glBlendFuncSeparateiARB(slot, src, dst, srcAlpha, dstAlpha);
		}
	}

	private static void texture(int sampler, int unit, int id) {
		glActiveTexture(GL_TEXTURE0 + unit);
		glBindTexture(GL_TEXTURE_2D, id);
		glBindSampler(unit, sampler);
	}
}
