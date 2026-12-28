package dev.engine_room.flywheel.protectedprobe.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import dev.engine_room.flywheel.api.skin.SkinAvatarUpdate;
import dev.engine_room.flywheel.api.skin.SkinModelReference;
import dev.engine_room.flywheel.api.skin.SkinModelUpdate;
import dev.engine_room.flywheel.api.skin.SkinRemoteAvatarUpdate;
import dev.engine_room.flywheel.protectedprobe.Receipt;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

@Mixin(value = {SkinModelUpdate.class, SkinModelReference.class, SkinAvatarUpdate.class, SkinRemoteAvatarUpdate.class}, remap = false)
abstract class ModelPayloadMixin {
	@Inject(method = "read", at = @At("HEAD"))
	private static void protectedProbe$start(RegistryFriendlyByteBuf buf, CallbackInfoReturnable<?> result) {
		Receipt.beginRead(buf.readerIndex());
	}

	@Inject(method = "read", at = @At("RETURN"))
	private static void protectedProbe$decoded(RegistryFriendlyByteBuf buf, CallbackInfoReturnable<? extends CustomPacketPayload> result) {
		Receipt.decoded(result.getReturnValue(), buf.readerIndex());
	}

	@Inject(method = "sendTo", at = @At("RETURN"))
	private void protectedProbe$sent(ServerPlayer recipient, CallbackInfoReturnable<Boolean> result) {
		if (result.getReturnValueZ()) Receipt.sent(recipient.getGameProfile().name(), (CustomPacketPayload) (Object) this);
	}
}
