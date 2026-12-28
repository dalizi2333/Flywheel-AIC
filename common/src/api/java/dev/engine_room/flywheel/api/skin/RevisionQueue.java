package dev.engine_room.flywheel.api.skin;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/** Single-owner inbox. Only outstanding work spends capacity. Version history lasts until disconnect. */
public final class RevisionQueue<K, V> {
	public enum Result { ACCEPTED, STALE, FULL }

	private record Entry<V>(V value, long bytes) {}

	private final Map<K, Long> revisions = new HashMap<>();
	private final LinkedHashMap<K, Entry<V>> pending = new LinkedHashMap<>();
	private final int capacity;
	private final long byteLimit;
	private long pendingBytes;

	public RevisionQueue(int capacity) {
		this(capacity, Long.MAX_VALUE);
	}

	public RevisionQueue(int capacity, long byteLimit) {
		if (capacity < 1 || byteLimit < 1) throw new IllegalArgumentException();
		this.capacity = capacity;
		this.byteLimit = byteLimit;
	}

	public boolean offer(K key, long revision, V value) {
		return offer(key, revision, value, 0) == Result.ACCEPTED;
	}

	/** Replacement keeps the original FIFO position. A rejected offer changes neither data nor revision. */
	public Result offer(K key, long revision, V value, long bytes) {
		if (bytes < 0) throw new IllegalArgumentException();
		if (revision <= revisions.getOrDefault(key, 0L)) return Result.STALE;
		var old = pending.get(key);
		long retained = pendingBytes - (old == null ? 0 : old.bytes());
		if ((old == null && pending.size() >= capacity) || bytes > byteLimit - retained) return Result.FULL;
		revisions.put(key, revision);
		pending.put(key, new Entry<>(value, bytes));
		pendingBytes = retained + bytes;
		return Result.ACCEPTED;
	}

	/** Withdraw pending work even at capacity. The owner releases any live binding at the next safe boundary. */
	public boolean cancel(K key, long revision) {
		if (revision <= revisions.getOrDefault(key, 0L)) return false;
		revisions.put(key, revision);
		var old = pending.remove(key);
		if (old != null) pendingBytes -= old.bytes();
		return true;
	}

	public void drain(int budget, Consumer<V> apply) {
		while (budget-- > 0 && !pending.isEmpty()) {
			var entry = pending.pollFirstEntry().getValue();
			pendingBytes -= entry.bytes();
			apply.accept(entry.value());
		}
	}

	public void clear() {
		pending.clear();
		pendingBytes = 0;
		revisions.clear();
	}
}
