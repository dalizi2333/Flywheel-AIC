package dev.engine_room.flywheel.actorcheck;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import com.mojang.blaze3d.opengl.GlTexture;
import dev.engine_room.flywheel.backend.actor.SkinnedEntityPass;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.Minecraft;

import static dev.engine_room.flywheel.actorcheck.Control.*;
import static org.lwjgl.opengl.GL43C.*;

/** Blocking queries only in this disposable probe. No vertex readback or production timing hooks. */
public final class Samples {
	static int lit, shadow, peak, maps, errors;
	static boolean suppressCaster;
	static int suppressed;
	private static int query, frames, passes;

	/** Verification only. Keep the geometry, scene, light and camera unchanged. */
	public static boolean skipCaster() {
		if (!suppressCaster || !ActorViewer.shadowPass()) return false;
		suppressed++;
		return true;
	}
	private static final Set<Integer> checked = new HashSet<>();

	public static void before() {
		if (ActorViewer.shadowPass() ? ++passes % 17 != 2 : ++frames % 17 != 2) return;
		query = glGenQueries();
		glBeginQuery(GL_SAMPLES_PASSED, query);
	}

	public static void after() {
		if (query == 0) return;
		glEndQuery(GL_SAMPLES_PASSED);
		int samples = glGetQueryObjecti(query, GL_QUERY_RESULT);
		glDeleteQueries(query);
		query = 0;
		measure(samples);
	}

	static void measure(int samples) {
		boolean dark = ActorViewer.shadowPass(), hand = SkinnedEntityPass.inHand();
		if (dark) shadow += samples;
		else if (!hand) {
			lit += samples;
			peak = Math.max(peak, samples);
		}
		int target = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
		int depth = target == 0 ? 0 : glGetFramebufferAttachmentParameteri(GL_DRAW_FRAMEBUFFER,
				GL_DEPTH_ATTACHMENT, GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME);
		int scene = ((GlTexture)Minecraft.getInstance().getMainRenderTarget().getDepthTexture()).glId();
		int program = glGetInteger(GL_CURRENT_PROGRAM);
		if (depth == 0 || (dark == (depth == scene) && !hand)) errors++;
		if (checked.add(program)) {
			LOG.info("ACTOR_SAMPLES shadow={} hand={} samples={} fbo={} depth={} scene={} writes={} program={} samplers={}",
					dark, hand, samples, target, depth, scene, glGetBoolean(GL_DEPTH_WRITEMASK), program, samplers(program));
		}
		int error = glGetError();
		if (error != GL_NO_ERROR) {
			LOG.error("ACTOR_GL_ERROR {}", error);
			errors++;
		}
	}

	private static Map<String, Integer> samplers(int program) {
		int restore = glGetInteger(GL_ACTIVE_TEXTURE);
		Map<String, Integer> textures = new HashMap<>();
		try (var stack = org.lwjgl.system.MemoryStack.stackPush()) {
			var size = stack.mallocInt(1);
			var type = stack.mallocInt(1);
			for (int i = 0; i < glGetProgrami(program, GL_ACTIVE_UNIFORMS); ++i) {
				String name = glGetActiveUniform(program, i, 512, size, type);
				if (type.get(0) != GL_SAMPLER_2D) continue;
				int location = glGetUniformLocation(program, name);
				if (location < 0) continue;
				glActiveTexture(GL_TEXTURE0 + glGetUniformi(program, location));
				textures.put(name, glGetInteger(GL_TEXTURE_BINDING_2D));
			}
		} finally {
			glActiveTexture(restore);
		}
		// Keep the no-Iris control compilable without any shader API jar.
		try {
			var type = Class.forName("dev.engine_room.flywheel.impl.SessionMaterialLinkImpl$IrisMaps");
			var resolve = type.getMethod("resolve", int.class, Object.class);
			for (int tex : textures.values()) {
				var pair = resolve.invoke(null, tex, null);
				if (pair == null) continue;
				int normal = ((GlTexture)((AbstractTexture)type.getMethod("normalTexture").invoke(pair)).getTexture()).glId();
				int specular = ((GlTexture)((AbstractTexture)type.getMethod("specularTexture").invoke(pair)).getTexture()).glId();
				if (textures.containsValue(normal) && textures.containsValue(specular)) maps++;
				LOG.info("ACTOR_MATERIAL base={} normal={} specular={} bound={}/{}", tex, normal, specular,
						textures.containsValue(normal), textures.containsValue(specular));
			}
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
		return textures;
	}
}
