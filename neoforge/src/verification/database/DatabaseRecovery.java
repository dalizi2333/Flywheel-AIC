package dev.engine_room.flywheel.impl;

import static dev.engine_room.flywheel.api.skin.SkinRegistry.Backend.*;

import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import dev.engine_room.flywheel.api.database.LocalAssetDatabase;
import dev.engine_room.flywheel.api.skin.SkinAsset;
import dev.engine_room.flywheel.api.skin.SkinDatabase;
import dev.engine_room.flywheel.api.skin.SkinRegistry;
import dev.engine_room.flywheel.api.skin.SkinRegistry.Target;

/** Runs as a separate process on the disposable TLS cluster, before either game starts. */
public final class DatabaseRecovery {
	private static final String ADAPTER = "test:item", TARGET = "test:local";
	private static final Target A = new Target(UUID.randomUUID(), TARGET), B = new Target(UUID.randomUUID(), TARGET);
	private static final String REALM = "probe_recovery";
	private static final SkinAsset CLOUD = fixture(1), LOCAL = fixture(2);
	private static final Path GAME = Path.of("recovery"), CONFIG = GAME.resolve("config");
	private static final LinkedBlockingQueue<String> WARNINGS = new LinkedBlockingQueue<>();

	public static void main(String[] args) throws Exception {
		if (!"localhost".equals(System.getenv("FW_PG_HOST")) || !"postgres".equals(System.getenv("FW_PG_USER"))
				|| !Files.isRegularFile(Path.of("../tls")) || !Files.isSameFile(Path.of(""), Path.of("../Server")))
			throw new AssertionError("Only the disposable loopback database is supported");
		try (var admin = SkinDatabase.connect(); var sql = admin.createStatement()) {
			try (var result = sql.executeQuery("SHOW data_directory")) {
				if (!result.next() || !Files.isSameFile(Path.of(result.getString(1)), Path.of("pgdata")))
					throw new AssertionError("Wrong database directory");
			}
			var secret = HexFormat.of().formatHex(SecureRandom.getSeed(24));
			sql.execute("CREATE ROLE probe_recovery NOLOGIN PASSWORD '" + secret + "'");
			sql.execute("GRANT CONNECT ON DATABASE postgres TO probe_recovery");
			sql.execute("GRANT USAGE ON SCHEMA public TO probe_recovery");
			sql.execute("GRANT SELECT ON fw_asset,fw_binding,fw_entitlement TO probe_recovery");
			seed(admin, A, CLOUD, false);
			Files.createDirectories(CONFIG);
			Files.writeString(CONFIG.resolve("flywheel-aic.toml"), """
					[database]
					enabled = true
					host = "localhost"
					port = %d
					database = "postgres"
					username = "probe_recovery"
					realm = "probe_recovery"
					rootCert = "pgdata/probe.crt"
					""".formatted(Integer.parseInt(System.getenv("FW_PG_PORT"))));
			var env = Map.of("FW_PG_PASSWORD", secret);
			try (var local = launch(env)) {
				if (local.startup().get().backend() != SQLITE_FALLBACK)
					throw new AssertionError("Expected authentication failure to select SQLite");
				String warning = WARNINGS.poll(3, TimeUnit.SECONDS);
				if (warning == null || !warning.contains("SQLSTATE 28000") || warning.contains(secret))
					throw new AssertionError("Missing or unsafe login warning");
				check(local, null, null);
				try (var db = LocalAssetDatabase.open(LocalAssetDatabase.file(GAME))) {
					seed(db, B, LOCAL, true);
				}
				sql.execute("ALTER ROLE probe_recovery LOGIN");
				// A fresh service with identical settings can now reach the server. The original
				// service must keep using its own grants, even after multiple successful queries.
				try (var restarted = launch(env)) {
					if (restarted.startup().get().backend() != POSTGRESQL)
						throw new AssertionError("Restart did not recover the remote service");
					check(restarted, CLOUD, null);
					check(local, null, LOCAL);
					sql.execute("REVOKE SELECT ON fw_binding FROM probe_recovery");
					expectFailure(restarted, "42501");
					sql.execute("GRANT SELECT ON fw_binding TO probe_recovery");
					check(restarted, CLOUD, null);
					// Drop only this test role's connection in the newly created loopback cluster.
					// Make the next login fail too, so a silent fallback cannot masquerade as recovery.
					sql.execute("ALTER ROLE probe_recovery NOLOGIN");
					try (var result = sql.executeQuery("""
							SELECT pg_terminate_backend(pid, 5000)
							FROM pg_stat_activity WHERE datname = current_database()
							    AND usename = 'probe_recovery' AND application_name = 'Flywheel-AIC'
							""")) {
						if (!result.next() || !result.getBoolean(1) || result.next())
							throw new AssertionError("Expected one temporary reader connection");
					}
					String disconnected = expectFailure(restarted, "57P01", "08006", "08003");
					expectFailure(restarted, "28000");
					check(local, null, LOCAL);
					sql.execute("ALTER ROLE probe_recovery LOGIN");
					check(restarted, CLOUD, null);
					check(local, null, LOCAL);
					System.out.println("DATABASE_RECONNECT_PASS disconnected=" + disconnected + " refused=28000 restored=postgres");
				}
			}
			if (!WARNINGS.isEmpty()) throw new AssertionError("Repeated startup warning");
			try (var db = LocalAssetDatabase.open(LocalAssetDatabase.file(GAME))) {
				only(db, LOCAL);
			}
			only(admin, CLOUD);
			System.out.println("DATABASE_RECOVERY_PASS denied=28000 fallback=sqlite locked=true restart=postgres runtime=42501 sync=none");
		}
	}

	private static SkinRegistry launch(Map<String, String> env) {
		return AssetDatabaseConfig.start(GAME, CONFIG, true, env, WARNINGS::add);
	}

	private static void only(Connection db, SkinAsset expected) throws Exception {
		try (var sql = db.prepareStatement("SELECT digest FROM fw_asset WHERE realm=?")) {
			sql.setString(1, REALM);
			try (var rows = sql.executeQuery()) {
				if (!rows.next() || !expected.digest().equals(rows.getString(1)) || rows.next())
					throw new AssertionError("Asset leaked between backends");
			}
		}
	}

	private static String expectFailure(SkinRegistry registry, String... states) throws Exception {
		try {
			registry.resolveTargets(ADAPTER, Map.of(A, "", B, "")).get(10, TimeUnit.SECONDS);
			throw new AssertionError("Unexpectedly served a page during a PostgreSQL failure");
		} catch (ExecutionException expected) {
			if (!(expected.getCause() instanceof SQLException sql) || sql.getSQLState() == null
					|| !Set.of(states).contains(sql.getSQLState())) throw expected;
			return sql.getSQLState();
		}
	}

	private static void check(SkinRegistry registry, SkinAsset a, SkinAsset b) throws Exception {
		var page = registry.resolveTargets(ADAPTER, Map.of(A, "", B, "")).get(10, TimeUnit.SECONDS);
		for (var target : new Target[]{A, B}) {
			var expected = target == A ? a : b;
			var row = page.get(target);
			if (expected == null ? row.asset() != null || row.digest() != null || row.revision() != 0
					: row.asset() == null || !expected.digest().equals(row.asset().digest()) || row.revision() != 1)
				throw new AssertionError("Unexpected grant on selected backend");
		}
	}

	private static void seed(Connection db, Target target, SkinAsset asset, boolean sqlite) throws SQLException {
		Object subject = sqlite ? target.subject().toString() : target.subject();
		insert(db, "INSERT INTO fw_asset VALUES (?,?,?)", REALM, asset.digest(), asset.encoded());
		insert(db, "INSERT INTO fw_entitlement VALUES (?,?,?)", REALM, subject, asset.digest());
		insert(db, "INSERT INTO fw_binding VALUES (?,?,?,?,1,?)", REALM, subject, ADAPTER, TARGET, asset.digest());
	}

	private static void insert(Connection db, String text, Object... fields) throws SQLException {
		try (var sql = db.prepareStatement(text)) {
			for (int i = 0; i < fields.length; ++i) sql.setObject(i + 1, fields[i]);
			if (sql.executeUpdate() != 1) throw new AssertionError("Probe setup failed");
		}
	}

	private static SkinAsset fixture(int color) {
		var data = ByteBuffer.allocate(5169);
		data.putInt(0x46575331).putInt(0xff000000 | color).position(5124);
		data.put((byte) 1).put((byte) 1).put((byte) 'a').putShort((short) 1);
		return SkinAsset.decode(data.array());
	}
}
