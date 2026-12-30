package dev.engine_room.flywheel.impl;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

import com.mojang.logging.LogUtils;
import org.jetbrains.annotations.Nullable;

import dev.engine_room.flywheel.api.skin.EntitySkinHost;
import dev.engine_room.flywheel.api.skin.ItemSkinInstance;
import dev.engine_room.flywheel.api.skin.SkinChoices.Option;
import dev.engine_room.flywheel.api.skin.SkinAvatarEffectsReady;
import dev.engine_room.flywheel.api.skin.SkinItemMaterialReady;
import dev.engine_room.flywheel.api.skin.SkinAvatarUpdate;
import dev.engine_room.flywheel.api.skin.SkinModelReference;
import dev.engine_room.flywheel.api.skin.SkinModelUpdate;
import dev.engine_room.flywheel.api.skin.SkinRegistry;
import dev.engine_room.flywheel.api.skin.SkinRegistry.Target;
import dev.engine_room.flywheel.api.skin.SkinRejection;
import dev.engine_room.flywheel.api.skin.SkinRemoteAvatarSwap;
import dev.engine_room.flywheel.api.skin.SkinRemoteAvatarUpdate;
import dev.engine_room.flywheel.api.skin.SkinUpdate;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** Opt-in content or viewer/instance bridge. All mutable session state belongs to the game server thread. */
final class ServerSkinBindings implements SkinDispatch.Adapter<MinecraftServer> {
	private static final long LEASE = TimeUnit.SECONDS.toNanos(15);
	private final Map<Target, Session> sessions = new HashMap<>();
	private final SkinReferences references = new SkinReferences();
	private final ArrayDeque<Target> pending = new ArrayDeque<>();
	private final ArrayDeque<Runnable> deliveries = new ArrayDeque<>();
	private final Identifier adapter;
	private final @Nullable Identifier content;
	private final ItemSkinViews instances;
	private final AvatarSkinViews avatars;
	private final EntitySkinViews entities;
	// A dropped item can return to the same connection after its session entry was discarded.
	private long wireRevision = 1;
	private SkinRegistry registry;
	private boolean resolving;
	private boolean offline;

	private record Lookup(Session session, long sentRevision, @Nullable Option option) {}

	private final class Session {
		final ServerPlayer viewer;
		final ServerGamePacketListenerImpl connection;
		final ServerLevel level;
		Entity source;
		long sourceRevision;
		@Nullable Option option;
		final Identifier target;
		long renewed;
		long sentRevision;
		long retryAfter;
		String failedDigest;
		String unsupportedDigest;
		int failures;
		final SkinReferences.Binding model;

		Session(ServerPlayer player, Identifier target) {
			this.target = target;
			if (instances != null || avatars != null && target.equals(SkinAvatarUpdate.TARGET))
				option = AppearancePreferences.get(player, adapter, target);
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

	ServerSkinBindings(Identifier adapter, @Nullable Identifier content, boolean items, boolean observers) {
		this(adapter, content, items, observers, null);
	}

	ServerSkinBindings(EntitySkinHost host) {
		this(host.adapter(), null, false, true, host);
	}

	private ServerSkinBindings(Identifier adapter, @Nullable Identifier content, boolean items, boolean observers,
			@Nullable EntitySkinHost host) {
		this.adapter = adapter;
		entities = host == null ? null : new EntitySkinViews(host, this::untrack);
		this.content = content;
		avatars = SkinAvatarUpdate.ADAPTER.equals(adapter) ? new AvatarSkinViews(observers) : null;
		instances = items ? new ItemSkinViews(adapter, content, observers) : null;
	}

	boolean handles(Identifier id) {
		return adapter.equals(id);
	}

	boolean offers(Identifier requested, Identifier item, boolean self) {
		return adapter.equals(requested) && (self ? avatars != null && SkinAvatarUpdate.TARGET.equals(item)
				: instances != null && (content == null || content.equals(item)));
	}

	boolean owns(ServerPlayer viewer, Identifier target) {
		return instances != null && instances.visible(viewer, viewer, target);
	}

	void choose(ServerPlayer viewer, Identifier target, Identifier item, @Nullable Option option) {
		var id = new Target(viewer.getUUID(), target.toString());
		AppearancePreferences.set(viewer, adapter, target, item, option);
		var state = sessions.get(id);
		if (state == null || !state.current(viewer)) return;
		state.option = option;
		state.sourceRevision = 0;
		state.unsupportedDigest = null;
		state.resetFailures();
		if (option == null) clear(viewer, state);
		if (!pending.contains(id)) pending.addFirst(id);
	}

	void start(SkinRegistry registry) {
		if (instances != null) instances.start();
		this.registry = registry;
	}

	void avatarReady(ServerPlayer player, boolean remote) {
		if (avatars != null) avatars.ready(player, remote);
	}

	void untrack(ServerPlayer viewer, Entity subject) {
		var target = entities != null ? EntitySkinHost.key(subject.getUUID()) : SkinRemoteAvatarUpdate.target(subject.getUUID());
		var id = new Target(viewer.getUUID(), target.toString());
		var state = sessions.get(id);
		if (state == null || state.connection != viewer.connection || state.source != subject) return;
		sessions.remove(id);
		clear(viewer, state);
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

	void scan(MinecraftServer server) {
		var online = new HashSet<Target>();
		var views = entities != null ? entities.scan(server) : avatars != null ? avatars.scan(server)
				: instances == null ? null : instances.scan(server);
		boolean refill = pending.isEmpty() && !resolving && deliveries.isEmpty();
		for (var player : server.getPlayerList().getPlayers()) {
			// Both install and clear must be supported before issuing any lookup.
			if (avatars == null && (!NetworkRegistry.hasChannel(player.connection, SkinModelUpdate.TYPE.id())
					|| !NetworkRegistry.hasChannel(player.connection, SkinUpdate.TYPE.id()))) continue;
			// Display hosts were introduced with the per-adapter handshake. Older clients may
			// support FWS1 elsewhere without having a renderer for this weapon.
			if (instances != null && ItemSkinInstance.displays(adapter) && !SkinItemMaterialReady.receivedFrom(player, adapter)) continue;
			Map<Identifier, Entity> visible = views == null ? Map.of(content, player) : views.getOrDefault(player, Map.of());
			for (var entry : visible.entrySet()) {
				var target = entry.getKey();
				var id = new Target(player.getUUID(), target.toString());
				online.add(id);
				var state = sessions.get(id);
				if (state == null || !state.current(player) || ((avatars != null || entities != null) && state.source != entry.getValue())) {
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

	@Override
	public boolean deliverOne() {
		var action = deliveries.poll();
		if (action == null) return false;
		action.run();
		return true;
	}

	@Override
	public boolean resolving() {
		return resolving;
	}

	@Override
	public boolean startPage(MinecraftServer server) {
		if (resolving || !deliveries.isEmpty() || pending.isEmpty()) return false;
		var snapshot = new HashMap<Target, Lookup>();
		var installed = new HashMap<Target, String>();
		var options = new HashMap<Target, Option>();
		while (snapshot.size() < SkinRegistry.PAGE && !pending.isEmpty()) {
			var id = pending.remove();
			var state = sessions.get(id);
			if (state == null) continue;
			snapshot.put(id, new Lookup(state, state.sentRevision, state.option));
			if (state.option != null) options.put(id, state.option);
			// Still poll grants and revisions, but avoid loading the same unsupported blob each page.
			if (state.unsupportedDigest != null && (avatars != null ? SkinAvatarEffectsReady.receivedFrom(state.viewer)
					: SkinItemMaterialReady.receivedFrom(state.viewer, adapter)))
				state.unsupportedDigest = null;
			installed.put(id, state.unsupportedDigest != null ? state.unsupportedDigest :
					state.backingOff(System.nanoTime()) ? state.failedDigest : state.model.digest());
		}
		if (snapshot.isEmpty()) return false;

		var source = registry;
		resolving = true;
		source.resolveTargets(adapter.toString(), installed, options).whenCompleteAsync((page, error) -> {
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
				var lookup = snapshot.get(id);
				var state = lookup.session();
				if (sessions.get(id) != state || lookup.option() != state.option || row.revision() < state.sourceRevision ||
						!state.current(server.getPlayerList().getPlayer(id.subject()))) continue;
				state.sourceRevision = row.revision();
				state.renewed = now;
				if (!Objects.equals(state.unsupportedDigest, row.digest())) state.unsupportedDigest = null;
				if (state.failedDigest != null && (!state.failedDigest.equals(row.digest()) ||
						(!state.model.digest().isEmpty() && now - state.retryAfter > LEASE))) state.resetFailures();
				if (state.backingOff(now) || Objects.equals(state.model.digest(), Objects.requireNonNullElse(row.digest(), ""))) continue;
				if (state.model.digest().isEmpty() && row.asset() == null) continue;
				deliveries.add(() -> deliver(server, id, lookup, row));
			}
		}, server);
		return true;
	}

	private void deliver(MinecraftServer server, Target id, Lookup lookup, SkinRegistry.Resolved row) {
		var state = lookup.session();
		var player = server.getPlayerList().getPlayer(row.subject());
		if (!state.current(player) || !state.connection.isAcceptingMessages() || sessions.get(id) != state || lookup.option() != state.option ||
				(state.backingOff(System.nanoTime()) && state.failedDigest.equals(row.digest()))) return;
		// The item may have changed hands or the player may have moved while SQL was in flight.
		if (row.asset() != null && (avatars != null ? !SkinAvatarEffectsReady.supports(player, row.asset())
				: !SkinItemMaterialReady.supports(player, adapter, row.asset()))) {
			clear(player, state);
			state.unsupportedDigest = row.digest();
			return;
		}
		if (row.asset() == null || row.asset().isAvatar() != (avatars != null) || System.nanoTime() - state.renewed > LEASE ||
				(avatars != null && !avatars.visible(player, state.source, state.target)) ||
				(entities != null && !entities.visible(player, state.source, state.target)) ||
				(instances != null && !instances.visible(player, state.source, state.target))) {
			clear(player, state);
			return;
		}
		long revision = ++wireRevision;
		boolean sent;
		if (avatars != null && SkinAvatarUpdate.TARGET.equals(state.target)) {
			sent = new SkinAvatarUpdate(adapter, state.target, revision, row.asset()).sendTo(player);
		} else if (state.model.canReference(row.digest()) &&
				new SkinModelReference(adapter, state.target, revision, row.digest()).sendTo(player)) {
			sent = true;
		} else if (avatars != null) {
			var update = new SkinRemoteAvatarUpdate(adapter, state.target, revision, row.asset());
			// A rejection or lease expiry during SQL invalidates the previous delivery, even on the same connection.
			boolean swap = lookup.sentRevision() > 0 && lookup.sentRevision() == state.sentRevision
					&& state.model.digest().equals(row.previousDigest());
			sent = (swap && new SkinRemoteAvatarSwap(state.sentRevision, update).sendTo(player)) || update.sendTo(player);
		} else {
			sent = new SkinModelUpdate(adapter, state.target, revision, row.asset()).sendTo(player);
		}
		if (sent) {
			state.model.sent(row.digest());
			state.sentRevision = revision;
			LogUtils.getLogger().debug("Registry applied {} revision {}", state.target, row.revision());
		}
	}

	private void clear(@Nullable ServerPlayer player, Session state) {
		if (state.model.digest().isEmpty()) return;
		// Retire the old count even on disconnect. Never send its clear to a replacement connection.
		if (player != null && state.connection == player.connection && state.connection.isAcceptingMessages())
			new SkinUpdate(adapter, state.target, ++wireRevision, null, null).sendTo(player);
		state.model.release();
		state.sentRevision = 0;
		state.resetFailures();
	}

	void stop() {
		registry = null;
		resolving = offline = false;
		if (instances != null) instances.reset();
		if (entities != null) entities.reset();
		sessions.clear();
		if (avatars != null) avatars.reset();
		references.clear();
		pending.clear();
		deliveries.clear();
	}
}
