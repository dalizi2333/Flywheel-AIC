package dev.engine_room.flywheel.api.skin;

import java.util.HashMap;
import java.util.Map;

/** Client-thread accounting. Each adapter shares the encoded model, decoded pixels and textures. */
final class SkinResidency<K> {
	// Reserve space for per-target adapter/GUI state even for a shared model or a one-pixel image.
	static final int BINDING_BYTES = 1024;

	private record ModelKey(String adapter, String digest) {}

	private static final class Resource {
		final ModelKey key;
		final SkinAsset model;
		final long bytes;
		int references;
		int grants;

		Resource(ModelKey key, SkinAsset model, long bytes) {
			this.key = key;
			this.model = model;
			this.bytes = bytes;
		}
	}

	private final long limit;
	// Logical grants change at receive time. GPU bindings change later at a frame boundary.
	private final Map<K, Resource> granted = new HashMap<>();
	private final Map<K, Resource> active = new HashMap<>();
	private final Map<ModelKey, Resource> models = new HashMap<>();
	private long used;

	SkinResidency(long limit) {
		this.limit = limit;
	}

	static int pixels(SkinPixels image) {
		return image == null ? 0 : image.width() * image.height() * Integer.BYTES;
	}

	static int payload(SkinPixels base, SkinPixels icon, SkinAsset model) {
		return pixels(base) + pixels(icon) + (model == null ? 0 : model.encodedSize() + extraTextures(model));
	}

	private static int extraTextures(SkinAsset model) {
		if (model.material() != null) return pixels(model.material().normal()) + pixels(model.material().specular());
		return model.effects() == null ? 0 : model.effects().textureBytes();
	}

	/** Resolve a reference against queued and installed models, excluding grants already withdrawn. */
	SkinAsset lookup(String adapter, String digest) {
		var resource = models.get(new ModelKey(adapter, digest));
		return resource == null || resource.grants == 0 ? null : resource.model;
	}

	/** Use the same immutable object for the inbox charge, pixel pair and subsequent installs. */
	SkinAsset canonical(String adapter, SkinAsset model) {
		var resource = models.get(new ModelKey(adapter, model.digest()));
		return resource == null ? model : resource.model;
	}

	void grant(K key, String adapter, SkinAsset model) {
		var modelKey = new ModelKey(adapter, model.digest());
		var next = models.computeIfAbsent(modelKey, id -> resource(id, model.palette(), model.icon(), model));
		next.grants++;
		withdraw(key);
		granted.put(key, next);
	}

	void withdraw(K key) {
		var old = granted.remove(key);
		if (old != null && --old.grants == 0 && old.references == 0) models.remove(old.key);
	}

	private static Resource resource(ModelKey key, SkinPixels base, SkinPixels icon, SkinAsset model) {
		return new Resource(key, model, payload(base, icon, model) + pixels(base) + pixels(icon)
				+ (model == null ? 0 : extraTextures(model)));
	}

	boolean contains(K key) {
		return active.containsKey(key);
	}

	SkinAsset model(K key) {
		return active.get(key).model;
	}

	/** Reserve before calling the adapter. On failure the caller must release any previous binding. */
	boolean reserve(K key, String adapter, SkinPixels base, SkinPixels icon, SkinAsset model) {
		var modelKey = model == null ? null : new ModelKey(adapter, model.digest());
		var next = modelKey == null ? null : models.get(modelKey);
		var old = active.get(key);
		if (next != null && next == old) return true;
		if (next == null) {
			next = resource(modelKey, base, icon, model);
		}
		long credit = old == null ? 0 : BINDING_BYTES + (old.references == 1 ? old.bytes : 0);
		long cost = BINDING_BYTES + (next.references == 0 ? next.bytes : 0);
		if (cost > limit - used + credit) return false;
		remove(key);
		if (next.references++ == 0 && modelKey != null) models.put(modelKey, next);
		active.put(key, next);
		used += cost;
		return true;
	}

	void remove(K key) {
		var old = active.remove(key);
		if (old == null) return;
		used -= BINDING_BYTES;
		if (--old.references == 0) {
			if (old.key != null && old.grants == 0) models.remove(old.key);
			used -= old.bytes;
		}
	}

	void clear() {
		granted.clear();
		active.clear();
		models.clear();
		used = 0;
	}
}
