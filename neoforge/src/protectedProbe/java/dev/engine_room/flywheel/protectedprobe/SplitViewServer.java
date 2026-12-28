package dev.engine_room.flywheel.protectedprobe;

import static dev.engine_room.flywheel.protectedprobe.Probe.*;
import static dev.engine_room.flywheel.protectedprobe.SharedAvatars.A_ID;
import static dev.engine_room.flywheel.protectedprobe.SharedAvatars.B_ID;
import static dev.engine_room.flywheel.protectedprobe.SharedAvatars.C_ID;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.mojang.logging.LogUtils;
import dev.engine_room.flywheel.api.skin.SkinAsset;
import dev.engine_room.flywheel.api.skin.SkinAvatarUpdate;
import dev.engine_room.flywheel.api.skin.SkinDatabase;
import dev.engine_room.flywheel.api.skin.SkinRegistry.Resolved;
import dev.engine_room.flywheel.api.skin.SkinRegistry.Target;
import dev.engine_room.flywheel.api.skin.SkinRemoteAvatarUpdate;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.levelgen.Heightmap;

/** The same tracked C and two independent authorization decisions, including deliberately mismatched grants. */
final class SplitViewServer extends AvatarProbeServer {
	private static final String KEY = SplitViews.TARGET.toString();
	private static final String GRANT = "INSERT INTO fw_entitlement VALUES (?,?,?)";
	private int xBytes, yBytes;

	@Override
	void seed() throws Exception {
		var x = SkinAsset.decode(Files.readAllBytes(Path.of("mare-io.fwskin")));
		var y = SkinAsset.decode(Files.readAllBytes(Path.of("second.fwavatar")));
		if (!x.isAvatar() || !y.isAvatar() || !HASH_X.equals(x.digest()) || !HASH_Y.equals(y.digest())
				|| x.avatar().bodyJson().equals(y.avatar().bodyJson()))
			throw new AssertionError("Expected distinct FWY1 bodies");
		xBytes = x.encodedSize();
		yBytes = y.encodedSize();
		try (var db = SkinDatabase.connect()) {
			SkinDatabase.initialize(db);
			db.setAutoCommit(false);
			for (var asset : List.of(x, y))
				change(db, "INSERT INTO fw_asset VALUES (?,?,?)", SkinDatabase.realm(), asset.digest(), asset.encoded());
			for (var viewer : List.of(A_ID, B_ID, C_ID)) {
				for (var target : List.of(A_ID, B_ID, C_ID)) {
					if (viewer.equals(target)) continue;
					// The other player bindings point to a digest the respective viewer never owns.
					boolean useX = viewer.equals(A_ID) == target.equals(C_ID);
					change(db, "INSERT INTO fw_binding VALUES (?,?,?,?,1,?)", SkinDatabase.realm(), viewer, ADAPTER,
							SkinRemoteAvatarUpdate.target(target).toString(), useX ? HASH_X : HASH_Y);
				}
			}
			db.commit();
		}
	}

	@Override
	void place(boolean reconnect) {
		if (!reconnect) {
			int x = (c.getBlockX() & ~15) + 8, z = (c.getBlockZ() & ~15) + 5;
			int y = c.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			c.connection.teleport(x + 0.5, y, z + 0.5, 0, 7);
			c.setYHeadRot(0);
			c.setYBodyRot(0);
			a.connection.teleport(c.getX() - 1.5, y, c.getZ() + 6, -166, 7);
			a.setYHeadRot(-166);
			a.setYBodyRot(-166);
		}
		b.connection.teleport(c.getX() + 1.5, c.getY(), c.getZ() + 6, 166, 7);
		b.setYHeadRot(166);
		b.setYBodyRot(166);
	}

	private static void bind(Connection db, UUID subject, String digest) throws SQLException {
		change(db, "UPDATE fw_binding SET revision=revision+1,digest=? WHERE realm=? AND subject=? AND adapter=? AND target=?",
				digest, SkinDatabase.realm(), subject, ADAPTER, KEY);
	}

	@Override
	void transition(MinecraftServer server, int next) throws SQLException {
		try (var db = SkinDatabase.connect()) {
			db.setAutoCommit(false);
			switch (next) {
			case 1 -> {
				change(db, GRANT, SkinDatabase.realm(), A_ID, HASH_X);
				change(db, GRANT, SkinDatabase.realm(), B_ID, HASH_Y);
			}
			case 2 -> bind(db, A_ID, HASH_Y); // B is still drawing Y. A must never receive it.
			case 3 -> bind(db, A_ID, HASH_X);
			case 4 -> change(db, "DELETE FROM fw_entitlement WHERE realm=? AND subject=? AND digest=?", SkinDatabase.realm(), B_ID, HASH_Y);
			case 5 -> change(db, GRANT, SkinDatabase.realm(), B_ID, HASH_Y);
			case 8, 9 -> {
				bind(db, A_ID, next == 8 ? HASH_Y : HASH_X);
				bind(db, B_ID, next == 8 ? HASH_X : HASH_Y);
			}
			default -> throw new AssertionError("Unexpected transition " + next);
			}
			db.commit();
		}
	}

	@Override
	boolean valid(Target key, Resolved row) {
		if (key.target().equals(SkinAvatarUpdate.TARGET.toString()) != (row.revision() == 0)) return false;
		if (row.digest() == null) return row.asset() == null;
		if (!KEY.equals(key.target()) || row.asset() != null && !row.digest().equals(row.asset().digest())) return false;
		return A_ID.equals(key.subject()) && HASH_X.equals(row.digest()) || B_ID.equals(key.subject()) && HASH_Y.equals(row.digest());
	}

	@Override
	void check() {
		var ids = phase == SplitViews.OFFLINE ? List.of(A_ID, C_ID) : List.of(A_ID, B_ID, C_ID);
		for (var viewer : ids) for (var target : ids) {
			var key = viewer.equals(target) ? SkinAvatarUpdate.TARGET : SkinRemoteAvatarUpdate.target(target);
			var row = latest.get(new Target(viewer, key.toString()));
			var role = viewer.equals(A_ID) ? A : viewer.equals(B_ID) ? B : C;
			boolean allowed = target.equals(C_ID) && SplitViews.active(role, phase);
			if (row == null || !Objects.equals(allowed ? SplitViews.digest(role) : null, row.digest()))
				throw new AssertionError("Wrong lookup phase=" + phase + " viewer=" + role + " target=" + target);
		}
		checkDelivery(A, xBytes);
		checkDelivery(B, yBytes);
		LogUtils.getLogger().info("SPLIT_LOOKUP phase={} A={} B={} C=vanilla", phase,
				SplitViews.active(A, phase) ? "X" : "vanilla", phase == SplitViews.OFFLINE ? "offline" :
						SplitViews.active(B, phase) ? "Y" : "vanilla");
	}

	private void checkDelivery(String role, int size) {
		var expected = SplitViews.traffic(role, phase, true);
		if (Receipt.sentModels(role) != expected.models() || Receipt.sentClears(role) != expected.clears()
				|| Receipt.sentReferences(role) != 0 || Receipt.sentBytes(role) != (long) expected.models() * size
				|| !Receipt.sentDigest(role).equals(phase == 0 ? "none" : SplitViews.digest(role)))
			throw new AssertionError("Wrong deliveries at " + phase + " for " + role + " expected " + expected);
	}

	@Override
	void report() {
		LogUtils.getLogger().info("SPLIT_SERVER_PASS A models={} bytes={} clears={} B models={} bytes={} clears={} C=0",
				Receipt.sentModels(A), Receipt.sentBytes(A), Receipt.sentClears(A),
				Receipt.sentModels(B), Receipt.sentBytes(B), Receipt.sentClears(B));
	}
}
