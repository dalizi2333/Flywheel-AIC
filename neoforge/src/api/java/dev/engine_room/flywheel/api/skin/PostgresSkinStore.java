package dev.engine_room.flywheel.api.skin;

import java.io.IOException;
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

/** Single-owner JDBC session per game server. Only SkinRegistry's one in-flight page submits work. */
final class PostgresSkinStore implements AutoCloseable {
	private final ExecutorService worker = Executors.newSingleThreadExecutor(
			Thread.ofPlatform().daemon().name("Flywheel-AIC asset service").factory());
	private final String realm = SkinDatabase.realm();
	private Connection connection;
	private boolean initialized;

	@FunctionalInterface
	private interface Read<T> {
		T execute(Connection db) throws SQLException;
	}

	private <T> CompletableFuture<T> read(Read<T> read) {
		return CompletableFuture.supplyAsync(() -> {
			try {
				if (connection == null) connection = SkinDatabase.connect();
				if (!initialized && Boolean.parseBoolean(System.getenv("FW_PG_INIT"))) {
					SkinDatabase.initialize(connection);
					initialized = true;
				}
				return read.execute(connection);
			} catch (SQLException | IOException failure) {
				disconnect();
				throw new CompletionException(failure);
			}
		}, worker);
	}

	CompletableFuture<SkinRegistry.Row[]> lookup(SkinRegistry.Query query) {
		return read(db -> {
			try (var statement = db.prepareStatement("""
					SELECT ids.id, coalesce(b.revision,0), e.digest
					FROM unnest(?::uuid[]) AS ids(id)
					LEFT JOIN LATERAL (
					    SELECT revision,digest FROM fw_binding
					    WHERE realm=? AND subject=ids.id AND adapter=? AND target=? LIMIT 1
					) b ON true
					LEFT JOIN LATERAL (
					    SELECT digest FROM fw_entitlement
					    WHERE realm=? AND subject=ids.id AND digest=b.digest LIMIT 1
					) e ON true
					""")) {
				statement.setArray(1, db.createArrayOf("uuid", query.subjects().toArray()));
				statement.setString(2, realm);
				statement.setString(3, query.adapter());
				statement.setString(4, query.target());
				statement.setString(5, realm);
				var rows = new ArrayList<SkinRegistry.Row>();
				try (var result = statement.executeQuery()) {
					while (result.next()) rows.add(new SkinRegistry.Row(result.getObject(1, UUID.class),
							result.getLong(2), result.getString(3)));
				}
				return rows.toArray(SkinRegistry.Row[]::new);
			}
		});
	}

	CompletableFuture<Map<String, SkinAsset>> load(Map<String, UUID> items) {
		return read(db -> {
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
