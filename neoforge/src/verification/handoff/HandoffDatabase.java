package dev.engine_room.flywheel.api.skin;

import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/** Disposable loopback fixture. The game-side reader process never gets either writer password. */
public final class HandoffDatabase {
	private static final String ADAPTER = "handoff:display";
	private static final UUID A = new UUID(0, 1), B = new UUID(0, 2);
	private static final SkinAsset MODEL = fixture();

	private static SkinAsset fixture() {
		// Synthetic FWS1, one quad. No game resources, user models or files required.
		var data = ByteBuffer.allocate(5124 + 45);
		data.putInt(0x46575331).position(5124);
		data.put((byte) 1).put((byte) 1).put((byte) 'a').putShort((short) 1);
		return SkinAsset.decode(data.array());
	}

	public static void main(String[] args) throws Exception {
		if (!"127.0.0.1".equals(System.getenv("FW_PG_HOST")) || !"postgres".equals(System.getenv("FW_PG_DATABASE")))
			throw new AssertionError("Requires isolated loopback PostgreSQL");
		String realm = SkinDatabase.realm();
		var target = "flywheel:instance/" + UUID.fromString(args[1]);
		try (var db = SkinDatabase.connect()) {
			switch (args[0]) {
				case "init" -> initialize(db);
				case "seed" -> {
					for (String group : new String[]{"handoff_source", "handoff_destination"}) {
						update(db, "INSERT INTO fw_asset VALUES (?,?,?)", group, MODEL.digest(), MODEL.encoded());
						for (var viewer : new UUID[]{A, B})
							update(db, "INSERT INTO fw_binding VALUES (?,?,?,?,1,?)", group, viewer, ADAPTER, target, MODEL.digest());
					}
					update(db, "INSERT INTO fw_entitlement VALUES (?,?,?)", "handoff_source", A, MODEL.digest());
				}
				case "grant" -> update(db, "INSERT INTO fw_entitlement VALUES (?,?,?)", realm, B, MODEL.digest());
				case "revoke" -> update(db, "DELETE FROM fw_entitlement WHERE realm=? AND subject=? AND digest=?", realm, B, MODEL.digest());
				case "read" -> {
					checkReadOnly(db);
					try (var registry = SkinRegistry.postgres()) {
						boolean source = realm.equals("handoff_source");
						for (int phase = 0; phase < (source ? 1 : 4); phase++) {
							if (phase > 0 && System.in.read() != '1') throw new AssertionError("Missing writer barrier");
							verify(registry, target, source, phase);
							String allowed = source ? "A" : phase == 1 || phase == 3 ? "B" : "none";
							System.out.println("ITEM_HANDOFF_DB_PASS realm=" + realm + " phase=" + phase + " allowed=" + allowed);
						}
					}
				}
				default -> throw new IllegalArgumentException("Unknown action");
			}
		}
	}

	private static void initialize(Connection db) throws Exception {
		try (var sql = db.createStatement()) {
			try (var result = sql.executeQuery("SHOW data_directory")) {
				if (!result.next() || !Files.isSameFile(Path.of(result.getString(1)), Path.of("data")))
					throw new AssertionError("Incorrect temporary cluster");
			}
			SkinDatabase.initialize(db);
			for (String role : new String[]{"reader", "writer"}) {
				String password = System.getenv("HANDOFF_" + role.toUpperCase(java.util.Locale.ROOT));
				if (!password.matches("[0-9a-fA-F]{48}")) throw new AssertionError("Expected disposable password");
				sql.execute("CREATE ROLE handoff_" + role + " LOGIN PASSWORD '" + password + "'");
			}
			sql.execute("REVOKE ALL ON DATABASE postgres FROM PUBLIC");
			sql.execute("GRANT CONNECT ON DATABASE postgres TO handoff_reader, handoff_writer");
			sql.execute("REVOKE ALL ON SCHEMA public FROM PUBLIC");
			sql.execute("GRANT USAGE ON SCHEMA public TO handoff_reader, handoff_writer");
			sql.execute("GRANT SELECT ON fw_asset, fw_binding, fw_entitlement TO handoff_reader");
			sql.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON fw_asset, fw_binding, fw_entitlement TO handoff_writer");
		}
	}

	private static void checkReadOnly(Connection db) throws SQLException {
		try (var sql = db.createStatement()) {
			try (var result = sql.executeQuery("SELECT current_user")) {
				if (!result.next() || !"handoff_reader".equals(result.getString(1))) throw new AssertionError("Wrong role");
			}
			for (String table : new String[]{"fw_asset", "fw_binding", "fw_entitlement"}) {
				for (String write : new String[]{"INSERT INTO " + table + " SELECT * FROM " + table,
						"UPDATE " + table + " SET realm=realm", "DELETE FROM " + table}) {
					try {
						sql.executeUpdate(write + " WHERE false");
						throw new AssertionError("Unexpected write permission for " + write);
					} catch (SQLException denied) {
						if (!"42501".equals(denied.getSQLState())) throw denied;
					}
				}
			}
		}
	}

	private static void update(Connection db, String sql, Object... values) throws SQLException {
		try (var statement = db.prepareStatement(sql)) {
			for (int i = 0; i < values.length; i++) statement.setObject(i + 1, values[i]);
			if (statement.executeUpdate() != 1) throw new AssertionError("Expected a single authorization change");
		}
	}

	private static void verify(SkinRegistry registry, String target, boolean source, int phase) throws Exception {
		var first = new SkinRegistry.Target(A, target);
		var second = new SkinRegistry.Target(B, target);
		var page = registry.resolveTargets(ADAPTER, Map.of(first, "", second, phase == 2 ? MODEL.digest() : ""))
				.get(15, TimeUnit.SECONDS);
		for (var key : new SkinRegistry.Target[]{first, second}) {
			boolean entitled = key.equals(first) ? source : phase == 1 || phase == 3;
			var row = page.get(key);
			if (row == null || row.revision() != 1 || !key.subject().equals(row.subject()) || row.previousDigest() != null)
				throw new AssertionError("Unexpected binding " + key);
			if (entitled) {
				if (!MODEL.digest().equals(row.digest()) || row.asset() == null || !Arrays.equals(MODEL.encoded(), row.asset().encoded()))
					throw new AssertionError("Missing authorized model " + key);
			} else if (row.digest() != null || row.asset() != null) {
				throw new AssertionError("Denied observer received a digest or asset " + key);
			}
		}
	}
}
