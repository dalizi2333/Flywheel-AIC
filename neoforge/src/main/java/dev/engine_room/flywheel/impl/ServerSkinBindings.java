package dev.engine_room.flywheel.impl;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.TimeUnit;

import com.mojang.logging.LogUtils;
import org.jetbrains.annotations.Nullable;

import dev.engine_room.flywheel.api.skin.SkinAvatarUpdate;
import dev.engine_room.flywheel.api.skin.SkinModelReference;
import dev.engine_room.flywheel.api.skin.SkinModelUpdate;
import dev.engine_room.flywheel.api.skin.SkinRegistry;
import dev.engine_room.flywheel.api.skin.SkinRegistry.Target;
import dev.engine_room.flywheel.api.skin.SkinRejection;
import dev.engine_room.flywheel.api.skin.SkinUpdate;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** Opt-in content or viewer/instance bridge. All mutable session state belongs to the game server thread. */
final class ServerSkinBindings {
	private static final long LEASE = TimeUnit.SECONDS.toNanos(15);
	private final Map<Target, Session> sessions = new HashMap<>();
	private final SkinReferences references = new SkinReferences();
	private final ArrayDeque<Target> pending = new ArrayDeque<>();
	private final ArrayDeque<Runnable> deliveries = new ArrayDeque<>();
	private final Identifier adapter;
	private final Identifier content;
	private final ItemSkinViews instances;
	private final boolean avatars;
	private final Set<ServerGamePacketListenerImpl> avatarReceivers = Collections.newSetFromMap(new WeakHashMap<>());
	// A dropped item can return to the same connection after its session entry was discarded.
	private long wireRevision = 1;
	private SkinRegistry registry;
	private boolean resolving;
	private boolean offline;
	private int ticks;

	private final class Session {
		final ServerPlayer viewer;
		final ServerGamePacketListenerImpl connection;
		final ServerLevel level;
		Entity source;
		long sourceRevision;
		final Identifier target;
		long renewed;
		long sentRevision;
		long retryAfter;
		String failedDigest;
		int failures;
		final SkinReferences.Binding model;

		Session(ServerPlayer player, Identifier target) {
			this.target = target;
			viewer = player;
			connection = player.connection;
			model = references.new Binding(connection);
			level = player.level();
		}

		// Keep polling authorization while backing off downloads of just the rejected content.
		boolean backingOff(long now) {
			return failedDigest != null && now - retryAfter < 0;
		}

		void resetFailures() {
			failedDigest = null;
			failures = 0;
		}

		boolean current(ServerPlayer player) {
			return player == viewer && player.connection == connection && player.level() == level;
		}
	}

	private ServerSkinBindings() {
		adapter = configuredId("FW_ADAPTER", 128);
		content = configuredId("FW_TARGET", 192);
		avatars = SkinAvatarUpdate.ADAPTER.equals(adapter);
		boolean items = flag("FW_ITEM_INSTANCES", false);
		if (avatars && (items || !SkinAvatarUpdate.TARGET.equals(content)))
			throw new IllegalArgumentException("ysm:avatar requires FW_TARGET=ysm:active and FW_ITEM_INSTANCES=false");
		instances = items
				? new ItemSkinViews(adapter, content, flag("FW_ITEM_OBSERVERS", true)) : null;
	}

	private static boolean flag(String name, boolean fallback) {
		return switch (System.getenv().getOrDefault(name, Boolean.toString(fallback))) {
			case "true" -> true;
			case "false" -> false;
			default -> throw new IllegalArgumentException("Expected true or false for " + name);
		};
	}

	private static Identifier configuredId(String name, int max) {
		var value = System.getenv(name);
		if (value == null || value.length() > max || value.indexOf(':') <= 0 || value.endsWith(":"))
			throw new IllegalArgumentException("Invalid " + name);
		return Identifier.parse(value);
	}

	static ServerSkinBindings install() {
		if (System.getenv("FW_PG_HOST") == null) {
			SessionSkinDemo.install();
			return null;
		}
		var bridge = new ServerSkinBindings();
		var bus = NeoForge.EVENT_BUS;
		bus.addListener(ServerStartedEvent.class, event -> {
			bridge.registry = SkinRegistry.postgres();
			LogUtils.getLogger().info("Flywheel-AIC asset service started (PostgreSQL)");
		});
		bus.addListener(ServerTickEvent.Post.class, event -> bridge.tick(event.getServer()));
		bus.addListener(ServerStoppingEvent.class, event -> bridge.stop());
		return bridge;
	}

	// A capability belongs to a connection, never to a UUID. It grants no access by itself.
	void avatarReady(ServerPlayer player) {
		if (avatars) avatarReceivers.add(player.connection);
	}

	// This can only forget the sender's last delivery. Retries must pass the normal database and visibility checks.
	void rejected(ServerPlayer player, SkinRejection receipt) {
		if (!adapter.equals(receipt.adapter()) || receipt.revision() < 1) return;
		var state = sessions.get(new Target(player.getUUID(), receipt.target().toString()));
		if (state == null || !state.current(player) || state.sentRevision != receipt.revision() || state.model.digest().isEmpty()) return;
		state.failedDigest = state.model.digest();
		state.model.rejected();
		state.sentRevision = 0;
		state.failures = Math.min(5, state.failures + 1);
		long delay = 1L << state.failures;
		state.retryAfter = System.nanoTime() + TimeUnit.SECONDS.toNanos(delay);
		LogUtils.getLogger().debug("Rejected skin delivery revision {}, retry in {} s", receipt.revision(), delay);
	}

	private void tick(MinecraftServer server) {
		if (registry == null) return;
		if (ticks++ % 20 == 0) {
			var online = new HashSet<Target>();
			var views = instances == null ? null : instances.scan(server);
			boolean refill = pending.isEmpty() && !resolving && deliveries.isEmpty();
			for (var player : server.getPlayerList().getPlayers()) {
				// Both install and clear must be supported before issuing any lookup.
				if (avatars && !avatarReceivers.contains(player.connection)) continue;
				if (!NetworkRegistry.hasChannel(player.connection, avatars ? SkinAvatarUpdate.TYPE.id() : SkinModelUpdate.TYPE.id()) ||
						!NetworkRegistry.hasChannel(player.connection, SkinUpdate.TYPE.id())) continue;
				Map<Identifier, Entity> visible = views == null ? Map.of(content, player) : views.getOrDefault(player, Map.of());
				for (var entry : visible.entrySet()) {
					var target = entry.getKey();
					var id = new Target(player.getUUID(), target.toString());
					online.add(id);
					var state = sessions.get(id);
					if (state == null || !state.current(player)) {
						if (state != null) clear(player, state);
						state = new Session(player, target);
						sessions.put(id, state);
					}
					state.source = entry.getValue();
					if (!state.model.digest().isEmpty() && System.nanoTime() - state.renewed > LEASE) clear(player, state);
					if (refill) pending.add(id);
				}
			}
			sessions.entrySet().removeIf(entry -> {
				if (online.contains(entry.getKey())) return false;
				var player = server.getPlayerList().getPlayer(entry.getKey().subject());
				clear(player, entry.getValue());
				return true;
			});
		}
		// Unchanged entries do not consume the packet budget.
		for (int i = 0; i < 4 && !deliveries.isEmpty(); ++i) deliveries.remove().run();
		if (resolving || !deliveries.isEmpty() || pending.isEmpty()) return;
		var snapshot = new HashMap<Target, Session>();
		var installed = new HashMap<Target, String>();
		while (snapshot.size() < SkinRegistry.PAGE && !pending.isEmpty()) {
			var id = pending.remove();
			var state = sessions.get(id);
			if (state == null) continue;
			snapshot.put(id, state);
			installed.put(id, state.backingOff(System.nanoTime()) ? state.failedDigest : state.model.digest());
		}
		if (snapshot.isEmpty()) return;

		var source = registry;
		resolving = true;
		source.resolveTargets(adapter.toString(), installed).whenCompleteAsync((page, error) -> {
			if (registry != source) return;
			resolving = false;
			if (error != null) {
				if (!offline) LogUtils.getLogger().warn("Asset registry unavailable, existing bindings will expire", error);
				offline = true;
				return;
			}
			offline = false;
			long now = System.nanoTime();
			for (var entry : page.entrySet()) {
				var id = entry.getKey();
				var row = entry.getValue();
				var state = snapshot.get(id);
				if (sessions.get(id) != state || row.revision() < state.sourceRevision ||
						!state.current(server.getPlayerList().getPlayer(id.subject()))) continue;
				state.sourceRevision = row.revision();
				state.renewed = now;
				if (state.failedDigest != null && (!state.failedDigest.equals(row.digest()) ||
						(!state.model.digest().isEmpty() && now - state.retryAfter > LEASE))) state.resetFailures();
				if (state.backingOff(now) || Objects.equals(state.model.digest(), Objects.requireNonNullElse(row.digest(), ""))) continue;
				if (state.model.digest().isEmpty() && row.asset() == null) continue;
				deliveries.add(() -> deliver(server, id, state, row));
			}
		}, server);
	}

	private void deliver(MinecraftServer server, Target id, Session state, SkinRegistry.Resolved row) {
		var player = server.getPlayerList().getPlayer(row.subject());
		if (!state.current(player) || sessions.get(id) != state ||
				(state.backingOff(System.nanoTime()) && state.failedDigest.equals(row.digest()))) return;
		// The item may have changed hands while the database page was in flight.
		if (row.asset() == null || row.asset().isAvatar() != avatars || System.nanoTime() - state.renewed > LEASE ||
				(instances != null && !instances.visible(player, state.source, state.target))) {
			clear(player, state);
			return;
		}
		long revision = ++wireRevision;
		boolean sent = avatars
				? new SkinAvatarUpdate(adapter, state.target, revision, row.asset()).sendTo(player)
				: (state.model.canReference(row.digest()) &&
						new SkinModelReference(adapter, state.target, revision, row.digest()).sendTo(player))
						|| new SkinModelUpdate(adapter, state.target, revision, row.asset()).sendTo(player);
		if (sent) {
			state.model.sent(row.digest());
			state.sentRevision = revision;
			LogUtils.getLogger().debug("Registry applied {} revision {}", state.target, row.revision());
		}
	}

	private void clear(@Nullable ServerPlayer player, Session state) {
		if (state.model.digest().isEmpty()) return;
		// Retire the old count even on disconnect. Never send its clear to a replacement connection.
		if (player != null && state.connection == player.connection)
			new SkinUpdate(adapter, state.target, ++wireRevision, null, null).sendTo(player);
		state.model.release();
		state.sentRevision = 0;
		state.resetFailures();
	}

	private void stop() {
		if (registry != null) registry.close();
		registry = null;
		resolving = offline = false;
		ticks = 0;
		if (instances != null) instances.reset();
		sessions.clear();
		avatarReceivers.clear();
		references.clear();
		pending.clear();
		deliveries.clear();
	}
}
