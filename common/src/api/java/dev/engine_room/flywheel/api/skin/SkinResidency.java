package dev.engine_room.flywheel.api.skin;

import java.util.HashMap;
import java.util.Map;

/** Client-thread accounting. A model owns one FWS1 array, decoded pixels and a texture pair per adapter. */
final class SkinResidency<K> {
	// Reserve space for per-target adapter/GUI state even for a shared model or a one-pixel image.
	static final int BINDING_BYTES = 1024;

	private static final class Resource {
		final String digest;
		final SkinAsset model;
		final long bytes;
		int references;

		Resource(String digest, SkinAsset model, long bytes) {
			this.digest = digest;
			this.model = model;
			this.bytes = bytes;
		}
	}

	private final long limit;
	private final Map<K, Resource> active = new HashMap<>();
	private final Map<String, Resource> models = new HashMap<>();
	private long used;

	SkinResidency(long limit) {
		this.limit = limit;
	}

	static int pixels(SkinPixels image) {
		return image == null ? 0 : image.width() * image.height() * Integer.BYTES;
	}

	static int payload(SkinPixels base, SkinPixels icon, SkinAsset model) {
		return pixels(base) + pixels(icon) + (model == null ? 0 : model.encodedSize());
	}

	boolean contains(K key) {
		return active.containsKey(key);
	}

	SkinAsset model(K key) {
		return active.get(key).model;
	}

	/** Reserve before calling the adapter. On failure the caller must release any previous binding. */
	boolean reserve(K key, String adapter, SkinPixels base, SkinPixels icon, SkinAsset model) {
		String digest = model == null ? null : adapter + "/" + model.digest();
		var next = digest == null ? null : models.get(digest);
		var old = active.get(key);
		if (next != null && next == old) return true;
		if (next == null) {
			next = new Resource(digest, model, payload(base, icon, model) + pixels(base) + pixels(icon));
		}
		long credit = old == null ? 0 : BINDING_BYTES + (old.references == 1 ? old.bytes : 0);
		long cost = BINDING_BYTES + (next.references == 0 ? next.bytes : 0);
		if (cost > limit - used + credit) return false;
		remove(key);
		if (next.references++ == 0 && digest != null) models.put(digest, next);
		active.put(key, next);
		used += cost;
		return true;
	}

	void remove(K key) {
		var old = active.remove(key);
		if (old == null) return;
		used -= BINDING_BYTES;
		if (--old.references == 0) {
			if (old.digest != null) models.remove(old.digest);
			used -= old.bytes;
		}
	}

	void clear() {
		active.clear();
		models.clear();
		used = 0;
	}
}
