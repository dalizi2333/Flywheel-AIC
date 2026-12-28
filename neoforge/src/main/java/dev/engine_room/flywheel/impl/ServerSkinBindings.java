package dev.engine_room.flywheel.impl;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import com.mojang.logging.LogUtils;

import dev.engine_room.flywheel.api.skin.SkinModelUpdate;
import dev.engine_room.flywheel.api.skin.SkinRegistry;
import dev.engine_room.flywheel.api.skin.SkinUpdate;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** Opt-in one-target bridge. All mutable session state belongs to the game server thread. */
final class ServerSkinBindings {
	private static final long LEASE = TimeUnit.SECONDS.toNanos(15);
	private final Map<UUID, Session> sessions = new HashMap<>();
	private final ArrayDeque<UUID> pending = new ArrayDeque<>();
	private final ArrayDeque<Runnable> deliveries = new ArrayDeque<>();
	private final Identifier adapter;
	private final Identifier target;
	private SkinRegistry registry;
	private boolean resolving;
	private boolean offline;
	private int ticks;

	private static final class Session {
		final Object connection;
		long sourceRevision;
		long wireRevision = 1;
		long renewed;
		String digest = "";

		Session(ServerPlayer player) {
			connection = player.connection;
		}
	}

	private ServerSkinBindings() {
		adapter = configuredId("FW_ADAPTER", 128);
		target = configuredId("FW_TARGET", 192);
	}

	private static Identifier configuredId(String name, int max) {
		var value = System.getenv(name);
		if (value == null || value.length() > max || value.indexOf(':') <= 0 || value.endsWith(":"))
			throw new IllegalArgumentException("Invalid " + name);
		return Identifier.parse(value);
	}

	static void install() {
		if (System.getenv("FW_PG_HOST") == null) {
			SessionSkinDemo.install();
			return;
		}
		var bridge = new ServerSkinBindings();
		var bus = NeoForge.EVENT_BUS;
		bus.addListener(ServerStartedEvent.class, event -> {
			bridge.registry = SkinRegistry.postgres();
			LogUtils.getLogger().info("Flywheel-AIC asset service started (PostgreSQL)");
		});
		bus.addListener(ServerTickEvent.Post.class, event -> bridge.tick(event.getServer()));
		bus.addListener(ServerStoppingEvent.class, event -> bridge.stop());
	}

	private void tick(MinecraftServer server) {
		if (registry == null) return;
		if (ticks++ % 20 == 0) {
			var online = new HashSet<UUID>();
			boolean refill = pending.isEmpty() && !resolving && deliveries.isEmpty();
			for (var player : server.getPlayerList().getPlayers()) {
				// Both install and clear must be supported before issuing any lookup.
				if (!NetworkRegistry.hasChannel(player.connection, SkinModelUpdate.TYPE.id()) ||
						!NetworkRegistry.hasChannel(player.connection, SkinUpdate.TYPE.id())) continue;
				var id = player.getUUID();
				online.add(id);
				var state = sessions.get(id);
				if (state == null || state.connection != player.connection) {
					state = new Session(player);
					sessions.put(id, state);
				}
				if (!state.digest.isEmpty() && System.nanoTime() - state.renewed > LEASE) clear(player, state);
				if (refill) pending.add(id);
			}
			sessions.keySet().retainAll(online);
		}
		// Unchanged entries do not consume the packet budget.
		for (int i = 0; i < 4 && !deliveries.isEmpty(); ++i) deliveries.remove().run();
		if (resolving || !deliveries.isEmpty() || pending.isEmpty()) return;
		var snapshot = new HashMap<UUID, Session>();
		var installed = new HashMap<UUID, String>();
		while (snapshot.size() < SkinRegistry.PAGE && !pending.isEmpty()) {
			var id = pending.remove();
			var state = sessions.get(id);
			if (state == null) continue;
			snapshot.put(id, state);
			installed.put(id, state.digest);
		}
		if (snapshot.isEmpty()) return;

		var source = registry;
		resolving = true;
		source.resolve(adapter.toString(), target.toString(), installed).whenCompleteAsync((page, error) -> {
			if (registry != source) return;
			resolving = false;
			if (error != null) {
				if (!offline) LogUtils.getLogger().warn("Asset registry unavailable, existing bindings will expire", error);
				offline = true;
				return;
			}
			offline = false;
			long now = System.nanoTime();
			for (var row : page) {
				var state = snapshot.get(row.subject());
				if (sessions.get(row.subject()) != state || row.revision() < state.sourceRevision) continue;
				state.sourceRevision = row.revision();
				state.renewed = now;
				if (Objects.equals(state.digest, Objects.requireNonNullElse(row.digest(), ""))) continue;
				if (state.digest.isEmpty() && row.asset() == null) continue;
				deliveries.add(() -> deliver(server, state, row));
			}
		}, server);
	}

	private void deliver(MinecraftServer server, Session state, SkinRegistry.Resolved row) {
		var player = server.getPlayerList().getPlayer(row.subject());
		if (player == null || player.connection != state.connection || sessions.get(row.subject()) != state) return;
		if (row.asset() == null || System.nanoTime() - state.renewed > LEASE) {
			clear(player, state);
			return;
		}
		if (new SkinModelUpdate(adapter, target, ++state.wireRevision, row.asset()).sendTo(player)) {
			state.digest = row.digest();
			LogUtils.getLogger().debug("Registry applied {} revision {}", target, row.revision());
		}
	}

	private void clear(ServerPlayer player, Session state) {
		if (state.digest.isEmpty()) return;
		new SkinUpdate(adapter, target, ++state.wireRevision, null, null).sendTo(player);
		state.digest = "";
	}

	private void stop() {
		if (registry != null) registry.close();
		registry = null;
		resolving = offline = false;
		ticks = 0;
		sessions.clear();
		pending.clear();
		deliveries.clear();
	}
}
