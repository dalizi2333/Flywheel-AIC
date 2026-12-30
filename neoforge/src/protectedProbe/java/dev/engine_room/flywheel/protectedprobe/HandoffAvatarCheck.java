package dev.engine_room.flywheel.protectedprobe;

import static dev.engine_room.flywheel.protectedprobe.AvatarCheck.*;
import static org.lwjgl.opengl.GL33C.*;

import java.lang.ref.WeakReference;
import java.nio.ByteBuffer;
import java.util.Map;

import com.mojang.logging.LogUtils;

import dev.engine_room.flywheel.api.skin.SkinAsset;

/** Check B's actual draw on A. Store handles only until YSM closes this session. */
final class HandoffAvatarCheck {
	private static WeakReference<Object> live;
	private static int normal, specular, palette;
	private static String failure;
	private static boolean bound, pendingClose, closedPbr;

	static void bound(Object inputs) {
		if (failure != null) return;
		int active = glGetInteger(GL_ACTIVE_TEXTURE);
		try {
			var model = remote("remoteModel", Combined.HOLDER);
			if (model == null) throw new AssertionError("No remote avatar for B");
			if (live == null) {
				var entries = (Map<?, ?>) field(SplitAvatarCheck.others(), "entries");
				var entry = entries.get(Combined.HOLDER);
				if (entries.size() != 1 || entry == null || field(entry, "model") != model)
					throw new AssertionError("Unexpected avatar entry");
				var asset = (SkinAsset) field(entry, "asset");
				if (!Probe.HASH_Y.equals(asset.digest())) throw new AssertionError("Wrong avatar on B");
				live = new WeakReference<>(model);
				normal = (int) field(model, "normalTexture");
				specular = (int) field(model, "specularTexture");
				palette = (int) field(field(model, "driver"), "palette");
				boolean pbr = asset.effects() != null && asset.effects().normal() != null;
				if (pbr != (normal != 0) || pbr != (specular != 0)) throw new AssertionError("Wrong avatar maps");
			}
			int base = (int) field(model, "texture");
			if (!live.refersTo(model) || inputs != null && (base != (int) field(inputs, "baseTexture")
					|| normal != (int) field(inputs, "normalTexture") || specular != (int) field(inputs, "specularTexture")))
				throw new AssertionError("Changed avatar or texture while the grant was retained");
			int program = glGetInteger(GL_CURRENT_PROGRAM);
			if (inputs == null) {
				// Packs choose their own units, and some use integrated materials without maps.
				int slot = glGetUniformLocation(program, "gtexture");
				String sampler = slot >= 0 ? "gtexture" : "tex";
				checkPackSampler(program, sampler, base, true);
				if (normal != 0) {
					checkPackSampler(program, "normals", normal, Probe.REQUIRE_PBR);
					checkPackSampler(program, "specular", specular, Probe.REQUIRE_PBR);
				}
				bound = true;
				return;
			}
			SelectorCheck.sampler(program, 0, "Base", base);
			if (normal != 0) {
				if (normal == specular || base == normal || base == specular) throw new AssertionError("Aliased avatar maps");
				SelectorCheck.sampler(program, 3, "NormalMap", normal);
				SelectorCheck.sampler(program, 4, "SpecularMap", specular);
			}
			bound = true;
		} catch (AssertionError error) {
			failure = error.getMessage();
		} finally {
			glActiveTexture(active);
		}
	}

	private static void checkPackSampler(int program, String uniform, int texture, boolean required) {
		int location = glGetUniformLocation(program, uniform);
		if (location < 0) {
			if (required) throw new AssertionError("Missing avatar shader sampler " + uniform);
			return;
		}
		SelectorCheck.sampler(program, glGetUniformi(program, location), uniform, texture);
	}

	static void drawn(Object mesh, ByteBuffer bones, int gpuPalette) {
		var model = remote("remoteModel", Combined.HOLDER);
		if (failure == null && (!bound || live == null || !live.refersTo(model) || mesh != field(model, "mesh")
				|| bones != field(model, "palette") || gpuPalette != palette || palette != 0 && !glIsBuffer(palette)))
			failure = "Avatar submission lost its mesh, textures or private pose";
		bound = false;
	}

	static void closed(Object model) {
		if (live == null || !live.refersTo(model) || normal != 0 && (glIsTexture(normal) || glIsTexture(specular))
				|| palette != 0 && glIsBuffer(palette)) failure = "Stale avatar material or pose after close";
		// JFR audits every write from the ModelPack.close stack, including diagnostic logs.
		// Record the handles here and report from the independent frame checkpoint.
		pendingClose = true;
		closedPbr = normal != 0;
		live = null;
		normal = specular = palette = 0;
		bound = false;
	}

	static void check(boolean enabled) {
		healthy();
		if (enabled != (live != null)) throw new AssertionError("Unexpected live YSM state");
		if (pendingClose) {
			if (enabled) throw new AssertionError("Avatar replaced without passing a release checkpoint");
			LogUtils.getLogger().info("HANDOFF_BODY_RELEASE pbr={} closed=true", closedPbr);
			pendingClose = false;
		}
	}

	static void healthy() {
		if (failure != null) throw new AssertionError(failure);
	}
}
