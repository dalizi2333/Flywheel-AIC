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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ItemFrame;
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
	private final Set<Entity> displays = Collections.newSetFromMap(new IdentityHashMap<>());
	private boolean listening;

	ItemSkinViews(Identifier adapter, @Nullable Identifier content, boolean observers) {
		this.adapter = adapter;
		this.content = content;
		this.observers = observers;
	}

	/** Register only retained routes, after all item hosts have registered. One bus per game process. */
	void start() {
		if (!observers || listening) return;
		listening = true;
		boolean equipment = ItemSkinInstance.displays(adapter);
		// Track by entity identity. The stack may change in place or already be empty on pickup.
		var bus = NeoForge.EVENT_BUS;
		bus.addListener(PlayerEvent.StartTracking.class, event -> {
			var item = event.getTarget();
			if (event.getEntity() instanceof ServerPlayer && (item instanceof ItemEntity
					|| equipment && (item instanceof ItemFrame || item instanceof LivingEntity && !(item instanceof ServerPlayer))))
				displays.add(item);
		});
		bus.addListener(PlayerEvent.StopTracking.class, event -> {
			var item = event.getTarget();
			if (item.level() instanceof ServerLevel level && displays.contains(item)
					&& !level.getChunkSource().chunkMap.isTrackedByAnyPlayer(item)) displays.remove(item);
		});
		bus.addListener(EntityLeaveLevelEvent.class, event -> {
			if (event.getLevel() instanceof ServerLevel) displays.remove(event.getEntity());
		});
	}

	void reset() {
		displays.clear();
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
		for (var source : displays) {
			if (source instanceof ItemEntity item) expose(views, item, item.getItem());
			else if (source instanceof ItemFrame frame) expose(views, frame, frame.getItem());
			else if (source instanceof LivingEntity holder && !holder.isSpectator()) {
				expose(views, holder, holder.getMainHandItem());
				expose(views, holder, holder.getOffhandItem());
			}
		}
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
		if (!ItemSkinInstance.displays(adapter) && !(source instanceof ServerPlayer)) return false;
		if (source instanceof ItemFrame frame) return key.equals(target(frame.getItem()));
		return source instanceof LivingEntity holder && !holder.isSpectator()
				&& (key.equals(target(holder.getMainHandItem())) ^ key.equals(target(holder.getOffhandItem())));
	}
}
