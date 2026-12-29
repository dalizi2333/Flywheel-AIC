package dev.engine_room.flywheel.api.skin;

import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

import com.mojang.blaze3d.platform.NativeImage;

import dev.engine_room.flywheel.api.internal.SessionMaterialLink;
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
	private record Material(SkinPixels base, SkinPixels icon, SkinAsset.ItemMaterial maps) {}
	private record Installation(Shared textures, Binding binding) {}

	private static final class Shared {
		final Material material;
		final int slot;
		final Identifier base;
		final Identifier icon;
		final ArrayDeque<Identifier> owned = new ArrayDeque<>(4);
		Runnable detach;
		int references;

		Shared(Material material, int slot, String path) {
			this.material = material;
			this.slot = slot;
			try {
				base = acquire(path, material.base());
				icon = material.icon() == null ? base : acquire(path + "_icon", material.icon());
				if (material.maps() != null) {
					var normal = acquire(path + "_n", material.maps().normal());
					var specular = acquire(path + "_s", material.maps().specular());
					var manager = Minecraft.getInstance().getTextureManager();
					detach = SessionMaterialLink.INSTANCE.attach(manager.getTexture(base),
							manager.getTexture(normal), manager.getTexture(specular));
				}
			} catch (RuntimeException | LinkageError failure) {
				release();
				throw failure;
			}
		}

		private Identifier acquire(String path, SkinPixels pixels) {
			var id = upload(path, pixels);
			owned.addFirst(id);
			return id;
		}

		void release() {
			var textures = Minecraft.getInstance().getTextureManager();
			try {
				if (detach != null) detach.run();
			} finally {
				while (!owned.isEmpty()) textures.release(owned.removeFirst());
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
		install(update, null);
	}

	/** Install all maps before publishing the new binding. Never attach model maps to an unrelated recolor. */
	public void installItem(SkinUpdate update, SkinAsset asset) {
		if (asset.isAvatar() || asset.palette() != update.base() || asset.icon() != update.icon())
			throw new IllegalArgumentException("Mismatched item material");
		install(update, asset.material());
	}

	private void install(SkinUpdate update, SkinAsset.ItemMaterial maps) {
		Installation old;
		if (update.base() == null) {
			old = active.remove(update.target());
		} else {
			// Acquire before releasing the old pair. Recycle names to bound RenderType caches across churn.
			var material = new Material(update.base(), update.icon(), maps);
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
		} catch (RuntimeException | LinkageError failure) {
			free.addLast(slot);
			throw new IllegalStateException("Cannot upload session material", failure);
		}
	}

	private static Identifier upload(String path, SkinPixels pixels) {
		var id = Identifier.fromNamespaceAndPath("flywheel", path);
		var image = ClientSkins.image(pixels);
		DynamicTexture texture = null;
		try {
			texture = new SessionTexture(id, image);
			Minecraft.getInstance().getTextureManager().register(id, texture);
			return id;
		} catch (RuntimeException failure) {
			if (texture != null) texture.close();
			else image.close();
			throw failure;
		}
	}

	/** TextureManager's debug atlas dump must not serialize session pixels. */
	private static final class SessionTexture extends DynamicTexture {
		SessionTexture(Identifier id, NativeImage image) {
			super(id::toString, image);
		}

		@Override public void dumpContents(Identifier id, Path directory) {}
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
