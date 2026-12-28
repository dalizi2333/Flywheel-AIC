package dev.engine_room.flywheel.api.skin;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;

/** Single-owner inbox. Only outstanding work spends capacity. Version history lasts until disconnect. */
public final class RevisionQueue<K, V> {
	public enum Result { ACCEPTED, STALE, FULL }

	private static final class Charge {
		final Object payload;
		final long bytes;
		int users;

		Charge(Object payload, long bytes) {
			this.payload = payload;
			this.bytes = bytes;
		}
	}

	private record Entry<V>(V value, Charge charge) {}

	private final Map<K, Long> revisions = new HashMap<>();
	private final LinkedHashMap<K, Entry<V>> pending = new LinkedHashMap<>();
	private final Function<V, ?> payload;
	private final Map<Object, Charge> owners = new IdentityHashMap<>();
	private final int capacity;
	private final long byteLimit;
	private long pendingBytes;

	public RevisionQueue(int capacity) {
		this(capacity, Long.MAX_VALUE);
	}

	public RevisionQueue(int capacity, long byteLimit) {
		this(capacity, byteLimit, value -> null);
	}

	/** Non-null payloads are immutable. Count their bytes once by object identity while queued. */
	RevisionQueue(int capacity, long byteLimit, Function<V, ?> payload) {
		if (capacity < 1 || byteLimit < 1) throw new IllegalArgumentException();
		this.payload = payload;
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
		if (old == null && pending.size() >= capacity) return Result.FULL;
		var shared = payload.apply(value);
		var charge = owners.get(shared);
		if (charge == null) charge = new Charge(shared, bytes);
		else if (charge.bytes != bytes) throw new IllegalArgumentException("Shared payload size changed");

		if (old == null || old.charge() != charge) {
			long credit = old != null && old.charge().users == 1 ? old.charge().bytes : 0;
			long cost = charge.users == 0 ? bytes : 0;
			if (cost > byteLimit - pendingBytes + credit) return Result.FULL;
			if (old != null) release(old.charge());
			if (charge.users++ == 0) {
				pendingBytes += bytes;
				if (shared != null) owners.put(shared, charge);
			}
		}
		revisions.put(key, revision);
		pending.put(key, new Entry<>(value, charge));
		return Result.ACCEPTED;
	}

	private void release(Charge charge) {
		if (--charge.users != 0) return;
		pendingBytes -= charge.bytes;
		if (charge.payload != null) owners.remove(charge.payload);
	}

	/** Withdraw pending work even at capacity. The owner releases any live binding at the next safe boundary. */
	public boolean cancel(K key, long revision) {
		if (revision <= revisions.getOrDefault(key, 0L)) return false;
		revisions.put(key, revision);
		var old = pending.remove(key);
		if (old != null) release(old.charge());
		return true;
	}

	public void drain(int budget, Consumer<V> apply) {
		while (budget-- > 0 && !pending.isEmpty()) {
			var entry = pending.pollFirstEntry().getValue();
			release(entry.charge());
			apply.accept(entry.value());
		}
	}

	/** Guard asynchronous adapter completions even after the delivered value has left the FIFO. */
	boolean current(K key, long revision) {
		return revision > 0 && revisions.getOrDefault(key, 0L) == revision;
	}

	public void clear() {
		pending.clear();
		owners.clear();
		pendingBytes = 0;
		revisions.clear();
	}
}
