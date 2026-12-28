package dev.engine_room.flywheel.protectedprobe;

import static dev.engine_room.flywheel.protectedprobe.Probe.*;
import static dev.engine_room.flywheel.protectedprobe.SharedAvatars.A_ID;
import static dev.engine_room.flywheel.protectedprobe.SharedAvatars.B_ID;
import static dev.engine_room.flywheel.protectedprobe.SharedAvatars.C_ID;

import java.sql.SQLException;
import java.util.List;
import java.util.Objects;

import com.mojang.logging.LogUtils;
import dev.engine_room.flywheel.api.skin.SkinAvatarUpdate;
import dev.engine_room.flywheel.api.skin.SkinDatabase;
import dev.engine_room.flywheel.api.skin.SkinRegistry.Resolved;
import dev.engine_room.flywheel.api.skin.SkinRegistry.Target;
import dev.engine_room.flywheel.api.skin.SkinRemoteAvatarUpdate;
import net.minecraft.server.MinecraftServer;

/** The same tracked C and two independent authorization decisions, including deliberately mismatched grants. */
final class SplitViewServer extends TwoModelServer {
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
