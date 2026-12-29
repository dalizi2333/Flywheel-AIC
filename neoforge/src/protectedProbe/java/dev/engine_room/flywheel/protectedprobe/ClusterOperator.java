package dev.engine_room.flywheel.protectedprobe;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.util.UUID;

import dev.engine_room.flywheel.api.skin.AvatarTarget;
import dev.engine_room.flywheel.api.skin.SkinAsset;
import dev.engine_room.flywheel.api.skin.SkinDatabase;

/** Standalone test operator. Neither game process receives the skin writer credentials. */
public final class ClusterOperator {
	private static final Path DIR = Path.of("").toAbsolutePath().getParent();

	static UUID subject(String role) {
		return UUID.nameUUIDFromBytes(("OfflinePlayer:" + role).getBytes(StandardCharsets.UTF_8));
	}

	static int[] grants(boolean handoff, boolean realms, boolean avatar) {
		// Switch servers after phases 2 and 5. In handoff mode X moves from A to B on S2.
		// Bit 1 is the marked gun. Bit 2 is either B's gun or A's view of B's body.
		if (avatar) return new int[]{3, 2, 3, realms ? 0 : 3, 1, 3, 3, 2};
		return handoff ? new int[]{1, 0, 1, realms ? 0 : 1, 1, 1, 1, 0}
				: realms ? new int[]{3, 2, 3, 0, 1, 0, 3, 2} : new int[]{3, 2, 3, 1, 3, 2, 2, 3};
	}

	public static void main(String[] args) throws Exception {
		if (!ClusterDatabase.local() || !"postgres".equals(System.getenv("FW_PG_DATABASE"))
				|| !Files.isRegularFile(DIR.resolve("cluster")) || !Files.isSameFile(Path.of(""), DIR.resolve("Server")))
			throw new IllegalArgumentException("Expected disposable loopback cluster");
		boolean realms = Files.exists(DIR.resolve("realms")), handoff = Files.exists(DIR.resolve("handoff"));
		boolean avatar = handoff && Files.exists(DIR.resolve("handoff-avatar"));
		int step = Integer.parseInt(args[0]);
		String primary = "probe_" + DIR.getFileName();
		String secondary = primary + "_second";
		String realm = realms && step >= 3 && step <= 5 ? secondary : primary;
		if (!realm.equals(SkinDatabase.realm())) throw new AssertionError("Unexpected realm");
		if (step == -2 || step == -3) {
			ClusterDatabase.rejectCertificate(step == -3);
			return;
		}
		try (var db = SkinDatabase.connect()) {
			ClusterDatabase.transport(db);
			if (step == -1) {
				initialize(db, handoff);
				return;
			}
			checkWriter(db);
			db.setAutoCommit(false);
			if (step == 0) {
				seed(db, "instance", "hash-x", "mare-io.fwskin");
				if (!handoff) seed(db, "other", "hash-y", "variant.fwskin");
				if (avatar) seed(db, null, "hash-y", "mare-io.fwavatar");
				if (realms) {
					// Mirror content and bindings only. S2 starts with no entitlements.
					int assets = handoff && !avatar ? 1 : 2;
					update(db, assets, "INSERT INTO fw_asset SELECT ?,digest,body FROM fw_asset WHERE realm=?", secondary, primary);
					update(db, assets * 2, "INSERT INTO fw_binding SELECT ?,subject,adapter,target,revision,digest FROM fw_binding WHERE realm=?", secondary, primary);
				}
			} else {
				if (step == 6 || (step == 3 && (realms || handoff))) throw new AssertionError("No grant at login");
				var mask = grants(handoff, realms, avatar);
				int bit = mask[step] ^ mask[step - 1];
				if (bit == 1 || bit == 2) grant(db, read(bit == 1 ? "hash-x" : "hash-y"), (mask[step] & bit) != 0);
				else if (!handoff || bit != 0) throw new AssertionError("Expected a single grant transition");
			}
			db.commit();
		}
		System.out.println("CLUSTER_WRITER phase=" + step + " realm=" + realm);
	}

	private static void initialize(Connection db, boolean handoff) throws Exception {
		try (var sql = db.createStatement()) {
			try (var result = sql.executeQuery("SHOW data_directory")) {
				if (!result.next() || !Files.isSameFile(Path.of(result.getString(1)), Path.of("pgdata")))
					throw new AssertionError("Expected this run's disposable PostgreSQL cluster");
			}
			SkinDatabase.initialize(db);
			db.setAutoCommit(false);
			sql.execute("REVOKE ALL ON DATABASE postgres FROM PUBLIC");
			sql.execute("REVOKE ALL ON SCHEMA public FROM PUBLIC");
			for (String role : handoff ? new String[]{"reader", "writer", "host"} : new String[]{"reader", "writer"}) {
				String password = System.getenv("SETUP_" + role.toUpperCase(java.util.Locale.ROOT));
				if (!password.matches("[0-9a-fA-F]{48}")) throw new AssertionError("Expected disposable password");
				sql.execute("CREATE ROLE probe_" + role + " LOGIN PASSWORD '" + password + "'");
				sql.execute("GRANT CONNECT ON DATABASE postgres TO probe_" + role);
				sql.execute("GRANT USAGE ON SCHEMA public TO probe_" + role);
			}
			sql.execute("GRANT SELECT ON fw_asset, fw_binding, fw_entitlement TO probe_reader");
			sql.execute("GRANT SELECT, INSERT ON fw_asset, fw_binding, fw_entitlement TO probe_writer");
			sql.execute("GRANT DELETE ON fw_entitlement TO probe_writer");
			if (handoff) {
				sql.execute("""
						CREATE TABLE probe_inventory (
							leg smallint NOT NULL CHECK (leg IN (3,6)),
							subject uuid NOT NULL,
							body bytea NOT NULL CHECK (octet_length(body) BETWEEN 1 AND 16384),
							ready boolean NOT NULL DEFAULT FALSE,
							PRIMARY KEY(leg,subject))
						""");
				sql.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON probe_inventory TO probe_host");
			}
			db.commit();
		}
	}

	private static void checkWriter(Connection db) throws Exception {
		try (var sql = db.createStatement(); var result = sql.executeQuery("SELECT current_user")) {
			if (!result.next() || !"probe_writer".equals(result.getString(1))) throw new AssertionError("Wrong writer");
		}
	}

	private static String read(String name) throws Exception {
		return Files.readString(DIR.resolve(name)).trim();
	}

	private static void seed(Connection db, String id, String hash, String asset) throws Exception {
		var realm = SkinDatabase.realm();
		boolean avatar = id == null;
		var key = avatar ? null : "flywheel:instance/" + UUID.fromString(read(id));
		String digest = read(hash);
		byte[] bytes = Files.readAllBytes(Path.of(asset));
		if (SkinAsset.verified(bytes, digest).isAvatar() != avatar) throw new AssertionError("Wrong fixture kind");
		update(db, 1, "INSERT INTO fw_asset VALUES (?,?,?)", realm, digest, bytes);
		for (String viewer : new String[]{"ViewerA", "ViewerB"}) {
			var other = subject("ViewerA".equals(viewer) ? "ViewerB" : "ViewerA");
			update(db, 1, "INSERT INTO fw_binding VALUES (?,?,?,?,1,?)", realm, subject(viewer),
					avatar ? AvatarTarget.ADAPTER : "tacz:display", avatar ? AvatarTarget.remote(other) : key, digest);
		}
		grant(db, digest, true);
	}

	private static void grant(Connection db, String digest, boolean grant) throws Exception {
		update(db, 1, grant ? "INSERT INTO fw_entitlement VALUES (?,?,?)" :
				"DELETE FROM fw_entitlement WHERE realm=? AND subject=? AND digest=?", SkinDatabase.realm(), subject("ViewerA"), digest);
	}

	private static void update(Connection db, int expected, String sql, Object... values) throws Exception {
		try (var statement = db.prepareStatement(sql)) {
			for (int i = 0; i < values.length; i++) statement.setObject(i + 1, values[i]);
			if (statement.executeUpdate() != expected) throw new AssertionError("Unexpected row count");
		}
	}
}
