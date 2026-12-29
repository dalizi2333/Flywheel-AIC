package dev.engine_room.flywheel.impl;

import java.util.concurrent.CompletableFuture;

import org.jetbrains.annotations.Nullable;

import com.mojang.logging.LogUtils;

import dev.engine_room.flywheel.api.skin.LocalSkinLibrary;
import dev.engine_room.flywheel.api.skin.SkinAsset;
import dev.engine_room.flywheel.api.skin.SkinModelUpdate;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

/** Explicit opt-in for a fixed public test skin. Never accepts a URL or an asset ID from a player. */
final class SessionSkinDemo {
	private static final String PREFIX = "flywheel.skin.demo.";
	private MinecraftServer server;
	private Identifier adapter;
	private Identifier target;
	private CompletableFuture<SkinAsset> asset;

	static @Nullable SessionSkinDemo install() {
		if (System.getProperty(PREFIX + "port") == null) return null;
		var demo = new SessionSkinDemo();
		var bus = NeoForge.EVENT_BUS;
		bus.addListener(ServerStartedEvent.class, demo::start);
		bus.addListener(PlayerEvent.PlayerLoggedInEvent.class, demo::join);
		bus.addListener(ServerStoppingEvent.class, demo::stop);
		return demo;
	}

	private void start(ServerStartedEvent event) {
		try {
			int port = Integer.parseInt(System.getProperty(PREFIX + "port"));
			String digest = System.getProperty(PREFIX + "sha256", "");
			if (!digest.matches("[a-f0-9]{64}")) throw new IllegalArgumentException("Missing or invalid demo digest");
			adapter = Identifier.tryParse(System.getProperty(PREFIX + "adapter", ""));
			target = Identifier.tryParse(System.getProperty(PREFIX + "target", ""));
			if (adapter == null || target == null || adapter.getPath().isEmpty() || target.getPath().isEmpty() ||
					adapter.toString().length() > 128 || target.toString().length() > 192)
				throw new IllegalArgumentException("Missing or invalid demo identifier");
			server = event.getServer();
			asset = CompletableFuture.supplyAsync(() -> new LocalSkinLibrary(port))
					.thenComposeAsync(library -> library.load(digest).whenComplete((value, error) -> library.close()))
					.whenComplete((value, error) -> {
						if (error != null) LogUtils.getLogger().warn("Skin demo unavailable", error);
					});
		} catch (IllegalArgumentException error) {
			LogUtils.getLogger().warn("Invalid skin demo configuration", error);
		}
	}

	private void join(PlayerEvent.PlayerLoggedInEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) send(player, false);
	}

	// A cached FWS2 can be ready before the client handshake. Route it exclusively through
	// the one-shot capability event. Legacy FWS1 still goes out on login without that event.
	void send(ServerPlayer player, boolean materialReady) {
		if (asset == null) return;
		var active = server;
		var prepared = asset;
		var id = player.getUUID();
		prepared.thenAcceptAsync(model -> {
			if ((model.material() != null) != materialReady) return;
			if (server != active || active.getPlayerList().getPlayer(id) != player) return;
			if (new SkinModelUpdate(adapter, target, 2, model).sendTo(player))
				LogUtils.getLogger().info("Sent demo skin for {} ({} vertices)", target, model.vertexCount());
		}, active).exceptionally(error -> {
			if (!prepared.isCompletedExceptionally()) LogUtils.getLogger().warn("Skin demo delivery failed", error);
			return null;
		});
	}

	private void stop(ServerStoppingEvent event) {
		if (server != event.getServer()) return;
		server = null;
		asset = null;
	}
}
