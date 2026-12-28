package dev.engine_room.flywheel.protectedprobe;

import static dev.engine_room.flywheel.protectedprobe.Probe.*;
import static dev.engine_room.flywheel.protectedprobe.SharedAvatars.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import com.mojang.logging.LogUtils;

import dev.engine_room.flywheel.api.skin.SkinAsset;
import dev.engine_room.flywheel.api.skin.SkinAvatarUpdate;
import dev.engine_room.flywheel.api.skin.SkinDatabase;
import dev.engine_room.flywheel.api.skin.SkinModelReference;
import dev.engine_room.flywheel.api.skin.SkinRegistry.Resolved;
import dev.engine_room.flywheel.api.skin.SkinRegistry.Target;
import dev.engine_room.flywheel.api.skin.SkinRemoteAvatarUpdate;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** Only the test operator writes SQL. All reads, model choices and sends go through the production service. */
final class SharedAvatarServer {
	private static final String ADAPTER = SkinAvatarUpdate.ADAPTER.toString();
	private static final Map<Target, Resolved> latest = new HashMap<>();
	private static boolean invalid;
	private ServerPlayer viewer, left, right;
	private int phase = -1;
	private boolean done;
	private int size;
	private String digest;

	SharedAvatarServer() {
		NeoForge.EVENT_BUS.addListener(ServerStartedEvent.class, event -> {
			try {
				seed();
				mark("server.ready");
			} catch (Exception | AssertionError error) {
				stop(event.getServer(), error);
			}
		});
		NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> {
			if (done) return;
			try {
				step(event.getServer());
			} catch (Exception | AssertionError error) {
				stop(event.getServer(), error);
			}
		});
	}

	private void stop(MinecraftServer server, Throwable error) {
		done = true;
		fail("server", error);
		server.halt(false);
	}

	private void seed() throws Exception {
		if (!"127.0.0.1".equals(System.getenv("FW_PG_HOST")) || !SkinDatabase.realm().startsWith("probe_"))
			throw new IllegalStateException("Disposable loopback cluster required");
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

	private static void change(Connection db, String sql, Object... args) throws SQLException {
		try (var statement = db.prepareStatement(sql)) {
			for (int i = 0; i < args.length; i++) statement.setObject(i + 1, args[i]);
			if (statement.executeUpdate() != 1) throw new AssertionError("Unexpected update count");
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

	static synchronized void resolved(Map<Target, Resolved> rows) {
		rows.forEach((key, value) -> {
			boolean self = key.target().equals(SkinAvatarUpdate.TARGET.toString());
			invalid |= !key.subject().equals(value.subject()) || (self ? value.revision() != 0 : value.revision() == 0)
					|| (self || !A_ID.equals(key.subject())) && (value.digest() != null || value.asset() != null);
			latest.put(key, value);
		});
	}

	private void verify() {
		var expected = traffic(phase);
		if (Receipt.sentModels(A) != expected.full() || Receipt.sentReferences(A) != expected.refs()
				|| Receipt.sentClears(A) != expected.clears() || Receipt.sentBytes(A) != (long) size * expected.full())
			throw new AssertionError("Wrong traffic in phase " + phase + " expected " + expected);
		checkTargets(phase, true);
		synchronized (SharedAvatarServer.class) {
			if (invalid) throw new AssertionError("Wrong viewer, revision or unauthorized asset returned");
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
		}
		LogUtils.getLogger().info("SHARED_LOOKUP phase={} mask={} full={} refs={} clears={} deniedBC=true",
				phase, mask(phase), expected.full(), expected.refs(), expected.clears());
	}

	private void advance() {
		synchronized (SharedAvatarServer.class) {
			latest.clear();
		}
		mark("phase" + ++phase);
	}

	private void place(boolean swap) {
		if (!left.teleportTo(viewer.level(), viewer.getX() - 1.5, viewer.getY(), viewer.getZ() + 6, Set.of(), -166, swap ? 15 : -15, true)
				|| !right.teleportTo(viewer.level(), viewer.getX() + 1.5, viewer.getY(), viewer.getZ() + 6, Set.of(), 166, swap ? -15 : 15, true))
			throw new AssertionError("Cannot frame both targets");
		left.setYHeadRot(-166);
		left.setYBodyRot(-166);
		right.setYHeadRot(166);
		right.setYBodyRot(166);
	}

	private void step(MinecraftServer server) throws Exception {
		Receipt.assertNotSent(B);
		Receipt.assertNotSent(C);
		var players = server.getPlayerList();
		var a = players.getPlayer(A_ID);
		var b = players.getPlayer(B_ID);
		var c = players.getPlayer(C_ID);
		if (phase < 0) {
			if (a == null || b == null || c == null) return;
			viewer = a;
			left = b;
			right = c;
			if (!NetworkRegistry.hasChannel(a.connection, SkinModelReference.TYPE.id()))
				throw new AssertionError("Missing model reference channel");
			int x = (a.getBlockX() & ~15) + 8, z = (a.getBlockZ() & ~15) + 5;
			int y = a.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			a.connection.teleport(x + 0.5, y, z + 0.5, 0, 7);
			a.setYHeadRot(0);
			a.setYBodyRot(0);
			place(false);
			advance();
			return;
		}
		if (!has("next" + phase)) return;
		if (phase == END) {
			if (a != null || b != null || c != null || !has(A + ".pass") || !has(B + ".pass") || !has(C + ".pass")) return;
			verify();
			LogUtils.getLogger().info("SHARED_SERVER_PASS A models={} bytes={} refs={} clears={} B=0 C=0",
					Receipt.sentModels(A), Receipt.sentBytes(A), Receipt.sentReferences(A), Receipt.sentClears(A));
			done = true;
			mark("server.pass");
			server.halt(false);
			return;
		}
		if (a != viewer || c != right) throw new AssertionError("A or C changed connection");
		int next = phase + 1;
		if (next == OFFLINE) {
			if (!has("leave9")) {
				verify();
				mark("leave9");
			}
			if (b != null) return;
			mark("detached10");
		} else if (next == RECONNECT) {
			if (b == null) return;
			verify();
			if (b == left || b.connection == left.connection || b.getId() == left.getId())
				throw new AssertionError("Expected a fresh player with the same UUID");
			LogUtils.getLogger().info("SHARED_REJOIN uuid={} before={} after={}", B_ID, left.getId(), b.getId());
			left = b;
			place(false);
		} else {
			if (b != left) throw new AssertionError("Lost B at " + phase);
			verify();
			if (next == NETHER) {
				var nether = server.getLevel(Level.NETHER);
				if (nether == null || !b.teleportTo(nether, 0.5, 129, 0.5, Set.of(), -166, -15, true) || b.level() != nether)
					throw new AssertionError("Dimension transfer failed");
			} else if (phase == NETHER) {
				if (b.level() == viewer.level()) throw new AssertionError("B never left the overworld");
				place(true);
			} else {
				edit(next);
				if (next == 4 || next == 6) place(next == 4);
			}
		}
		advance();
	}
}
