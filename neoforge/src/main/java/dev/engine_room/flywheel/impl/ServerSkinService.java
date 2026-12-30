package dev.engine_room.flywheel.impl;

import java.util.ArrayList;
import java.util.List;

import com.mojang.logging.LogUtils;
import org.jetbrains.annotations.Nullable;

import dev.engine_room.flywheel.api.skin.AppearanceMenu;
import dev.engine_room.flywheel.api.skin.EntitySkinHost;
import dev.engine_room.flywheel.api.skin.ItemSkinInstance;
import dev.engine_room.flywheel.api.skin.SkinAvatarUpdate;
import dev.engine_room.flywheel.api.skin.SkinRegistry;
import dev.engine_room.flywheel.api.skin.SkinRejection;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** A single registry, worker and JDBC connection across all enabled adapters on this server. */
final class ServerSkinService {
	private List<ServerSkinBindings> adapters;
	private final boolean defaults;
	private ServerAppearanceMenu menus;
	private final ServerSkinBindings players;
	private SkinDispatch<MinecraftServer> dispatch;
	private SkinRegistry registry;
	private ServerPackLoader packs;
	private int ticks;

	private ServerSkinService() {
		// A self-avatar needs no host item identifier. Marked items still require an exact
		// adapter/content pair, and observing other players remains an explicit opt-in.
		defaults = System.getenv("FW_ADAPTER") == null && System.getenv("FW_TARGET") == null;
		var adapter = defaults ? SkinAvatarUpdate.ADAPTER : configuredId("FW_ADAPTER", 128);
		var content = defaults ? SkinAvatarUpdate.TARGET : configuredId("FW_TARGET", 192);
		boolean items = flag("FW_ITEM_INSTANCES", false);
		boolean onlyAvatars = SkinAvatarUpdate.ADAPTER.equals(adapter);
		boolean avatars = onlyAvatars || flag("FW_PLAYER_AVATARS", false);
		boolean observers = flag("FW_AVATAR_OBSERVERS", false);
		if (onlyAvatars && (items || !SkinAvatarUpdate.TARGET.equals(content)))
			throw new IllegalArgumentException("ysm:avatar requires FW_TARGET=ysm:active and FW_ITEM_INSTANCES=false");
		if (observers && !avatars) throw new IllegalArgumentException("Enable FW_PLAYER_AVATARS to observe players");

		players = avatars ? new ServerSkinBindings(SkinAvatarUpdate.ADAPTER, SkinAvatarUpdate.TARGET, false, observers) : null;
		if (onlyAvatars) adapters = List.of(players);
		else {
			var primary = new ServerSkinBindings(adapter, content, items, items && flag("FW_ITEM_OBSERVERS", true));
			adapters = players == null ? List.of(primary) : List.of(primary, players);
		}
		if (observers) {
			NeoForge.EVENT_BUS.addListener(PlayerEvent.StopTracking.class, event -> {
				if (event.getEntity() instanceof ServerPlayer viewer && event.getTarget() instanceof ServerPlayer subject)
					players.untrack(viewer, subject);
			});
		}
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

	static @Nullable ServerSkinService install() {
		if (System.getProperty("flywheel.skin.demo.port") != null && System.getenv("FW_PG_HOST") == null) return null;
		var service = new ServerSkinService();
		var bus = NeoForge.EVENT_BUS;
		bus.addListener(SkinTargetCommands::register);
		bus.addListener(ServerStartedEvent.class, event -> service.start(event.getServer()));
		bus.addListener(OnDatapackSyncEvent.class, event -> {
			if (event.getPlayer() == null && service.packs != null)
				service.packs.refresh(event.getPlayerList().getServer().getResourceManager());
		});
		bus.addListener(ServerTickEvent.Post.class, event -> service.tick(event.getServer()));
		bus.addListener(ServerStoppingEvent.class, event -> service.stop());
		return service;
	}

	private void start(MinecraftServer server) {
		if (dispatch == null) {
			// Resolve common registrations only once, after all mod constructors have run.
			var all = new ArrayList<>(adapters);
			for (var host : ItemSkinInstance.hosts()) {
				if (ItemSkinInstance.displays(host)) all.removeIf(route -> route.handles(host));
				if ((defaults || ItemSkinInstance.displays(host)) && all.stream().noneMatch(route -> route.handles(host)))
					all.add(new ServerSkinBindings(host, null, true, flag("FW_ITEM_OBSERVERS", true)));
			}
			for (var host : EntitySkinHost.hosts().values()) {
				if (ItemSkinInstance.hasHost(host.adapter()))
					throw new IllegalStateException("Ambiguous skin host " + host.adapter());
				// Even an explicit FW_TARGET must never bypass entity visibility.
				all.removeIf(route -> route.handles(host.adapter()));
				all.add(new ServerSkinBindings(host));
			}
			adapters = List.copyOf(all);
			dispatch = new SkinDispatch<>(adapters);
		}
		var log = LogUtils.getLogger();
		registry = AssetDatabaseConfig.start(FMLPaths.GAMEDIR.get(), FMLPaths.CONFIGDIR.get(),
				server.isDedicatedServer(), System.getenv(), log::error);
		menus = new ServerAppearanceMenu(registry, adapters);
		packs = new ServerPackLoader(registry, FMLPaths.GAMEDIR.get());
		packs.refresh(server.getResourceManager());
		for (var adapter : adapters) adapter.start(registry);
		registry.startup().whenComplete((startup, failure) -> {
			if (failure != null) {
				log.error("Flywheel-AIC local asset database unavailable. Check flywheel-aic/skins.sqlite. Server startup will continue.", failure);
				return;
			}
			log.info("Flywheel-AIC asset service started ({}, {} adapters)", startup.backend(), adapters.size());
		});
	}

	void menu(ServerPlayer player, AppearanceMenu.Request request) {
		if (menus != null) menus.request(player, request);
	}

	private void stop() {
		if (menus != null) menus.stop();
		menus = null;
		for (var adapter : adapters) adapter.stop();
		if (packs != null) packs.close();
		packs = null;
		if (registry != null) registry.close();
		registry = null;
		ticks = 0;
	}

	void avatarReady(ServerPlayer viewer, boolean remote) {
		if (players != null) players.avatarReady(viewer, remote);
	}

	void rejected(ServerPlayer viewer, SkinRejection receipt) {
		for (var adapter : adapters) adapter.rejected(viewer, receipt);
	}

	private void tick(MinecraftServer server) {
		if (registry == null) return;
		if (ticks++ % 20 == 0) {
			menus.expire();
			for (var adapter : adapters) adapter.scan(server);
		}
		dispatch.tick(server);
	}
}
