package dev.engine_room.flywheel.api.skin;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/**
 * Client-owned material bindings for a fixed local mesh. Borrow only until the next frame.
 * The icon identity is unique per installation, even if a reconnect reuses the same revision.
 */
public final class SkinTextures implements ClientSkins.Receiver {
	public record Binding(Identifier base, Identifier icon, Object iconIdentity, long revision) {
		private void release() {
			var textures = Minecraft.getInstance().getTextureManager();
			textures.release(base);
			if (!icon.equals(base)) textures.release(icon);
		}
	}

	private static int nextPool;
	private final int pool = nextPool++;
	private final Map<Identifier, Binding> active = new HashMap<>();
	private final Map<Identifier, Integer> slots = new HashMap<>();

	public Binding get(Identifier target) {
		return active.get(target);
	}

	@Override
	public void replace(SkinUpdate update) {
		var target = update.target();
		var old = active.get(target);
		if (update.base() == null) {
			active.remove(target);
		} else {
			// Alternate two slots. RenderType caches must not grow with the number of swaps.
			int slot = slots.computeIfAbsent(target, key -> slots.size());
			String prefix = "session/" + pool + "/" + slot + "/";
			String path = prefix + (old != null && old.base().getPath().equals(prefix + "a") ? "b" : "a");
			var base = upload(path, update.base());
			Identifier icon;
			try {
				icon = update.icon() == null ? base : upload(path + "_icon", update.icon());
			} catch (RuntimeException failure) {
				Minecraft.getInstance().getTextureManager().release(base);
				throw failure;
			}
			active.put(target, new Binding(base, icon, new Object(), update.revision()));
		}
		if (old != null) old.release();
	}

	private static Identifier upload(String path, SkinPixels pixels) {
		var id = Identifier.fromNamespaceAndPath("flywheel", path);
		var image = ClientSkins.image(pixels);
		DynamicTexture texture = null;
		try {
			texture = new DynamicTexture(id::toString, image);
			Minecraft.getInstance().getTextureManager().register(id, texture);
			return id;
		} catch (RuntimeException failure) {
			if (texture != null) texture.close();
			else image.close();
			throw failure;
		}
	}

	@Override
	public void disconnect() {
		active.values().forEach(Binding::release);
		active.clear();
		slots.clear();
	}
}
