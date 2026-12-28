package dev.engine_room.flywheel.api.skin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

import org.jetbrains.annotations.Nullable;

/** One bounded page at a time on the embedded PostgreSQL worker. */
public final class SkinRegistry implements AutoCloseable {
	public static final int PAGE = 128;
	private final PostgresSkinStore store = new PostgresSkinStore();
	private final AtomicBoolean busy = new AtomicBoolean();
	private final LinkedHashMap<String, SkinAsset> cache = new LinkedHashMap<>(64, 0.75f, true);
	private int cursor;

	record Query(List<UUID> subjects, String adapter, String target) {}
	record Row(UUID subject, long revision, @Nullable String digest) {}

	/** A null digest clears the binding. A non-null digest without an asset is pending. */
	public record Resolved(UUID subject, long revision, @Nullable String digest, @Nullable SkinAsset asset) {}

	public static SkinRegistry postgres() {
		return new SkinRegistry();
	}

	private SkinRegistry() {}

	/** Keys of the map are persistent subjects, values are the digests already installed, or empty. */
	public CompletableFuture<List<Resolved>> resolve(String adapter, String target, Map<UUID, String> installed) {
		var snapshot = Map.copyOf(installed);
		if (snapshot.isEmpty() || snapshot.size() > PAGE) throw new IllegalArgumentException("Invalid page size");
		if (!busy.compareAndSet(false, true)) return CompletableFuture.failedFuture(new IllegalStateException("Registry busy"));
		var query = new Query(List.copyOf(snapshot.keySet()), adapter, target);
		try {
			return lookup(query, snapshot).thenCompose(rows -> populate(query, rows, snapshot))
					.whenComplete((ignored, failure) -> busy.set(false)).copy();
		} catch (RuntimeException failure) {
			busy.set(false);
			return CompletableFuture.failedFuture(failure);
		}
	}

	private CompletableFuture<Row[]> lookup(Query query, Map<UUID, String> snapshot) {
		return store.lookup(query).thenApply(rows -> {
			var unseen = new HashSet<>(snapshot.keySet());
			for (var row : rows) {
				if (!unseen.remove(row.subject) || row.revision < 0 ||
						row.digest != null && (row.revision == 0 || !row.digest.matches("[0-9a-f]{64}")))
					throw new IllegalArgumentException("Invalid registry reply");
			}
			if (!unseen.isEmpty()) throw new IllegalArgumentException("Incomplete registry page");
			return rows;
		});
	}

	private CompletableFuture<List<Resolved>> populate(Query query, Row[] rows, Map<UUID, String> snapshot) {
		// All cache mutations occur in the single page pipeline, never on HTTP callbacks in parallel.
		var ready = new HashMap<String, SkinAsset>();
		var missing = new LinkedHashMap<String, UUID>();
		for (var row : rows) {
			if (row.digest == null || row.digest.equals(snapshot.get(row.subject))) continue;
			var hit = cache.get(row.digest);
			if (hit != null) ready.put(row.digest, hit);
			else missing.putIfAbsent(row.digest, row.subject);
		}
		if (missing.isEmpty()) return CompletableFuture.completedFuture(result(rows, ready));
		var candidates = new ArrayList<>(missing.keySet());
		var selected = new LinkedHashMap<String, UUID>();
		for (int i = 0; i < Math.min(4, candidates.size()); i++) {
			String digest = candidates.get(Math.floorMod(cursor++, candidates.size()));
			selected.put(digest, missing.get(digest));
		}
		// The data query rechecks grants. Resolve again before publishing after a slow download.
		return store.load(selected).thenCompose(loaded -> lookup(query, snapshot).thenApply(current -> {
			loaded.forEach((digest, asset) -> {
				ready.put(digest, asset);
				cache.put(digest, asset);
				if (cache.size() > 32) cache.pollFirstEntry();
			});
			return result(current, ready);
		}));
	}

	private static List<Resolved> result(Row[] rows, Map<String, SkinAsset> ready) {
		var result = new ArrayList<Resolved>(rows.length);
		for (Row row : rows) result.add(new Resolved(row.subject, row.revision, row.digest, ready.get(row.digest)));
		return List.copyOf(result);
	}

	@Override
	public void close() {
		store.close();
	}
}
