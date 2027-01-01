package dev.engine_room.flywheel.actorcheck;

import java.nio.FloatBuffer;
import java.nio.ShortBuffer;
import java.util.Locale;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.ARBRobustness;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL43C;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import com.mojang.blaze3d.opengl.GlTexture;

import dev.engine_room.flywheel.impl.SessionMaterialLinkImpl.IrisMaps;
import dev.engine_room.flywheel.lib.util.ShadersModHelper;

import static dev.engine_room.flywheel.actorcheck.Control.check;

/** Photon v1.4 only. No saved frames, no G-buffer samples from outside this draw's depth footprint. */
public final class SessionReadback {
	private static final int[] PACK = {GL43C.GL_PACK_ALIGNMENT, GL43C.GL_PACK_ROW_LENGTH, GL43C.GL_PACK_SKIP_PIXELS,
			GL43C.GL_PACK_SKIP_ROWS, GL43C.GL_PACK_SWAP_BYTES};
	private static final int[] viewport = new int[4];
	private static FloatBuffer first;
	private static FloatBuffer last;
	private static ShortBuffer pixels;
	private static int fbo, attachment, width, height;
	private static String bindings;
	private static boolean matched, reading;

	public static void before() {
		if (!MaterialWitness.requested || MaterialWitness.error != null || ShadersModHelper.isRenderingShadowPass()) return;
		int active = GL43C.glGetInteger(GL43C.GL_ACTIVE_TEXTURE);
		try {
			int base = texture(0);
			if (!(IrisMaps.resolve(base, null) instanceof IrisMaps maps)) return;
			var normal = (GlTexture) maps.normalTexture().getTexture();
			var specular = (GlTexture) maps.specularTexture().getTexture();
			MaterialWitness.borrowed.add(normal);
			MaterialWitness.borrowed.add(specular);
			bindings = inspect(base, normal.glId(), specular.glId());
			fbo = GL43C.glGetInteger(GL43C.GL_DRAW_FRAMEBUFFER_BINDING);
			attachment = GL43C.glGetInteger(GL43C.GL_DRAW_BUFFER1);
			check(fbo != 0 && attachment != GL43C.GL_NONE, "Missing Photon material attachment");
			GL43C.glGetIntegerv(GL43C.GL_VIEWPORT, viewport);
			width = viewport[2];
			height = viewport[3];
			check(width > 0 && height > 0 && width <= 2048 && height <= 2048, "Unexpected test viewport");
			int n = width * height;
			if (first == null || first.capacity() != n) {
				first = BufferUtils.createFloatBuffer(n);
				last = BufferUtils.createFloatBuffer(n);
				pixels = BufferUtils.createShortBuffer(n * 4);
			}
			read(first, false);
			reading = true;
		} catch (Throwable failure) {
			MaterialWitness.error = failure;
		} finally {
			GL43C.glActiveTexture(active);
		}
	}

	private static int texture(int unit) {
		GL43C.glActiveTexture(GL43C.GL_TEXTURE0 + unit);
		return GL43C.glGetInteger(GL43C.GL_TEXTURE_BINDING_2D);
	}

	private static String inspect(int base, int normal, int specular) {
		int program = GL43C.glGetInteger(GL43C.GL_CURRENT_PROGRAM);
		int diffuse = base, n = -1, s = -1;
		try (var stack = MemoryStack.stackPush()) {
			var size = stack.mallocInt(1);
			var type = stack.mallocInt(1);
			for (int i = 0; i < GL43C.glGetProgrami(program, GL43C.GL_ACTIVE_UNIFORMS); i++) {
				String name = GL43C.glGetActiveUniform(program, i, 512, size, type);
				if (type.get(0) != GL43C.GL_SAMPLER_2D) continue;
				int location = GL43C.glGetUniformLocation(program, name);
				if (location < 0) continue;
				int unit = GL43C.glGetUniformi(program, location);
				String key = name.toLowerCase(Locale.ROOT);
				if (key.equals("gtexture") || key.equals("tex") || key.equals("sampler0")) diffuse = texture(unit);
				if (key.contains("normal")) n = texture(unit);
				if (key.contains("specular")) s = texture(unit);
			}
		}
		matched = diffuse == base && n == normal && s == specular;
		return "expected=" + base + "/" + normal + "/" + specular + " actual=" + diffuse + "/" + n + "/" + s;
	}

	private static void read(FloatBuffer depth, boolean material) {
		check(GL.getCapabilities().GL_ARB_robustness, "Bounded readback required by the verifier");
		check(GL43C.glGetInteger(GL43C.GL_PIXEL_PACK_BUFFER_BINDING) == 0, "Unexpected PBO");
		int previous = GL43C.glGetInteger(GL43C.GL_READ_FRAMEBUFFER_BINDING);
		GL43C.glBindFramebuffer(GL43C.GL_READ_FRAMEBUFFER, fbo);
		int target = GL43C.glGetInteger(GL43C.GL_READ_BUFFER);
		int[] saved = new int[PACK.length];
		for (int i = 0; i < saved.length; i++) {
			saved[i] = GL43C.glGetInteger(PACK[i]);
			GL43C.glPixelStorei(PACK[i], i == 0 ? 1 : 0);
		}
		try {
			ARBRobustness.glReadnPixelsARB(viewport[0], viewport[1], width, height, GL43C.GL_DEPTH_COMPONENT, GL43C.GL_FLOAT, depth);
			if (material) {
				GL43C.glReadBuffer(attachment);
				ARBRobustness.glReadnPixelsARB(viewport[0], viewport[1], width, height, GL43C.GL_RGBA, GL43C.GL_UNSIGNED_SHORT, pixels);
			}
		} finally {
			for (int i = 0; i < saved.length; i++) GL43C.glPixelStorei(PACK[i], saved[i]);
			GL43C.glReadBuffer(target);
			GL43C.glBindFramebuffer(GL43C.GL_READ_FRAMEBUFFER, previous);
		}
	}

	public static void after() {
		if (!reading) return;
		reading = false;
		try {
			read(last, true);
			int low = 0, mid = 0, high = 0, samples = 0;
			for (int i = 0; i < width * height; i++) {
				if (first.get(i) == last.get(i)) continue;
				samples++;
				if ((pixels.get(4 * i + 2) & 65535) != 2621) continue;
				switch (pixels.get(4 * i + 3) & 65535) {
				case 65280 -> low++;
				case 65440 -> mid++;
				case 65535 -> high++;
				}
			}
			if (samples == 0) return;
			String detail = bindings + " B0/160/255=" + low + "/" + mid + "/" + high + " depth=" + samples;
			check(matched && low > 0 && mid > 0 && high > 0 && low + mid + high == samples,
					"Wrong session maps or packed values: " + detail);
			MaterialWitness.result = detail;
			MaterialWitness.requested = false;
		} catch (Throwable failure) {
			MaterialWitness.error = failure;
		} finally {
			MemoryUtil.memSet(first, 0);
			MemoryUtil.memSet(last, 0);
			MemoryUtil.memSet(pixels, 0);
		}
	}
}
