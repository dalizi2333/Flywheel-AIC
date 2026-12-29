package dev.engine_room.flywheel.protectedprobe;

import static dev.engine_room.flywheel.protectedprobe.ClusterFixture.SUBJECT_A;
import static dev.engine_room.flywheel.protectedprobe.ClusterFixture.SUBJECT_B;
import static dev.engine_room.flywheel.protectedprobe.Probe.*;

import java.lang.ref.WeakReference;
import java.util.Map;

import com.mojang.logging.LogUtils;

import dev.engine_room.flywheel.api.skin.SkinRegistry;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Same accounts and bindings, independent server processes and client connections. */
final class ClusterServer {
	private static long pages, completed;
	private static int lastMask;
	private static boolean invalid;
	private final boolean second = Boolean.parseBoolean(System.getenv("FW_PROBE_SECOND"));
	private final String name = second ? "second" : "server";
	private final InventoryHandoff relay = HANDOFF ? new InventoryHandoff() : null;
	private int phase = second ? 3 : 0;
	private int[] sizes;
	private ServerPlayer first, other;
	private WeakReference<ServerGamePacketListenerImpl> oldA, oldB;
	private boolean started, paired, leaving, idleVerified, finished, awaitingWriter;
	private int emptyTicks;
	private long baseline, drained;

	ClusterServer() {
		if (HANDOFF) NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> {
			if (event.getEntity() instanceof ServerPlayer player && (phase == 2 || phase == 5)
					&& !finished && paired && has("next" + phase)) {
				try {
					relay.depart(player, phase);
				} catch (Exception | AssertionError error) {
					finished = true;
					fail(name, error);
				}
			}
		});
		NeoForge.EVENT_BUS.addListener(ServerStartedEvent.class, event -> started = true);
		NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> {
			if (!started || finished) return;
			try {
				step(event.getServer());
			} catch (Exception | AssertionError error) {
				finished = true;
				fail(name, error);
				event.getServer().halt(false);
			}
		});
	}

	// This callback runs on the registry worker. A partial page at login or logout cannot
	// satisfy a phase, but even there B must have a real binding and get no digest or body.
	static synchronized void resolved(Map<SkinRegistry.Target, SkinRegistry.Resolved> rows) {
		completed++;
		if (HANDOFF_AVATAR) {
			CombinedLookup.resolved(rows);
			return;
		}
		int mask = 0;
		for (var entry : rows.entrySet()) {
			var key = entry.getKey();
			var row = entry.getValue();
			boolean x = key.target().equals(TARGET.toString());
			boolean a = key.subject().equals(SUBJECT_A);
			invalid |= !x && (!TWO_GUNS || !key.target().equals(OTHER.toString())) || !a && !key.subject().equals(SUBJECT_B)
					|| !key.subject().equals(row.subject()) || row.revision() != 1;
			if (row.digest() == null) invalid |= row.asset() != null;
			else {
				invalid |= !a || !row.digest().equals(x ? HASH_X : HASH_Y);
				mask |= x ? 1 : 2;
			}
		}
		if (rows.size() == (TWO_GUNS ? 4 : 2)) {
			pages++;
			lastMask = mask;
		}
	}

	private void step(MinecraftServer server) throws Exception {
		Receipt.assertNotSent(B);
		if (sizes == null) {
			if (second && !has("server.ready")) return;
			sizes = ClusterFixture.prepare(second);
			mark(name + ".ready");
		}
		var players = server.getPlayerList();
		var a = players.getPlayerByName(A);
		var b = players.getPlayerByName(B);
		if (players.getPlayerCount() != (a == null ? 0 : 1) + (b == null ? 0 : 1))
			throw new AssertionError("Unexpected account on " + name);
		if (phase > LAST) {
			if (a != null || b != null) throw new AssertionError("Unexpected S2 reconnect");
			if (has("server.pass")) {
				quiet(5);
				finish(server);
			}
			return;
		}
		if (!paired) {
			if (phase != 0 && !has("detached" + phase)) {
				if (a != null || b != null) throw new AssertionError("Connected before handover");
				// While S2 is serving the same accounts, S1 must not poll or send for its old viewers.
				if (phase == 6 && !idleVerified && has("phase5")) {
					quiet(2);
					idleVerified = true;
				}
				return;
			}
			if (a == null || b == null) return;
			if (first == null) {
				if (phase == 6 && (!idleVerified || a.connection == oldA.get() || b.connection == oldB.get()))
					throw new AssertionError("Expected an idle S1 followed by two fresh connections");
				ClusterFixture.join(first = a, other = b, phase);
			}
			if (first != a || other != b) throw new AssertionError("Replaced a connection before pairing");
			if (!ClusterFixture.watching(a, b, phase)) return;
			LogUtils.getLogger().info("PROTECTED_CLUSTER_PAIR {} phase={} A={} B={} channels=true mutual=true restored={}",
					name, phase, a.getUUID(), b.getUUID(), phase == 6);
			paired = true;
			begin(phase);
			return;
		}

		if (awaitingWriter) {
			if (a != first || b != other) throw new AssertionError("Lost a viewer during grant change");
			if (has("changed" + (phase + 1))) {
				awaitingWriter = false;
				begin(phase + 1);
			}
			return;
		}
		boolean next = has("next" + phase);
		boolean end = phase == 2 || phase == 5 || phase == LAST;
		if (!next || !end) {
			if (a != first || b != other || !ClusterFixture.watching(a, b, phase))
				throw new AssertionError("Lost pair during phase " + phase);
			if (!next) return;
			audit(phase);
			if (HANDOFF && phase == 3) {
				InventoryHandoff.useAmmo(a);
				GunTransfer.drop(a, b);
			}
			if (HANDOFF && phase == 4) GunTransfer.pickup(a, b);
			// The operator runs outside both games. Never block a server tick on its process.
			awaitingWriter = true;
			mark("change" + (phase + 1));
			return;
		}

		// A must leave first. Otherwise losing the tracked holder can cause a legitimate clear.
		if (a != null) {
			if (a != first || b != other || leaving) throw new AssertionError("Wrong departure order");
			return;
		}
		if (!leaving) {
			if (b != other) throw new AssertionError("B left before the departure barrier");
			leaving = true;
			mark("leftA" + phase);
		}
		if (b != null) {
			if (b != other) throw new AssertionError("B connection changed");
			return;
		}
		// Leave at least one complete production polling interval with neither UUID online.
		if (++emptyTicks < 21) return;
		if (first.connection.isAcceptingMessages() || other.connection.isAcceptingMessages())
			throw new AssertionError("A stale server connection is still open");
		if (phase == LAST) {
			if (!has(A + ".pass") || !has(B + ".pass")) return;
			audit(phase);
			finish(server);
			return;
		}
		audit(phase);
		if (HANDOFF) relay.publish(server, phase);
		if (phase == 2) {
			oldA = new WeakReference<>(first.connection);
			oldB = new WeakReference<>(other.connection);
		}
		first = other = null;
		paired = leaving = false;
		emptyTicks = 0;
		synchronized (ClusterServer.class) {
			drained = completed;
		}
		mark("detached" + (phase + 1));
		phase = second ? LAST + 1 : 6;
	}

	private void quiet(int step) {
		synchronized (ClusterServer.class) {
			if (invalid || completed != drained) throw new AssertionError("Lookup after server drained");
		}
		check(step, TARGET, 1, sizes[0]);
		if (OTHER != null) check(step, OTHER, 2, sizes[1]);
		LogUtils.getLogger().info("PROTECTED_CLUSTER_IDLE {} noLookups=true noPackets=true", name);
	}

	private void begin(int step) {
		phase = step;
		synchronized (ClusterServer.class) {
			baseline = pages;
			if (HANDOFF_AVATAR) CombinedLookup.reset();
		}
		mark("phase" + phase);
	}

	private void audit(int step) throws Exception {
		if (REALMS) ClusterFixture.verifyRealms(step);
		synchronized (ClusterServer.class) {
			if (HANDOFF_AVATAR) CombinedLookup.verify(step, (MASK[step] & 1) != 0, (MASK[step] & 2) != 0, false);
			else if (invalid || pages <= baseline || lastMask != MASK[step])
				throw new AssertionError("Expected all bindings and A mask " + MASK[step] + " at " + step
						+ ", got mask " + lastMask + ", full pages=" + (pages - baseline) + ", invalid=" + invalid);
		}
		check(step, TARGET, 1, sizes[0]);
		if (OTHER != null) check(step, OTHER, 2, sizes[1]);
		Receipt.assertNotSent(B);
		if (HANDOFF) {
			if (Receipt.sentReferences(A) != 0) throw new AssertionError("Unexpected cross-server reference");
			LogUtils.getLogger().info("HANDOFF_PHASE {} phase={} grant={} models={} clears={} Bbytes=0",
					name, step, MASK[step], Receipt.sentModels(A), Receipt.sentClears(A));
			return;
		}
		LogUtils.getLogger().info("PROTECTED_CLUSTER_PHASE {} phase={} bindings=4 mask={} Bdenied=2 X={}/{} Y={}/{}",
				name, step, MASK[step], Receipt.sentModels(A, TARGET), Receipt.sentClears(A, TARGET),
				Receipt.sentModels(A, OTHER), Receipt.sentClears(A, OTHER));
	}

	private void check(int step, Identifier key, int bit, int size) {
		int models = 0, clears = 0;
		for (int i = 0; i <= step; i++) {
			if (second != (i >= 3 && i <= 5)) continue;
			int before = i == 0 || i == 3 || i == 6 ? 0 : MASK[i - 1];
			if ((before & bit) == (MASK[i] & bit)) continue;
			if ((MASK[i] & bit) != 0) models++;
			else clears++;
		}
		if (Receipt.sentModels(A, key) != models || Receipt.sentClears(A, key) != clears ||
				Receipt.sentBytes(A, key) != (long) models * size ||
				!Receipt.sentDigest(A, key).equals(models == 0 ? "none" : hash(key)))
			throw new AssertionError("Wrong A sends at " + step + " for " + key + ", expected " + models + "/" + clears
					+ ", got " + Receipt.sentModels(A, key) + "/" + Receipt.sentClears(A, key));
	}

	private void finish(MinecraftServer server) throws Exception {
		if (HANDOFF) InventoryHandoff.finish(server, second, first, other);
		LogUtils.getLogger().info("PROTECTED_SERVER_PASS {} A models={} bytes={} clears={} B models=0 bytes=0 clears=0",
				name, Receipt.sentModels(A), Receipt.sentBytes(A), Receipt.sentClears(A));
		finished = true;
		mark(name + ".pass");
		server.halt(false);
	}
}
