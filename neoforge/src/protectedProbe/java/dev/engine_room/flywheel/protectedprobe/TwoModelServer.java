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
import java.util.UUID;

import dev.engine_room.flywheel.api.skin.SkinAsset;
import dev.engine_room.flywheel.api.skin.SkinDatabase;
import dev.engine_room.flywheel.api.skin.SkinRemoteAvatarUpdate;
import net.minecraft.world.level.levelgen.Heightmap;

/** Common assets, bindings and fixed camera positions for two observers of C. */
abstract class TwoModelServer extends AvatarProbeServer {
	static final String KEY = SplitViews.TARGET.toString();
	static final String GRANT = "INSERT INTO fw_entitlement VALUES (?,?,?)";
	int xBytes, yBytes;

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
					if (viewer.equals(target) || HOT && !target.equals(C_ID)) continue;
					// Split views also seed unauthorized pairs. A can own both digests in the swap case.
					String own = viewer.equals(A_ID) ? HASH_X : HASH_Y;
					String denied = viewer.equals(A_ID) ? HASH_Y : HASH_X;
					change(db, "INSERT INTO fw_binding VALUES (?,?,?,?,1,?)", SkinDatabase.realm(), viewer, ADAPTER,
							SkinRemoteAvatarUpdate.target(target).toString(), target.equals(C_ID) ? own : denied);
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
		}
		if (!reconnect || HOT) {
			a.connection.teleport(c.getX() - 1.5, c.getY(), c.getZ() + 6, -166, 7);
			a.setYHeadRot(-166);
			a.setYBodyRot(-166);
		}
		if (!reconnect || !HOT) {
			b.connection.teleport(c.getX() + 1.5, c.getY(), c.getZ() + 6, 166, 7);
			b.setYHeadRot(166);
			b.setYBodyRot(166);
		}
	}

	static void bind(Connection db, UUID subject, String digest) throws SQLException {
		change(db, "UPDATE fw_binding SET revision=revision+1,digest=? WHERE realm=? AND subject=? AND adapter=? AND target=?",
				digest, SkinDatabase.realm(), subject, ADAPTER, KEY);
	}
}
