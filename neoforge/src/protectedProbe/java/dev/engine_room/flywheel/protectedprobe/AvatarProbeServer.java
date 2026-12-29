package dev.engine_room.flywheel.protectedprobe;

import static dev.engine_room.flywheel.protectedprobe.Probe.*;
import static dev.engine_room.flywheel.protectedprobe.SharedAvatars.A_ID;
import static dev.engine_room.flywheel.protectedprobe.SharedAvatars.B_ID;
import static dev.engine_room.flywheel.protectedprobe.SharedAvatars.C_ID;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;

import com.mojang.logging.LogUtils;

import dev.engine_room.flywheel.api.skin.SkinAvatarUpdate;
import dev.engine_room.flywheel.api.skin.SkinDatabase;
import dev.engine_room.flywheel.api.skin.SkinModelReference;
import dev.engine_room.flywheel.api.skin.SkinRegistry.Resolved;
import dev.engine_room.flywheel.api.skin.SkinRegistry.Target;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** Three-player probes share the same real connections and file barriers across reconnects. */
abstract class AvatarProbeServer {
	static final String ADAPTER = SkinAvatarUpdate.ADAPTER.toString();
	final Map<Target, Resolved> latest = new HashMap<>();
	ServerPlayer a, b, c;
	int phase = -1;
	private boolean done;
	private boolean invalid;

	abstract void seed() throws Exception;
	abstract void place(boolean reconnect);
	abstract void transition(MinecraftServer server, int next) throws Exception;
	abstract boolean valid(Target key, Resolved row);
	abstract void check();
	abstract void report();

	final void install() {
		NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGHEST, ServerStartedEvent.class, event -> {
			try {
				if (!"127.0.0.1".equals(System.getenv("FW_PG_HOST")) || !SkinDatabase.realm().startsWith("probe_"))
					throw new IllegalStateException("Disposable loopback cluster required");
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

	static void change(Connection db, String sql, Object... args) throws SQLException {
		try (var statement = db.prepareStatement(sql)) {
			for (int i = 0; i < args.length; i++) statement.setObject(i + 1, args[i]);
			if (statement.executeUpdate() != 1) throw new AssertionError("Unexpected update count");
		}
	}

	final synchronized void resolved(Map<Target, Resolved> rows) {
		rows.forEach((key, row) -> {
			invalid |= !key.subject().equals(row.subject()) || !valid(key, row);
			latest.put(key, row);
		});
	}

	private synchronized void verify() {
		if (invalid) throw new AssertionError("Wrong viewer, revision or unauthorized asset returned");
		check();
	}

	private synchronized void advance() {
		latest.clear();
		mark("phase" + ++phase);
	}

	private void step(MinecraftServer server) throws Exception {
		if (SHARED) Receipt.assertNotSent(B);
		Receipt.assertNotSent(C);
		var players = server.getPlayerList();
		var first = players.getPlayer(A_ID);
		var second = players.getPlayer(B_ID);
		var third = players.getPlayer(C_ID);
		if (phase < 0) {
			if (first == null || second == null || third == null) return;
			a = first;
			b = second;
			c = third;
			if (!NetworkRegistry.hasChannel(a.connection, SkinModelReference.TYPE.id()))
				throw new AssertionError("Missing model reference channel");
			place(false);
			advance();
			return;
		}
		if (!has("next" + phase)) return;
		if (phase == LAST) {
			if (first != null || second != null || third != null || !has(A + ".pass") || !has(B + ".pass") || !has(C + ".pass")) return;
			verify();
			report();
			done = true;
			mark("server.pass");
			server.halt(false);
			return;
		}
		int next = phase + 1;
		if (HOT && next == HotSwap.REJOIN) {
			if (b != second || c != third) throw new AssertionError("Other players changed during A's reconnect");
			if (!has("leave" + phase)) {
				verify();
				mark("leave" + phase);
			}
			if (first == a) return;
			if (first == null) {
				if (!has("connect" + next)) {
					transition(server, next);
					mark("connect" + next);
				}
				return;
			}
			if (!has("connect" + next) || first.connection == a.connection)
				throw new AssertionError("Missing fresh connection for A");
			LogUtils.getLogger().info("HOT_REJOIN uuid={} before={} after={}", A_ID, a.getId(), first.getId());
			a = first;
			place(true);
			advance();
			return;
		}
		if (a != first || c != third) throw new AssertionError("A or C changed connection");
		if (next == B_OFFLINE) {
			if (!has("leave" + phase)) {
				verify();
				mark("leave" + phase);
			}
			if (second != null) return;
			mark("detached" + next);
		} else if (phase == B_OFFLINE) {
			if (second == null) return;
			verify();
			if (b == second || b.connection == second.connection || b.getId() == second.getId())
				throw new AssertionError("Expected a fresh player with the same UUID");
			LogUtils.getLogger().info("{}_REJOIN uuid={} before={} after={}", SPLIT ? "SPLIT" : "SHARED",
					B_ID, b.getId(), second.getId());
			b = second;
			place(true);
		} else {
			if (b != second) throw new AssertionError("Lost B at " + phase);
			verify();
			transition(server, next);
		}
		advance();
	}
}
