package dev.engine_room.flywheel.api.skin;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.jetbrains.annotations.Nullable;

import dev.engine_room.flywheel.api.database.LocalAssetDatabase;
import dev.engine_room.flywheel.api.skin.SkinRegistry.Backend;
import dev.engine_room.flywheel.api.skin.SkinRegistry.Startup;

/** Single-owner JDBC session per game server. One in-flight resolution page plus bounded interactive menu queries. */
final class JdbcSkinStore implements AutoCloseable {
	private final ExecutorService worker = Executors.newSingleThreadExecutor(
			Thread.ofPlatform().daemon().name("Flywheel-AIC asset service").factory());
	private final String realm;
	private final @Nullable Path local;
	private final boolean initialize;
	final CompletableFuture<Startup> startup;
	private @Nullable SkinDatabase.Postgres remote;
	private Connection connection;
	private boolean initialized;
	private String generation = UUID.randomUUID().toString();
	volatile @Nullable ServerProducts products;
	volatile long productLoads;

	// Explicit operator/benchmark mode remains PostgreSQL-only and lazy.
	JdbcSkinStore() {
		realm = SkinDatabase.realm();
		local = null;
		initialize = Boolean.parseBoolean(System.getenv("FW_PG_INIT"));
		startup = CompletableFuture.completedFuture(new Startup(Backend.POSTGRESQL, null));
	}

	JdbcSkinStore(Path local, String realm, @Nullable SkinDatabase.Postgres remote, boolean initialize,
			@Nullable String configError) {
		if (!realm.matches("[a-z0-9_.-]{1,64}")) throw new IllegalArgumentException("Invalid asset realm");
		this.realm = realm;
		this.local = java.util.Objects.requireNonNull(local);
		this.remote = remote;
		this.initialize = initialize;
		// This is the first job on the same FIFO worker that services all pages. Only this
		// job may switch backend. Runtime reconnects cannot silently fork the database.
		startup = CompletableFuture.supplyAsync(() -> start(configError), worker);
	}

	private Startup start(@Nullable String reason) {
		if (remote != null) {
			try {
				open();
				SkinDatabase.checkReader(connection);
				identifyLibrary();
				return new Startup(Backend.POSTGRESQL, null);
			} catch (SQLException | IOException | RuntimeException | LinkageError failed) {
				disconnect();
				remote = null;
				reason = failed instanceof SQLException sql && sql.getSQLState() != null
						? "SQLSTATE " + sql.getSQLState() : failed.getClass().getSimpleName();
			}
		}
		try {
			open();
			identifyLibrary();
			return new Startup(reason == null ? Backend.SQLITE : Backend.SQLITE_FALLBACK, reason);
		} catch (SQLException | IOException | RuntimeException | LinkageError failed) {
			disconnect();
			throw new CompletionException(failed);
		}
	}

	// A replacement of the authority library invalidates rebuildable products. A restricted cloud
	// role may hide pg_database. Recompile on its next boot instead of failing database startup.
	private void identifyLibrary() {
		try {
			String identity;
			if (sqlite()) {
				// NTFS may reuse a creation timestamp after a rename. Store identity in the
				// authority itself, never in a sidecar that can outlive a replacement database.
				try (var sql = connection.createStatement()) {
					sql.execute("""
							CREATE TABLE IF NOT EXISTS fw_library (
								singleton INTEGER PRIMARY KEY CHECK (singleton=1), id TEXT NOT NULL
							) STRICT
							""");
					sql.execute("INSERT OR IGNORE INTO fw_library VALUES (1, lower(hex(randomblob(16))))");
					try (var row = sql.executeQuery("SELECT id FROM fw_library WHERE singleton=1")) {
						if (!row.next() || !row.getString(1).matches("[0-9a-f]{32}")) return;
						identity = "sqlite/" + row.getString(1);
					}
				}
			} else {
				try (var sql = connection.createStatement(); var row = sql.executeQuery("""
						SELECT oid, 'fw_asset'::regclass::oid FROM pg_catalog.pg_database WHERE datname=current_database()
						""")) {
					if (!row.next()) return;
					identity = connection.getMetaData().getURL() + "/" + row.getLong(1) + "/" + row.getLong(2);
				}
			}
			generation = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
					.digest((realm + "/" + identity).getBytes(StandardCharsets.UTF_8)));
		} catch (SQLException | NoSuchAlgorithmException | RuntimeException unavailable) {
			// Leave the one-run token in place. Do not log database URLs.
		}
	}

	String generation() {
		return generation;
	}

	private boolean sqlite() {
		return local != null && remote == null;
	}

	private void open() throws SQLException, IOException {
		if (connection != null) return;
		if (sqlite()) {
			connection = LocalAssetDatabase.open(local);
		} else {
			connection = remote != null ? remote.connect() : SkinDatabase.connect();
			if (!initialized && initialize) {
				SkinDatabase.initialize(connection);
				initialized = true;
			}
		}
	}

	@FunctionalInterface
	private interface Read<T> {
		T execute(Connection db) throws SQLException;
	}

	private <T> CompletableFuture<T> read(Read<T> read) {
		return CompletableFuture.supplyAsync(() -> {
			try {
				open();
				return read.execute(connection);
			} catch (SQLException | IOException failure) {
				disconnect();
				throw new CompletionException(failure);
			}
		}, worker);
	}

	CompletableFuture<SkinChoices.Menu> choices(String adapter, SkinRegistry.Target target, @Nullable String content) {
		return read(db -> SkinChoices.list(db, sqlite(), realm, adapter, target, content));
	}

	CompletableFuture<SkinRegistry.Row[]> lookup(SkinRegistry.Query query) {
		return read(db -> {
			if (!query.options().isEmpty()) return SkinChoices.lookup(db, sqlite(), realm, query);
			if (sqlite()) return SqliteSkinQueries.lookup(db, realm, query);
			try (var statement = db.prepareStatement("""
					SELECT ids.id, ids.target, coalesce(b.revision,0), e.digest,
					    CASE WHEN e.digest <> ids.previous_digest THEN (
					        SELECT prior.digest FROM fw_entitlement prior
					        WHERE prior.realm=e.realm AND prior.subject=ids.id AND prior.digest=ids.previous_digest
					    ) END
					FROM unnest(?::uuid[], ?::text[], ?::text[]) AS ids(id,target,previous_digest)
					LEFT JOIN LATERAL (
					    SELECT revision,digest FROM fw_binding
					    WHERE realm=? AND subject=ids.id AND adapter=? AND target=ids.target LIMIT 1
					) b ON true
					LEFT JOIN LATERAL (
					    SELECT realm,digest FROM fw_entitlement
					    WHERE realm=? AND subject=ids.id AND digest=b.digest LIMIT 1
					) e ON true
					""")) {
				statement.setArray(1, db.createArrayOf("uuid", query.keys().stream().map(SkinRegistry.Target::subject).toArray()));
				statement.setArray(2, db.createArrayOf("text", query.keys().stream().map(SkinRegistry.Target::target).toArray()));
				statement.setArray(3, db.createArrayOf("text", query.keys().stream().map(query::previous).toArray()));
				statement.setString(4, realm);
				statement.setString(5, query.adapter());
				statement.setString(6, realm);
				var rows = new ArrayList<SkinRegistry.Row>();
				try (var result = statement.executeQuery()) {
					while (result.next()) {
						var key = new SkinRegistry.Target(result.getObject(1, UUID.class), result.getString(2));
						rows.add(new SkinRegistry.Row(key, result.getLong(3), result.getString(4), result.getString(5)));
					}
				}
				return rows.toArray(SkinRegistry.Row[]::new);
			}
		});
	}

	CompletableFuture<Map<String, SkinAsset>> load(Map<String, UUID> requested) {
		return read(db -> {
			var snapshot = products;
			var loaded = snapshot == null ? Map.<String, SkinAsset>of() : snapshot.load(requested.keySet());
			if (loaded.isEmpty()) return loadArchived(db, requested);
			productLoads += loaded.size();
			if (loaded.size() == requested.size()) return loaded;
			var rest = new HashMap<>(requested);
			loaded.keySet().forEach(rest::remove);
			var result = new HashMap<>(loaded);
			result.putAll(loadArchived(db, rest));
			return result;
		});
	}

	private Map<String, SkinAsset> loadArchived(Connection db, Map<String, UUID> items) throws SQLException {
		if (sqlite()) return SqliteSkinQueries.load(db, realm, items);
		try (var statement = db.prepareStatement("""
				SELECT a.digest, a.body FROM unnest(?::text[], ?::uuid[]) AS wanted(hash,id)
				JOIN fw_entitlement e ON e.realm=? AND e.subject=wanted.id AND e.digest=wanted.hash
				JOIN fw_asset a ON a.realm=e.realm AND a.digest=e.digest
				WHERE octet_length(a.body) <= ? AND EXISTS (
				    SELECT 1 FROM fw_binding b WHERE b.realm=e.realm AND b.subject=e.subject AND b.digest=e.digest
				)
				""")) {
			statement.setArray(1, db.createArrayOf("text", items.keySet().toArray()));
			statement.setArray(2, db.createArrayOf("uuid", items.values().toArray()));
			statement.setString(3, realm);
			statement.setInt(4, SkinAsset.MAX_BYTES);
			var assets = new HashMap<String, SkinAsset>();
			try (var result = statement.executeQuery()) {
				while (result.next()) {
					String digest = result.getString(1);
					assets.put(digest, SkinAsset.verified(result.getBytes(2), digest));
				}
			}
			return assets;
		}
	}

	private void disconnect() {
		if (connection == null) return;
		try {
			connection.close();
		} catch (SQLException ignored) {
			// Discard the failed connection. The next page opens a fresh session.
		}
		connection = null;
	}

	@Override
	public void close() {
		worker.execute(this::disconnect);
		worker.shutdown();
	}
}
