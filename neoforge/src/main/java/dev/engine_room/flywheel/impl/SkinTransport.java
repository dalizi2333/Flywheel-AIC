package dev.engine_room.flywheel.impl;

import dev.engine_room.flywheel.api.skin.AppearanceMenu;
import dev.engine_room.flywheel.api.skin.EntitySkins;
import dev.engine_room.flywheel.api.skin.SkinAvatarEffectsReady;
import dev.engine_room.flywheel.api.skin.SkinAvatarReady;
import dev.engine_room.flywheel.api.skin.SkinAvatarUpdate;
import dev.engine_room.flywheel.api.skin.SkinItemMaterialReady;
import dev.engine_room.flywheel.api.skin.SkinModelReference;
import dev.engine_room.flywheel.api.skin.SkinModelUpdate;
import dev.engine_room.flywheel.api.skin.SkinRejection;
import dev.engine_room.flywheel.api.skin.SkinRemoteAvatarReady;
import dev.engine_room.flywheel.api.skin.SkinRemoteAvatarSwap;
import dev.engine_room.flywheel.api.skin.SkinRemoteAvatarUpdate;
import dev.engine_room.flywheel.api.skin.SkinUpdate;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** The extension owns the common entry point. Only the original client entry point starts rendering. */
@Mod("flywheel_aic")
public final class SkinTransport {
	public SkinTransport(IEventBus bus) {
		EntitySkins.install(bus);
		var bridge = ServerSkinService.install();
		var demo = bridge == null ? SessionSkinDemo.install() : null;
		bus.addListener(RegisterPayloadHandlersEvent.class, event -> {
			var channel = event.registrar("1").optional();
			channel.playToClient(AppearanceMenu.Reply.TYPE, AppearanceMenu.Reply.CODEC);
			channel.playToServer(AppearanceMenu.Request.TYPE, AppearanceMenu.Request.CODEC, (packet, ctx) -> {
				if (bridge != null && ctx.player() instanceof ServerPlayer player) bridge.menu(player, packet);
			});
			channel.playToClient(SkinUpdate.TYPE, SkinUpdate.CODEC);
			channel.playToClient(SkinModelUpdate.TYPE, SkinModelUpdate.CODEC);
			channel.playToServer(SkinItemMaterialReady.TYPE, SkinItemMaterialReady.CODEC, (receipt, ctx) -> {
				if (receipt.received(ctx) && demo != null && ctx.player() instanceof ServerPlayer player)
					demo.send(player, true);
			});
			channel.playToClient(SkinAvatarUpdate.TYPE, SkinAvatarUpdate.CODEC);
			channel.playToServer(SkinAvatarEffectsReady.TYPE, SkinAvatarEffectsReady.CODEC, SkinAvatarEffectsReady::received);
			channel.playToServer(SkinAvatarReady.TYPE, SkinAvatarReady.CODEC, (receipt, ctx) -> {
				if (bridge != null && ctx.player() instanceof ServerPlayer player) bridge.avatarReady(player, false);
			});
			channel.playToClient(SkinRemoteAvatarUpdate.TYPE, SkinRemoteAvatarUpdate.CODEC);
			channel.playToClient(SkinRemoteAvatarSwap.TYPE, SkinRemoteAvatarSwap.CODEC);
			channel.playToServer(SkinRemoteAvatarReady.TYPE, SkinRemoteAvatarReady.CODEC, (receipt, ctx) -> {
				if (bridge != null && ctx.player() instanceof ServerPlayer player) bridge.avatarReady(player, true);
			});
			channel.playToClient(SkinModelReference.TYPE, SkinModelReference.CODEC);
			channel.playToServer(SkinRejection.TYPE, SkinRejection.CODEC, (receipt, ctx) -> {
				if (bridge != null && ctx.player() instanceof ServerPlayer player) bridge.rejected(player, receipt);
			});
		});
	}
}
