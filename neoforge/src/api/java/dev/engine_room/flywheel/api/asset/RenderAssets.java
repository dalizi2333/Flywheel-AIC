package dev.engine_room.flywheel.api.asset;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;

/**
 * Render-thread ownership of static uploads and their independently mutable instances.
 * Keys must include every layout variant and the owning trust domain. Use a separate pool
 * per connection or retire all instances on disconnect. There is no file or network path.
 * Factory callbacks are synchronous and never retained. Pass already prepared CPU data.
 */
public final class RenderAssets<K, G> {
	private final long budget;
	private final Consumer<G> destroy;
	private final Map<K, Asset> uploads = new HashMap<>();
	private final Set<Instance<?>> live = new LinkedHashSet<>();
	private long bytes;
	private long epoch;
	private Thread owner;
	private boolean mutating;

	public RenderAssets(long budget, Consumer<G> destroy) {
		if (budget <= 0) throw new IllegalArgumentException("Invalid render residency budget");
		this.budget = budget;
		this.destroy = Objects.requireNonNull(destroy);
	}

	public long bytes() { return bytes; }
	public int uploads() { return uploads.size(); }
	public int instances() { return live.size(); }
	public long epoch() { return epoch; }

	/** Borrow metadata between calls on the render thread. Use an instance for actual draws. */
	public @Nullable G find(K key) {
		checkThread();
		var slot = uploads.get(key);
		return slot == null ? null : slot.gpu;
	}

	public boolean fits(long size) {
		return size >= 0 && size <= budget - bytes;
	}

	/** For items whose per-draw transforms are supplied by the host. */
	public @Nullable Instance<Void> acquire(K key, long size, Supplier<G> upload) {
		return acquire(key, size, upload, 0, ignored -> null, ignored -> {});
	}

	/**
	 * Upload at most once per live key. Null means the budget is full or the adapter declined
	 * this layout. Failure to allocate an instance leaves all previous instances intact.
	 */
	public <S> @Nullable Instance<S> acquire(K key, long size, Supplier<G> upload,
			long instanceBytes, Function<G, S> create, Consumer<S> release) {
		checkThread();
		Objects.requireNonNull(key);
		Objects.requireNonNull(release);
		if (size < 0 || instanceBytes < 0) throw new IllegalArgumentException("Negative render allocation");
		var slot = uploads.get(key);
		if (slot != null && size != slot.bytes) throw new IllegalArgumentException("Conflicting asset size for a live key");
		boolean first = slot == null;
		if (!fits(instanceBytes) || first && size > budget - bytes - instanceBytes) return null;
		mutating = true;
		try {
			if (first) {
				G gpu = upload.get();
				if (gpu == null) return null;
				slot = new Asset(key, gpu, size);
			}
			S state;
			try {
				state = create.apply(slot.gpu);
			} catch (RuntimeException | Error failure) {
				if (first) {
					try {
						destroy.accept(slot.gpu);
					} catch (RuntimeException | Error cleanup) {
						failure.addSuppressed(cleanup);
					}
				}
				throw failure;
			}
			var instance = new Instance<>(slot, state, instanceBytes, release, first);
			if (first) {
				uploads.put(key, slot);
				bytes += size;
			}
			slot.users++;
			live.add(instance);
			bytes += instanceBytes;
			return instance;
		} finally {
			mutating = false;
		}
	}

	/** Attach another pose to a currently resident upload. Never calls the upload path. */
	public <S> @Nullable Instance<S> share(K key, long instanceBytes, Function<G, S> create, Consumer<S> release) {
		checkThread();
		var slot = uploads.get(key);
		return slot == null ? null : acquire(key, slot.bytes, () -> null, instanceBytes, create, release);
	}

	/**
	 * Invalidate all old handles. With a valid context release objects normally, otherwise
	 * forget dead GL names without deleting possible replacements in the new context.
	 * On return the host can queue reconstruction from its still-authorized source handles.
	 */
	public void invalidate(boolean contextLost) {
		checkThread();
		epoch++;
		RuntimeException error = null;
		for (var handle : List.copyOf(live)) {
			try {
				handle.retire(contextLost);
			} catch (RuntimeException failure) {
				if (error == null) error = failure;
				else error.addSuppressed(failure);
			}
		}
		if (error != null) throw error;
	}

	private void checkThread() {
		if (owner == null) owner = Thread.currentThread();
		if (Thread.currentThread() != owner) throw new IllegalStateException("Wrong render thread");
		if (mutating) throw new IllegalStateException("Reentrant render asset mutation");
	}

	public final class Asset {
		private K key;
		private G gpu;
		private final long bytes;
		private int users;

		public int references() { return users; }
		public long bytes() { return bytes; }
		public G gpu() {
			if (users == 0 || Thread.currentThread() != owner)
				throw new IllegalStateException("Retired or off-thread render asset");
			return gpu;
		}

		private Asset(K key, G gpu, long bytes) {
			this.key = key;
			this.gpu = gpu;
			this.bytes = bytes;
		}
	}

	/** Closing twice is harmless. A closed handle retains neither the key nor any upload or state. */
	public final class Instance<S> implements AutoCloseable {
		private Asset slot;
		private S state;
		private Consumer<S> release;
		private final long size;
		private final boolean first;

		private Instance(Asset slot, S state, long size, Consumer<S> release, boolean first) {
			this.slot = slot;
			this.state = state;
			this.size = size;
			this.release = release;
			this.first = first;
		}

		public boolean live() { return slot != null; }

		public Asset asset() {
			requireLive();
			return slot;
		}

		public boolean uploaded() { return first; }

		public G gpu() {
			requireLive();
			return slot.gpu;
		}

		public S state() {
			requireLive();
			return state;
		}

		private void requireLive() {
			if (slot == null || Thread.currentThread() != owner)
				throw new IllegalStateException("Retired or off-thread render instance");
		}

		@Override
		public void close() {
			retire(false);
		}

		private void retire(boolean contextLost) {
			if (slot == null) return;
			checkThread();
			mutating = true;
			var old = slot;
			var oldState = state;
			var disposer = release;
			slot = null;
			state = null;
			release = null;
			live.remove(this);
			bytes -= size;
			boolean last = --old.users == 0;
			if (last) {
				uploads.remove(old.key);
				bytes -= old.bytes;
			}
			try {
				if (!contextLost) {
					try {
						disposer.accept(oldState);
					} finally {
						if (last) destroy.accept(old.gpu);
					}
				}
			} finally {
				if (last) {
					old.gpu = null;
					old.key = null;
				}
				mutating = false;
			}
		}
	}
}
