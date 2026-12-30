package dev.engine_room.flywheel.impl;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.BiConsumer;

import com.mojang.logging.LogUtils;

import dev.engine_room.flywheel.api.skin.EntitySkinHost;
import dev.engine_room.flywheel.api.skin.SkinItemMaterialReady;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/** Keep only tracked candidates. Never retain client entities or walk all loaded chunks. */
final class EntitySkinViews {
	private final EntitySkinHost host;
	private final Map<Entity, Identifier> tracked = new IdentityHashMap<>();
	private boolean warned;

	EntitySkinViews(EntitySkinHost host, BiConsumer<ServerPlayer, Entity> untrack) {
		this.host = host;
		var bus = NeoForge.EVENT_BUS;
		bus.addListener(PlayerEvent.StartTracking.class, event -> {
			var source = event.getTarget();
			if (event.getEntity() instanceof ServerPlayer && source.level() instanceof ServerLevel
					&& !tracked.containsKey(source) && host.accepts().test(source))
				tracked.put(source, EntitySkinHost.key(source.getUUID()));
		});
		bus.addListener(PlayerEvent.StopTracking.class, event -> {
			var source = event.getTarget();
			if (!(event.getEntity() instanceof ServerPlayer viewer) || !tracked.containsKey(source)) return;
			untrack.accept(viewer, source);
			if (source.level() instanceof ServerLevel level && !level.getChunkSource().chunkMap.isTrackedByAnyPlayer(source))
				tracked.remove(source);
		});
		bus.addListener(EntityLeaveLevelEvent.class, event -> {
			if (event.getLevel() instanceof ServerLevel) tracked.remove(event.getEntity());
		});
	}

	Map<ServerPlayer, Map<Identifier, Entity>> scan(MinecraftServer server) {
		var views = new IdentityHashMap<ServerPlayer, Map<Identifier, Entity>>();
		tracked.entrySet().removeIf(entry -> {
			var entity = entry.getKey();
			if (entity.isRemoved() || !(entity.level() instanceof ServerLevel level) || level.getServer() != server
					|| level.getEntity(entity.getId()) != entity) return true;
			var observers = level.getChunkSource().chunkMap.getPlayersWatching(entity);
			for (var viewer : observers) {
				if (eligible(viewer, entity)) views.computeIfAbsent(viewer, ignored -> new HashMap<>()).put(entry.getValue(), entity);
			}
			return observers.isEmpty();
		});
		return views;
	}

	private boolean eligible(ServerPlayer viewer, Entity source) {
		if (viewer.isRemoved() || viewer.level() != source.level() || source.isInvisibleTo(viewer)
				|| !SkinItemMaterialReady.receivedFrom(viewer, host.adapter())) return false;
		try {
			return host.visible().test(source, viewer);
		} catch (RuntimeException error) {
			if (!warned) LogUtils.getLogger().warn("Declining protected entity skin after host decision failed for {}", host.adapter(), error);
			warned = true;
			return false;
		}
	}

	boolean visible(ServerPlayer viewer, Entity source, Identifier key) {
		var level = viewer.level();
		return key.equals(tracked.get(source)) && !source.isRemoved() && level.getEntity(source.getId()) == source
				&& level.getChunkSource().chunkMap.getPlayersWatching(source).contains(viewer) && eligible(viewer, source);
	}

	void reset() {
		tracked.clear();
		warned = false;
	}
}
