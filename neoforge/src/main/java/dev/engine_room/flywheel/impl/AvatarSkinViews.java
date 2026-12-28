package dev.engine_room.flywheel.impl;

import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import dev.engine_room.flywheel.api.skin.SkinAvatarUpdate;
import dev.engine_room.flywheel.api.skin.SkinRemoteAvatarUpdate;
import dev.engine_room.flywheel.api.skin.SkinUpdate;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** Eligibility is directional. Never infer a viewer's grant from the player being rendered. */
final class AvatarSkinViews {
	private final boolean observers;
	private final Set<ServerGamePacketListenerImpl> local = Collections.newSetFromMap(new WeakHashMap<>());
	private final Set<ServerGamePacketListenerImpl> remote = Collections.newSetFromMap(new WeakHashMap<>());

	AvatarSkinViews(boolean observers) {
		this.observers = observers;
	}

	void ready(ServerPlayer viewer, boolean others) {
		if (!others) local.add(viewer.connection);
		else if (observers) remote.add(viewer.connection);
	}

	void reset() {
		local.clear();
		remote.clear();
	}

	Map<ServerPlayer, Map<Identifier, Entity>> scan(MinecraftServer server) {
		var views = new IdentityHashMap<ServerPlayer, Map<Identifier, Entity>>();
		var observersByViewer = new IdentityHashMap<ServerPlayer, Map<Identifier, Entity>>();
		var players = server.getPlayerList().getPlayers();
		for (var viewer : players) {
			var connection = viewer.connection;
			if (!local.contains(connection) || !NetworkRegistry.hasChannel(connection, SkinUpdate.TYPE.id())
					|| !NetworkRegistry.hasChannel(connection, SkinAvatarUpdate.TYPE.id())) continue;
			var targets = new HashMap<Identifier, Entity>();
			targets.put(SkinAvatarUpdate.TARGET, viewer);
			views.put(viewer, targets);
			if (observers && remote.contains(connection) && NetworkRegistry.hasChannel(connection, SkinRemoteAvatarUpdate.TYPE.id()))
				observersByViewer.put(viewer, targets);
		}
		if (!observersByViewer.isEmpty()) {
			for (var player : players) {
				if (player.isRemoved() || player.isSpectator() || player.level().getEntity(player.getId()) != player) continue;
				var key = SkinRemoteAvatarUpdate.target(player.getUUID());
				for (var viewer : player.level().getChunkSource().chunkMap.getPlayersWatching(player)) {
					var targets = observersByViewer.get(viewer);
					if (targets != null && viewer != player && viewer.level() == player.level())
						targets.put(key, player);
				}
			}
		}
		return views;
	}

	// Recheck the live tracking edge after SQL and before sending, including same-UUID respawns.
	boolean visible(ServerPlayer viewer, Entity source, Identifier target) {
		if (SkinAvatarUpdate.TARGET.equals(target)) return source == viewer;
		if (!observers || !(source instanceof ServerPlayer player) || player == viewer || player.isRemoved()
				|| player.isSpectator() || !player.getUUID().equals(SkinRemoteAvatarUpdate.player(target))) return false;
		var level = viewer.level();
		return player.level() == level && level.getEntity(player.getId()) == player
				&& level.getChunkSource().chunkMap.getPlayersWatching(player).contains(viewer);
	}
}
