package dev.engine_room.flywheel.impl;

import com.mojang.blaze3d.opengl.GlTexture;

import dev.engine_room.flywheel.api.internal.SessionMaterialLink;
import dev.engine_room.flywheel.impl.compat.IrisCompat;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.irisshaders.iris.pbr.texture.PBRTextureHolder;
import net.minecraft.client.renderer.texture.AbstractTexture;

/** Render thread only. The holder is borrowed and never enters Iris' ownership or dump list. */
public final class SessionMaterialLinkImpl implements SessionMaterialLink {
	@Override
	public Runnable attach(AbstractTexture base, AbstractTexture normal, AbstractTexture specular) {
		if (!IrisCompat.ACTIVE || !(base.getTexture() instanceof GlTexture gl)) return () -> {};
		return IrisMaps.put(gl.glId(), normal, specular);
	}

	// Keep all Iris descriptors behind the optional client boundary.
	public record IrisMaps(AbstractTexture normalTexture, AbstractTexture specularTexture) implements PBRTextureHolder {
		private static final Int2ObjectOpenHashMap<IrisMaps> BY_ALBEDO = new Int2ObjectOpenHashMap<>();

		static Runnable put(int id, AbstractTexture normal, AbstractTexture specular) {
			var pair = new IrisMaps(normal, specular);
			if (BY_ALBEDO.putIfAbsent(id, pair) != null) throw new IllegalStateException("Duplicate session albedo");
			return () -> BY_ALBEDO.remove(id, pair);
		}

		public static Object resolve(int id, Object original) {
			if (BY_ALBEDO.isEmpty()) return original;
			var pair = BY_ALBEDO.get(id);
			return pair != null ? pair : original;
		}
	}
}
