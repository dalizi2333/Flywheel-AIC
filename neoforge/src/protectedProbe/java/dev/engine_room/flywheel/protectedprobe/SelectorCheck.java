package dev.engine_room.flywheel.protectedprobe;

import static dev.engine_room.flywheel.protectedprobe.AvatarCheck.*;
import static org.lwjgl.opengl.GL33C.*;

import java.lang.ref.WeakReference;
import java.nio.ByteBuffer;

import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.logging.LogUtils;
import dev.engine_room.flywheel.api.skin.PreviewTimeline;
import dev.engine_room.flywheel.backend.pose.GpuPose;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;
import org.lwjgl.system.MemoryUtil;

/** Viewer A only. Sample the live session card and its real draw calls without capturing any images. */
public final class SelectorCheck {
	private static final String SCREEN = "com.elfmcys.ysm.client.render.gpu.SkinSelector";
	private static final ByteBuffer matrix = BufferUtils.createByteBuffer(64);
	private static int base, normal, specular, grants, closes, head, left, right;
	private static int draws, armDraws, bodyDraws, cardsClosed, query, palette, minSamples;
	private static boolean returning, waiting, finished;
	private static float high, low, entrance, scale, idle;
	private static WeakReference<Object> material = new WeakReference<>(null);
	private static RenderTarget retired;
	private static long retiredFrame;
	private static String failure;

	private static boolean enabled() {
		return Probe.SELECTOR && Probe.A.equals(Minecraft.getInstance().getUser().getName());
	}

	private static void check(boolean ok, String reason) {
		if (!ok) throw new AssertionError(reason);
	}

	private static void healthy() {
		if (failure != null) throw new AssertionError(failure);
	}

	private static int bone(Object pack, String name) {
		for (var node : (Object[]) field(field(pack, "model"), "bones"))
			if (name.equals(field(node, "name"))) return (int) field(node, "index");
		throw new AssertionError("Missing FWY2 fixture joint");
	}

	static void sampler(int program, int unit, String uniform, int expected) {
		int location = glGetUniformLocation(program, uniform);
		check(location >= 0 && glGetUniformi(program, location) == unit, "Incorrect material sampler");
		glActiveTexture(GL_TEXTURE0 + unit);
		check(glGetInteger(GL_TEXTURE_BINDING_2D) == expected && glIsTexture(expected)
				&& glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_WIDTH) == 128
				&& glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_HEIGHT) == 64,
				"Expected bound 128x64 session texture");
	}

	/** Called after the program has installed the uniforms and before the geometry is drawn. */
	public static void bound(Object inputs) {
		if (Probe.HANDOFF_AVATAR) {
			HandoffAvatarCheck.bound(inputs);
			return;
		}
		if (!enabled() || failure != null) return;
		int active = glGetInteger(GL_ACTIVE_TEXTURE);
		try {
			if (material.refersTo(inputs)) return;
			var model = avatar();
			check(model != null, "Material without a live session");
			if (base == 0) {
				base = (int) field(model, "texture");
				normal = (int) field(model, "normalTexture");
				specular = (int) field(model, "specularTexture");
				check(base != normal && normal != specular && base != specular, "Aliased material maps");
				head = bone(model, "Head");
				left = bone(model, "LeftEar");
				right = bone(model, "RightEar");
				grants++;
			}
			check((int) field(inputs, "baseTexture") == base && (int) field(inputs, "normalTexture") == normal
					&& (int) field(inputs, "specularTexture") == specular, "Replaced session texture handles");
			int program = glGetInteger(GL_CURRENT_PROGRAM);
			sampler(program, 0, "Base", base);
			sampler(program, 3, "NormalMap", normal);
			sampler(program, 4, "SpecularMap", specular);
			if (query != 0) {
				check((int) field(inputs, "width") == 256 && (int) field(inputs, "height") == 320, "Wrong preview surface");
				scale = ((Matrix4f) field(inputs, "pose")).m11() / (float) field(model, "height");
			}
			material = new WeakReference<>(inputs);
		} catch (RuntimeException | AssertionError error) {
			failure = "FWY2 material: " + error.getMessage();
		} finally {
			glActiveTexture(active);
		}
	}

	private static Matrix4f read(int index) {
		glGetBufferSubData(GL_COPY_READ_BUFFER, (long) index * GpuPose.PALETTE_STRIDE, matrix);
		return new Matrix4f().set(0, matrix);
	}

	// Remove the head's own motion. Only these two local rotations distinguish IDLE and PREVIEW.
	private static void pose(int gpu, double ticks, boolean preview) {
		check(gpu != 0 && glIsBuffer(gpu), "Missing compute pose");
		int previous = glGetInteger(GL_COPY_READ_BUFFER);
		try {
			glBindBuffer(GL_COPY_READ_BUFFER, gpu);
			var inverse = read(head).invertAffine();
			var l = new Matrix4f(inverse).mul(read(left));
			var r = inverse.mul(read(right));
			float z = (float) Math.toDegrees(Math.atan2(l.m01(), l.m00()));
			float x = (float) Math.toDegrees(Math.atan2(r.m12(), r.m11()));
			double cycle = Math.sin(ticks * Math.PI / 20);
			if (preview) {
				check(Math.abs(x) < .01 && Math.abs(z - cycle * 20) < .01, "Wrong preview-only ear motion");
				high = Math.max(high, z);
				low = Math.min(low, z);
			} else {
				check(Math.abs(z) < .01 && (Math.abs(x) < .01 || Math.abs(x - cycle * 12) < .01),
						"Preview leaked into world or incorrect idle motion");
				idle = Math.max(idle, Math.abs(x));
			}
		} finally {
			glBindBuffer(GL_COPY_READ_BUFFER, previous);
		}
	}

	static void drawn(Object mesh, ByteBuffer bones, Object inputs, int gpu, int passed) {
		if (!enabled() || failure != null) return;
		try {
			check(material.refersTo(inputs), "No PBR program on submitted mesh");
			material.clear();
			if (passed <= 0) return;
			var pack = avatar();
			if (mesh == field(pack, "mesh")) {
				var driver = field(pack, "driver");
				check(bones == field(pack, "palette") && gpu == (int) field(driver, "palette")
						&& gpu != palette, "World and preview poses not independent");
				pose(gpu, (double) field(driver, "lastTick"), false);
				bodyDraws++;
			} else {
				var arm = field(pack, "rightArm");
				check(mesh == field(arm, "mesh") && bones == field(arm, "palette"), "Unexpected hand geometry");
				armDraws++;
			}
		} catch (RuntimeException | AssertionError error) {
			failure = "FWY2 view: " + error.getMessage();
		}
	}

	public static void begin() {
		if (!enabled() || failure != null) return;
		query = glGenQueries();
		glBeginQuery(GL_SAMPLES_PASSED, query);
	}

	public static void end(Object card, Object model, int texture, PreviewTimeline.Sample s, boolean session) {
		if (query == 0) return;
		try {
			glEndQuery(GL_SAMPLES_PASSED);
			int samples = glGetQueryObjecti(query, GL_QUERY_RESULT);
			if (failure != null) return;
			check(session && model == avatar() && texture == base && samples > 0, "Missing visible session card");
			var driver = field(card, "driver");
			int gpu = (int) field(driver, "palette");
			check(driver != field(model, "driver") && gpu != (int) field(field(model, "driver"), "palette")
					&& (palette == 0 || palette == gpu), "Reused world pose or rebuilt preview driver");
			palette = gpu;
			check(s.step() == draws + 1 && (draws == 0 ? s.entrance() == 0 : s.entrance() >= entrance),
					"Unexpected preview clock");
			float expected = 1 + .055f * s.focus() - (1 - s.entrance()) * .23f;
			check(Math.abs(scale - expected) < 1e-4, "Missing preview entrance transform");
			pose(gpu, (float) s.seconds() * 20, true);
			minSamples = draws == 0 ? samples : Math.min(minSamples, samples);
			draws++;
			entrance = s.entrance();
		} catch (RuntimeException | AssertionError error) {
			failure = "FWY2 preview: " + error.getMessage();
		} finally {
			glDeleteQueries(query);
			query = 0;
			scale = 0;
			material.clear();
		}
	}

	public static void closedCard(Object card) {
		if (!enabled() || failure != null) return;
		var surface = field(card, "surface");
		var target = (RenderTarget) field(surface, "target");
		if (!(boolean) field(surface, "closed") || retired != null
				|| palette == 0 || glIsBuffer(palette) || waiting != (closes == 1))
			failure = "Preview target or pose survived closure, or selector closed before withdrawal";
		if (target.getColorTexture() != null || target.getDepthTexture() != null) {
			if (!waiting || target.getDepthTexture() == null || !(target.getColorTexture() instanceof GlTexture color)
					|| color.isClosed() || !transparent(color.glId(), target.width, target.height)) {
				failure = "Revoked preview retained pixels or manual close deferred destruction";
			} else {
				retired = target;
				retiredFrame = (long) field(field(null, "active"), "frame");
			}
		}
		cardsClosed++;
		palette = 0;
	}

	// The extracted GUI still borrows this view until Post. Inspect only the already-cleared target.
	private static boolean transparent(int id, int width, int height) {
		int texture = glGetInteger(GL_TEXTURE_BINDING_2D), pack = glGetInteger(GL_PIXEL_PACK_BUFFER_BINDING);
		int row = glGetInteger(GL_PACK_ROW_LENGTH), alignment = glGetInteger(GL_PACK_ALIGNMENT);
		int skipRows = glGetInteger(GL_PACK_SKIP_ROWS), skipPixels = glGetInteger(GL_PACK_SKIP_PIXELS);
		if (width != 256 || height != 320 || !glIsTexture(id)) return false;
		var pixels = MemoryUtil.memAlloc(width * height * 4);
		try {
			MemoryUtil.memSet(pixels, 0xff);
			glBindBuffer(GL_PIXEL_PACK_BUFFER, 0);
			glPixelStorei(GL_PACK_ROW_LENGTH, 0);
			glPixelStorei(GL_PACK_SKIP_ROWS, 0);
			glPixelStorei(GL_PACK_SKIP_PIXELS, 0);
			glPixelStorei(GL_PACK_ALIGNMENT, 1);
			glBindTexture(GL_TEXTURE_2D, id);
			glGetTexImage(GL_TEXTURE_2D, 0, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
			for (int i = 0; i < pixels.capacity(); i += Long.BYTES)
				if (pixels.getLong(i) != 0) return false;
			return true;
		} finally {
			MemoryUtil.memSet(pixels, 0);
			MemoryUtil.memFree(pixels);
			glBindTexture(GL_TEXTURE_2D, texture);
			glBindBuffer(GL_PIXEL_PACK_BUFFER, pack);
			glPixelStorei(GL_PACK_ROW_LENGTH, row);
			glPixelStorei(GL_PACK_SKIP_ROWS, skipRows);
			glPixelStorei(GL_PACK_SKIP_PIXELS, skipPixels);
			glPixelStorei(GL_PACK_ALIGNMENT, alignment);
		}
	}

	// Null delegates to AvatarCheck, including its existing hand, selector, reload and vanilla checks.
	static Boolean step(Minecraft mc, boolean expected, boolean checkingSelector) {
		if (!enabled()) return null;
		healthy();
		if (retired != null) {
			check(retiredFrame == (long) field(field(null, "active"), "frame")
					&& retired.getColorTexture() == null && retired.getDepthTexture() == null,
					"Borrowed preview not destroyed in the withdrawal frame");
			retired = null;
			LogUtils.getLogger().info("FWY2_SURFACE_PASS transparent=true releasedSameFrame=true");
		}
		if (checkingSelector) {
			check(mc.screen != null && SCREEN.equals(mc.screen.getClass().getName()), "Missing session selector");
			if (entrance < 1 || high < 18 || low > -12 || draws < 8) return false;
			LogUtils.getLogger().info("FWY2_SELECTOR_PASS draws={} samplesMin={} entrance={} leftRange={}..{} idlePeak={}",
					draws, minSamples, entrance, low, high, idle);
		} else if (returning) {
			if (armDraws < 4) return false;
			if (mc.options.getCameraType() == CameraType.FIRST_PERSON) {
				mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
				bodyDraws = 0;
				return false;
			}
			if (bodyDraws < 4 || idle < 9) return false;
			returning = false;
			LogUtils.getLogger().info("FWY2_RETURN_PASS arms={} bodies={} idlePeak={}", armDraws, bodyDraws, idle);
		} else if (waiting) {
			if (expected) return awaitRevoke(mc);
			if (closes == 0) return false;
			check(cardsClosed == 2 && mc.screen == null && avatar() == null, "Selector survived live withdrawal");
			waiting = false;
			finished = true;
			LogUtils.getLogger().info("FWY2_REVOKE_PASS draws={} releasedCards={} releasedModels={}", draws, cardsClosed, closes);
		}
		return null;
	}

	static void returned(Minecraft mc) {
		if (!enabled()) return;
		healthy();
		check(cardsClosed == 1 && glIsTexture(normal) && glIsTexture(specular), "Premature material release");
		returning = true;
		armDraws = bodyDraws = 0;
		idle = 0;
		mc.options.setCameraType(CameraType.FIRST_PERSON);
	}

	static boolean awaitRevoke(Minecraft mc) {
		healthy();
		if (!waiting) {
			waiting = true;
			draws = 0;
			entrance = high = low = 0;
			state("openSelector");
		}
		check(mc.screen != null && SCREEN.equals(mc.screen.getClass().getName()), "Missing withdrawal selector");
		return draws >= 3 && entrance == 1;
	}

	static void closed(Object model) {
		if (!enabled() || failure != null) return;
		if (base == 0 || (int) field(model, "texture") != base || glIsTexture(normal) || glIsTexture(specular))
			failure = "Wrong session material lifetime";
		base = normal = specular = 0;
		closes++;
	}

	static void released() {
		if (!enabled()) return;
		healthy();
		check(query == 0 && palette == 0 && base == 0 && retired == null && grants == closes, "Incomplete material release");
		if (grants > 0) check(finished && cardsClosed == 2, "Missing live withdrawal");
		if (grants == 2) LogUtils.getLogger().info("FWY2_RELEASE_PASS grants={} maps={} cards={}", grants, closes * 2, cardsClosed);
	}
}
