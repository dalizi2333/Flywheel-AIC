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

/** Change only A's decision for C. No explicit clear is issued between two authorized models. */
final class HotSwapServer extends TwoModelServer {
	private static final String REVOKE = "DELETE FROM fw_entitlement WHERE realm=? AND subject=? AND digest=?";

	@Override
	void transition(MinecraftServer server, int next) throws SQLException {
		var realm = SkinDatabase.realm();
		try (var db = SkinDatabase.connect()) {
			db.setAutoCommit(false);
			switch (next) {
			case 1 -> {
				change(db, GRANT, realm, A_ID, HASH_X);
				change(db, GRANT, realm, A_ID, HASH_Y);
				change(db, GRANT, realm, B_ID, HASH_Y);
			}
			case 4, 5 -> {
				// Invalidate X in the very transaction selecting Y. Restore both the grant and binding together.
				change(db, next == 4 ? REVOKE : GRANT, realm, A_ID, HASH_X);
				bind(db, A_ID, HotSwap.digest(HotSwap.selected(A, next)));
			}
			case 7, 12 -> change(db, REVOKE, realm, A_ID, next == 7 ? HASH_Y : HASH_X);
			case 8 -> change(db, GRANT, realm, A_ID, HASH_Y);
			default -> bind(db, A_ID, HotSwap.digest(HotSwap.selected(A, next)));
			}
			db.commit();
		}
	}

	@Override
	boolean valid(Target key, Resolved row) {
		boolean bound = KEY.equals(key.target()) && (A_ID.equals(key.subject()) || B_ID.equals(key.subject()));
		if (bound != (row.revision() > 0)) return false;
		if (row.digest() == null) return row.asset() == null;
		return bound && (HASH_Y.equals(row.digest()) || A_ID.equals(key.subject()) && HASH_X.equals(row.digest()))
				&& (row.asset() == null || row.digest().equals(row.asset().digest()));
	}

	@Override
	void check() {
		var ids = List.of(A_ID, B_ID, C_ID);
		for (var viewer : ids) for (var target : ids) {
			var key = viewer.equals(target) ? SkinAvatarUpdate.TARGET : SkinRemoteAvatarUpdate.target(target);
			var role = viewer.equals(A_ID) ? A : viewer.equals(B_ID) ? B : C;
			var row = latest.get(new Target(viewer, key.toString()));
			var expected = target.equals(C_ID) ? HotSwap.digest(HotSwap.selected(role, phase)) : null;
			if (row == null || !Objects.equals(expected, row.digest()))
				throw new AssertionError("Wrong SQL result at " + phase + " for " + role + " viewing " + target);
		}
		for (String role : List.of(A, B, C)) {
			var traffic = HotSwap.traffic(role, phase);
			Receipt.verifySwaps(role, phase, true);
			if (!traffic.equals(Receipt.hotTraffic(role)) || Receipt.sentBytes(role) != traffic.bytes(xBytes, yBytes))
				throw new AssertionError("Unexpected traffic at " + phase + " for " + role + ": " + Receipt.hotTraffic(role));
		}
		LogUtils.getLogger().info("HOT_LOOKUP phase={} A={} B={} C=vanilla", phase, HotSwap.selected(A, phase), HotSwap.selected(B, phase));
	}

	@Override
	void report() {
		LogUtils.getLogger().info("HOT_SERVER_PASS A models={} bytes={} clears={} swaps={} B models={} bytes={} clears={} C=0",
				Receipt.sentModels(A), Receipt.sentBytes(A), Receipt.sentClears(A), Receipt.verifySwaps(A, phase, true),
				Receipt.sentModels(B), Receipt.sentBytes(B), Receipt.sentClears(B));
	}
}
