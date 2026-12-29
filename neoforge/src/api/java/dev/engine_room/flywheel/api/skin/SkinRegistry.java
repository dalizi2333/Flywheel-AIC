package dev.engine_room.flywheel.api.skin;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

import org.jetbrains.annotations.Nullable;

import dev.engine_room.flywheel.api.database.PackIndex;

/** One bounded page at a time on the game's single JDBC worker. */
public final class SkinRegistry implements AutoCloseable {
	public static final int PAGE = 128;
	private static final Pattern DIGEST = Pattern.compile("[0-9a-f]{64}");
	private final JdbcSkinStore store;
	private final AtomicBoolean busy = new AtomicBoolean();
	private final LinkedHashMap<String, SkinAsset> cache = new LinkedHashMap<>(64, 0.75f, true);
	private int cursor;

	/** One independently authorized display on a persistent subject. */
	public record Target(UUID subject, String target) {}

	record Query(List<Target> keys, String adapter, Map<Target, String> installed, Map<Target, SkinChoices.Option> options) {
		@Nullable String previous(Target key) {
			String digest = installed.get(key);
			if (!AvatarTarget.ADAPTER.equals(adapter) || digest.isEmpty() || !DIGEST.matcher(digest).matches()) return null;
			var player = AvatarTarget.player(key.target());
			return player != null && !player.equals(key.subject()) ? digest : null;
		}
	}
	record Row(Target key, long revision, @Nullable String digest, @Nullable String previousDigest) {}

	/**
	 * A null digest clears the binding. A non-null digest without an asset is pending.
	 * A previous digest confirms an independent grant for the old remote avatar in the same SQL snapshot.
	 */
	public record Resolved(UUID subject, long revision, @Nullable String digest, @Nullable SkinAsset asset,
			@Nullable String previousDigest) {
		public Resolved(UUID subject, long revision, @Nullable String digest, @Nullable SkinAsset asset) {
			this(subject, revision, digest, asset, null);
		}
	}

	public enum Backend { SQLITE, POSTGRESQL, SQLITE_FALLBACK }

	/** Only a SQL state or exception type is exposed. Never return credentials or a connection URL. */
	public record Startup(Backend backend, @Nullable String reason) {}

	/** Explicit PostgreSQL tool connection. No SQLite fallback on writer/benchmark failures. */
	public static SkinRegistry postgres() {
		return new SkinRegistry(new JdbcSkinStore());
	}

	/** Try the external database once at startup, or use local storage directly if remote is null. */
	public static SkinRegistry open(Path local, String realm, @Nullable SkinDatabase.Postgres remote, boolean initialize) {
		return new SkinRegistry(new JdbcSkinStore(local, realm, remote, initialize, null));
	}

	/** The external settings could not be parsed. Do not expose configuration text in startup diagnostics. */
	public static SkinRegistry invalidConfigurationFallback(Path local, String realm) {
		return new SkinRegistry(new JdbcSkinStore(local, realm, null, false, "Invalid database configuration"));
	}

	public CompletableFuture<Startup> startup() {
		return store.startup.copy();
	}

	/** Opaque local cache generation for the selected authority. Never use as an authorization token. */
	public CompletableFuture<String> productGeneration() {
		return startup().thenApply(started -> store.generation());
	}

	/** Publish a complete set of server-local products. Authentication and final grant rechecks stay in SQL. */
	public void products(PackIndex index, PackIndex.Snapshot snapshot) {
		store.products = new ServerProducts(index, snapshot);
	}

	/** Number of bodies read by digest from local compilation after a SQL grant, excluding memory hits. */
	public long productLoads() {
		return store.productLoads;
	}

	private SkinRegistry(JdbcSkinStore store) {
		this.store = store;
	}

	/** Keys of the map are persistent subjects, values are the digests already installed, or empty. */
	public CompletableFuture<List<Resolved>> resolve(String adapter, String target, Map<UUID, String> installed) {
		var targets = new LinkedHashMap<Target, String>();
		installed.forEach((subject, digest) -> targets.put(new Target(subject, target), digest));
		return resolveTargets(adapter, targets).thenApply(page -> List.copyOf(page.values()));
	}

	/** Resolve different targets in a single SQL page, including multiple items owned by one player. */
	public CompletableFuture<Map<Target, Resolved>> resolveTargets(String adapter, Map<Target, String> installed) {
		return resolveTargets(adapter, installed, Map.of());
	}

	/** Read metadata only. Issue on user interaction, not once per frame. */
	public CompletableFuture<SkinChoices.Menu> choices(String adapter, Target target, @Nullable String content) {
		return store.choices(adapter, target, content);
	}

	public CompletableFuture<Map<Target, Resolved>> resolveTargets(String adapter, Map<Target, String> installed,
			Map<Target, SkinChoices.Option> choices) {
		var snapshot = Map.copyOf(installed);
		var options = Map.copyOf(choices);
		if (!snapshot.keySet().containsAll(options.keySet())) throw new IllegalArgumentException("Foreign option");
		if (snapshot.isEmpty() || snapshot.size() > PAGE) throw new IllegalArgumentException("Invalid page size");
		if (!busy.compareAndSet(false, true)) return CompletableFuture.failedFuture(new IllegalStateException("Registry busy"));
		var query = new Query(List.copyOf(snapshot.keySet()), adapter, snapshot, options);
		try {
			return lookup(query, snapshot).thenCompose(rows -> populate(query, rows, snapshot))
					.whenComplete((ignored, failure) -> busy.set(false)).copy();
		} catch (RuntimeException failure) {
			busy.set(false);
			return CompletableFuture.failedFuture(failure);
		}
	}

	private CompletableFuture<Row[]> lookup(Query query, Map<Target, String> snapshot) {
		return store.lookup(query).thenApply(rows -> {
			var unseen = new HashSet<>(snapshot.keySet());
			for (var row : rows) {
				if (!unseen.remove(row.key) || row.revision < 0 ||
						row.digest != null && (row.revision == 0 || !DIGEST.matcher(row.digest).matches()) ||
						row.previousDigest != null && (row.digest == null || row.previousDigest.equals(row.digest)
								|| !row.previousDigest.equals(query.previous(row.key))))
					throw new IllegalArgumentException("Invalid registry reply");
			}
			if (!unseen.isEmpty()) throw new IllegalArgumentException("Incomplete registry page");
			return rows;
		});
	}

	private CompletableFuture<Map<Target, Resolved>> populate(Query query, Row[] rows, Map<Target, String> snapshot) {
		// Only the single in-flight page can mutate this registry's cache.
		var ready = new HashMap<String, SkinAsset>();
		var missing = new LinkedHashMap<String, UUID>();
		for (var row : rows) {
			if (row.digest == null || row.digest.equals(snapshot.get(row.key))) continue;
			var hit = cache.get(row.digest);
			if (hit != null) ready.put(row.digest, hit);
			else missing.putIfAbsent(row.digest, row.key.subject);
		}
		if (missing.isEmpty()) return CompletableFuture.completedFuture(result(rows, ready));
		var candidates = new ArrayList<>(missing.keySet());
		var selected = new LinkedHashMap<String, UUID>();
		for (int i = 0; i < Math.min(4, candidates.size()); i++) {
			String digest = candidates.get(Math.floorMod(cursor++, candidates.size()));
			selected.put(digest, missing.get(digest));
		}
		// Recheck every grant after any slow load, including authorized server-local index hits.
		return store.load(selected).thenCompose(loaded -> lookup(query, snapshot).thenApply(current -> {
			loaded.forEach((digest, asset) -> {
				ready.put(digest, asset);
				cache.put(digest, asset);
				if (cache.size() > 32) cache.pollFirstEntry();
			});
			return result(current, ready);
		}));
	}

	private static Map<Target, Resolved> result(Row[] rows, Map<String, SkinAsset> ready) {
		var result = new LinkedHashMap<Target, Resolved>();
		for (Row row : rows) result.put(row.key,
				new Resolved(row.key.subject, row.revision, row.digest, ready.get(row.digest), row.previousDigest));
		return java.util.Collections.unmodifiableMap(result);
	}

	@Override
	public void close() {
		store.close();
	}
}
