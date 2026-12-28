package dev.engine_room.flywheel.api.skin;

import java.util.ArrayDeque;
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
	public record Binding(Identifier base, Identifier icon, Object iconIdentity, long revision) {}

	// Canonical model deliveries share the same immutable pixel objects. GUI identities remain per target.
	private record Material(SkinPixels base, SkinPixels icon) {}
	private record Installation(Shared textures, Binding binding) {}

	private static final class Shared {
		final Material material;
		final int slot;
		final Identifier base;
		final Identifier icon;
		int references;

		Shared(Material material, int slot, String path) {
			this.material = material;
			this.slot = slot;
			base = upload(path, material.base());
			try {
				icon = material.icon() == null ? base : upload(path + "_icon", material.icon());
			} catch (RuntimeException failure) {
				Minecraft.getInstance().getTextureManager().release(base);
				throw failure;
			}
		}

		void release() {
			var textures = Minecraft.getInstance().getTextureManager();
			try {
				textures.release(base);
			} finally {
				if (!icon.equals(base)) textures.release(icon);
			}
		}
	}

	private static int nextPool;
	private final int pool = nextPool++;
	private final Map<Identifier, Installation> active = new HashMap<>();
	private final Map<Material, Shared> shared = new HashMap<>();
	private final ArrayDeque<Integer> free = new ArrayDeque<>();
	private int nextSlot;

	public Binding get(Identifier target) {
		var installation = active.get(target);
		return installation == null ? null : installation.binding();
	}

	@Override
	public void replace(SkinUpdate update) {
		Installation old;
		if (update.base() == null) {
			old = active.remove(update.target());
		} else {
			// Acquire before releasing the old pair. Recycle names to bound RenderType caches across churn.
			var material = new Material(update.base(), update.icon());
			var textures = shared.computeIfAbsent(material, this::allocate);
			textures.references++;
			var binding = new Binding(textures.base, textures.icon, new Object(), update.revision());
			old = active.put(update.target(), new Installation(textures, binding));
		}
		if (old != null && --old.textures().references == 0) {
			var textures = old.textures();
			shared.remove(textures.material);
			textures.release();
			free.addLast(textures.slot);
		}
	}

	private Shared allocate(Material material) {
		int slot = free.isEmpty() ? nextSlot++ : free.removeFirst();
		try {
			return new Shared(material, slot, "session/" + pool + "/" + slot);
		} catch (RuntimeException failure) {
			free.addLast(slot);
			throw failure;
		}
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
		for (var textures : shared.values()) {
			try {
				textures.release();
			} catch (RuntimeException error) {
				com.mojang.logging.LogUtils.getLogger().warn("Could not release session textures", error);
			}
		}
		active.clear();
		shared.clear();
		free.clear();
		nextSlot = 0;
	}
}
