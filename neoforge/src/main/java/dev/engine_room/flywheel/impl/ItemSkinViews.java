package dev.engine_room.flywheel.impl;

import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

import org.jetbrains.annotations.Nullable;

import dev.engine_room.flywheel.api.skin.ItemSkinInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/** Server-thread visibility only. A visible instance still needs the viewer's own binding and grant. */
final class ItemSkinViews {
	private final Identifier adapter;
	private final @Nullable Identifier content;
	private final boolean observers;
	private final Set<ItemEntity> drops = Collections.newSetFromMap(new IdentityHashMap<>());

	ItemSkinViews(Identifier adapter, @Nullable Identifier content, boolean observers) {
		this.adapter = adapter;
		this.content = content;
		this.observers = observers;
		if (!observers) return;
		// Track by entity identity. The stack may change in place or already be empty on pickup.
		var bus = NeoForge.EVENT_BUS;
		bus.addListener(PlayerEvent.StartTracking.class, event -> {
			if (event.getEntity() instanceof ServerPlayer && event.getTarget() instanceof ItemEntity item)
				drops.add(item);
		});
		bus.addListener(PlayerEvent.StopTracking.class, event -> {
			if (event.getTarget() instanceof ItemEntity item && item.level() instanceof ServerLevel level
					&& !level.getChunkSource().chunkMap.isTrackedByAnyPlayer(item)) drops.remove(item);
		});
		bus.addListener(EntityLeaveLevelEvent.class, event -> {
			if (event.getLevel() instanceof ServerLevel && event.getEntity() instanceof ItemEntity item) drops.remove(item);
		});
	}

	void reset() {
		drops.clear();
	}

	Map<ServerPlayer, Map<Identifier, Entity>> scan(MinecraftServer server) {
		var views = new IdentityHashMap<ServerPlayer, Map<Identifier, Entity>>();
		for (var player : server.getPlayerList().getPlayers()) {
			var inventory = player.getInventory();
			for (int i = 0; i < inventory.getContainerSize(); i++) {
				var key = target(inventory.getItem(i));
				if (key != null) add(views, player, key, player);
			}
			if (observers && !player.isSpectator()) {
				expose(views, player, player.getMainHandItem());
				expose(views, player, player.getOffhandItem());
			}
		}
		for (var item : drops) expose(views, item, item.getItem());
		for (var view : views.values()) view.values().removeIf(source -> source == null);
		return views;
	}

	private @Nullable Identifier target(ItemStack stack) {
		if (!ItemSkinInstance.marked(stack)) return null;
		var host = ItemSkinInstance.content(adapter, stack);
		if (content != null) {
			if (ItemSkinInstance.hasHost(adapter) && !content.equals(host)) return null;
			host = content;
		}
		return host == null ? null : ItemSkinInstance.target(stack, adapter, host);
	}

	private static void add(Map<ServerPlayer, Map<Identifier, Entity>> views, ServerPlayer viewer,
			Identifier key, Entity source) {
		var view = views.computeIfAbsent(viewer, ignored -> new HashMap<>());
		// A cloned marker cannot uniquely identify an item in this viewer's scene.
		view.put(key, view.containsKey(key) ? null : source);
	}

	private void expose(Map<ServerPlayer, Map<Identifier, Entity>> views, Entity source, ItemStack stack) {
		var key = target(stack);
		if (key == null || source.isRemoved() || !(source.level() instanceof ServerLevel level)
				|| level.getEntity(source.getId()) != source) return;
		for (var viewer : level.getChunkSource().chunkMap.getPlayersWatching(source)) {
			if (viewer != source && viewer.level() == level) add(views, viewer, key, source);
		}
	}

	// Recheck the source of an asynchronous install. Never infer permission from a previous holder.
	boolean visible(ServerPlayer viewer, Entity source, Identifier key) {
		var level = viewer.level();
		if (source.isRemoved() || source.level() != level || level.getEntity(source.getId()) != source) return false;
		if (viewer == source) {
			var inventory = viewer.getInventory();
			int matches = 0;
			for (int i = 0; i < inventory.getContainerSize(); i++)
				if (key.equals(target(inventory.getItem(i)))) matches++;
			return matches == 1;
		}
		if (!observers || !level.getChunkSource().chunkMap.getPlayersWatching(source).contains(viewer)) return false;
		if (source instanceof ItemEntity item) return key.equals(target(item.getItem()));
		return source instanceof ServerPlayer holder && !holder.isSpectator()
				&& (key.equals(target(holder.getMainHandItem())) ^ key.equals(target(holder.getOffhandItem())));
	}
}
