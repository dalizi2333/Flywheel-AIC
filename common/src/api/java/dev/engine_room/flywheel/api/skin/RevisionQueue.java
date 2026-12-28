package dev.engine_room.flywheel.api.skin;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/** Single-owner inbox. Retain high-water marks across removals, until the connection ends. */
public final class RevisionQueue<K, V> {
	private final Map<K, Long> revisions = new LinkedHashMap<>();
	private final Map<K, V> pending = new LinkedHashMap<>();
	private final int capacity;

	public RevisionQueue(int capacity) {
		if (capacity < 1) throw new IllegalArgumentException();
		this.capacity = capacity;
	}

	public boolean offer(K key, long revision, V value) {
		Long seen = revisions.get(key);
		if (revision < 1 || (seen == null ? revisions.size() >= capacity : seen >= revision)) return false;
		revisions.put(key, revision);
		pending.put(key, value);
		return true;
	}

	public void drain(int budget, Consumer<V> apply) {
		while (budget-- > 0 && !pending.isEmpty()) {
			var first = pending.keySet().iterator().next();
			apply.accept(pending.remove(first));
		}
	}

	public void clear() {
		pending.clear();
		revisions.clear();
	}
}
