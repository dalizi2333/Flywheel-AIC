package dev.engine_room.flywheel.api.skin;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import dev.engine_room.flywheel.api.database.PackIndex;

/** Immutable server-side hints only. Never a source of grants, bindings or newer revisions. */
final class ServerProducts {
	private final PackIndex index;
	private final Map<String, PackIndex.Handle> byDigest;

	ServerProducts(PackIndex index, PackIndex.Snapshot snapshot) {
		this.index = index;
		var handles = new HashMap<String, PackIndex.Handle>();
		for (var handle : snapshot.handles().values()) handles.putIfAbsent(handle.digest(), handle);
		byDigest = Map.copyOf(handles);
	}

	/** Called from the registry worker only, between authorization and a fresh binding lookup. */
	Map<String, SkinAsset> load(Set<String> wanted) {
		var handles = new HashMap<String, PackIndex.Handle>();
		for (var key : wanted) {
			var handle = byDigest.get(key);
			if (handle != null) handles.put(handle.id(), handle);
		}
		if (handles.isEmpty()) return Map.of();
		var result = new HashMap<String, SkinAsset>();
		try {
			index.readBatch(handles.values(), SkinAsset.MAX_BYTES).forEach((id, bytes) -> {
				var digest = handles.get(id).digest();
				result.put(digest, SkinAsset.verified(bytes, digest));
			});
		} catch (IOException | IllegalArgumentException unreadable) {
			// A cache miss cannot keep an authorized, archived product from being loaded.
			return Map.of();
		}
		return result;
	}
}
