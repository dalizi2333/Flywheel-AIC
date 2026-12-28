package dev.engine_room.flywheel.protectedprobe;

import static dev.engine_room.flywheel.protectedprobe.Probe.*;
import static dev.engine_room.flywheel.protectedprobe.SharedAvatars.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import com.mojang.logging.LogUtils;

import dev.engine_room.flywheel.api.skin.SkinAsset;
import dev.engine_room.flywheel.api.skin.SkinAvatarUpdate;
import dev.engine_room.flywheel.api.skin.SkinDatabase;
import dev.engine_room.flywheel.api.skin.SkinRegistry.Resolved;
import dev.engine_room.flywheel.api.skin.SkinRegistry.Target;
import dev.engine_room.flywheel.api.skin.SkinRemoteAvatarUpdate;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;

/** Only the test operator writes SQL. All reads, model choices and sends go through the production service. */
final class SharedAvatarServer extends AvatarProbeServer {
	private int size;
	private String digest;

	@Override
	void seed() throws Exception {
		var asset = SkinAsset.decode(Files.readAllBytes(Path.of("mare-io.fwskin")));
		digest = asset.digest();
		size = asset.encodedSize();
		if (!asset.isAvatar() || !digest.equals(hash(SharedAvatars.KEYS.getFirst()))) throw new AssertionError("Expected FWY1");
		try (var db = SkinDatabase.connect()) {
			SkinDatabase.initialize(db);
			db.setAutoCommit(false);
			change(db, "INSERT INTO fw_asset VALUES (?,?,?)", SkinDatabase.realm(), digest, asset.encoded());
			// Non-null bindings for both denied viewers. Any unguarded digest lookup would leak here.
			var ids = List.of(A_ID, B_ID, C_ID);
			for (var subject : ids) for (var target : ids) {
				if (!subject.equals(target)) change(db, "INSERT INTO fw_binding VALUES (?,?,?,?,1,?)",
						SkinDatabase.realm(), subject, ADAPTER, SkinRemoteAvatarUpdate.target(target).toString(),
						subject.equals(A_ID) ? null : digest);
			}
			db.commit();
		}
	}

	private void edit(int next) throws SQLException {
		try (var db = SkinDatabase.connect()) {
			db.setAutoCommit(false);
			if (next == 1 || next == END)
				change(db, "INSERT INTO fw_entitlement VALUES (?,?,?)", SkinDatabase.realm(), A_ID, digest);
			if (next == END - 1)
				change(db, "DELETE FROM fw_entitlement WHERE realm=? AND subject=? AND digest=?", SkinDatabase.realm(), A_ID, digest);
			for (int i = 0; i < SharedAvatars.KEYS.size(); i++) {
				int bit = 1 << i;
				if (((mask(next) ^ mask(phase)) & bit) != 0)
					change(db, "UPDATE fw_binding SET revision=revision+1,digest=? WHERE realm=? AND subject=? AND adapter=? AND target=?",
							(mask(next) & bit) == 0 ? null : digest, SkinDatabase.realm(), A_ID, ADAPTER, SharedAvatars.KEYS.get(i).toString());
			}
			db.commit();
		}
	}

	@Override
	boolean valid(Target key, Resolved row) {
		boolean self = key.target().equals(SkinAvatarUpdate.TARGET.toString());
		if (self ? row.revision() != 0 : row.revision() == 0) return false;
		return !self && A_ID.equals(key.subject()) || row.digest() == null && row.asset() == null;
	}

	@Override
	void check() {
		var expected = traffic(phase);
		if (Receipt.sentModels(A) != expected.full() || Receipt.sentReferences(A) != expected.refs()
				|| Receipt.sentClears(A) != expected.clears() || Receipt.sentBytes(A) != (long) size * expected.full())
			throw new AssertionError("Wrong traffic in phase " + phase + " expected " + expected);
		checkTargets(phase, true);
		var ids = List.of(A_ID, B_ID, C_ID);
		for (var subject : ids) for (var target : ids) {
			if (phase == OFFLINE && (subject.equals(B_ID) || target.equals(B_ID))) continue;
			if (phase == NETHER && subject.equals(B_ID) != target.equals(B_ID)) continue;
			var key = subject.equals(target) ? SkinAvatarUpdate.TARGET : SkinRemoteAvatarUpdate.target(target);
			var row = latest.get(new Target(subject, key.toString()));
			int bit = target.equals(B_ID) ? 1 : target.equals(C_ID) ? 2 : 0;
			boolean grant = A_ID.equals(subject) && (mask(phase) & bit) != 0;
			if (row == null || !Objects.equals(grant ? digest : null, row.digest()))
				throw new AssertionError("Wrong SQL result at " + phase + " for " + subject + " viewing " + target);
		}
		LogUtils.getLogger().info("SHARED_LOOKUP phase={} mask={} full={} refs={} clears={} deniedBC=true",
				phase, mask(phase), expected.full(), expected.refs(), expected.clears());
	}

	@Override
	void place(boolean reconnect) {
		if (!reconnect) {
			int x = (a.getBlockX() & ~15) + 8, z = (a.getBlockZ() & ~15) + 5;
			int y = a.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			a.connection.teleport(x + 0.5, y, z + 0.5, 0, 7);
			a.setYHeadRot(0);
			a.setYBodyRot(0);
		}
		frame(false);
	}

	private void frame(boolean swap) {
		if (!b.teleportTo(a.level(), a.getX() - 1.5, a.getY(), a.getZ() + 6, Set.of(), -166, swap ? 15 : -15, true)
				|| !c.teleportTo(a.level(), a.getX() + 1.5, a.getY(), a.getZ() + 6, Set.of(), 166, swap ? -15 : 15, true))
			throw new AssertionError("Cannot frame both targets");
		b.setYHeadRot(-166);
		b.setYBodyRot(-166);
		c.setYHeadRot(166);
		c.setYBodyRot(166);
	}

	@Override
	void transition(MinecraftServer server, int next) throws SQLException {
		if (next == NETHER) {
			var nether = server.getLevel(Level.NETHER);
			if (nether == null || !b.teleportTo(nether, 0.5, 129, 0.5, Set.of(), -166, -15, true) || b.level() != nether)
				throw new AssertionError("Dimension transfer failed");
		} else if (phase == NETHER) {
			if (b.level() == a.level()) throw new AssertionError("B never left the overworld");
			frame(true);
		} else {
			edit(next);
			if (next == 4 || next == 6) frame(next == 4);
		}
	}

	@Override
	void report() {
		LogUtils.getLogger().info("SHARED_SERVER_PASS A models={} bytes={} refs={} clears={} B=0 C=0",
				Receipt.sentModels(A), Receipt.sentBytes(A), Receipt.sentReferences(A), Receipt.sentClears(A));
	}
}
