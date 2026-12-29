package dev.engine_room.flywheel.api.skin;

import java.io.IOException;
import java.nio.file.Path;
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

/** Single-owner JDBC session per game server. Only SkinRegistry's one in-flight page submits work. */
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
			return new Startup(reason == null ? Backend.SQLITE : Backend.SQLITE_FALLBACK, reason);
		} catch (SQLException | IOException | RuntimeException | LinkageError failed) {
			disconnect();
			throw new CompletionException(failed);
		}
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

	CompletableFuture<SkinRegistry.Row[]> lookup(SkinRegistry.Query query) {
		return read(db -> {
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

	CompletableFuture<Map<String, SkinAsset>> load(Map<String, UUID> items) {
		return read(db -> {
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
		});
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
