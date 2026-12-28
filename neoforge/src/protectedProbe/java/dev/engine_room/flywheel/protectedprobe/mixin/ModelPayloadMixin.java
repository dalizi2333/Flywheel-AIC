package dev.engine_room.flywheel.protectedprobe.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import dev.engine_room.flywheel.api.skin.SkinModelUpdate;
import dev.engine_room.flywheel.protectedprobe.Receipt;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;

@Mixin(value = SkinModelUpdate.class, remap = false)
abstract class ModelPayloadMixin {
	@Inject(method = "read", at = @At("RETURN"))
	private static void protectedProbe$decoded(RegistryFriendlyByteBuf buf, CallbackInfoReturnable<SkinModelUpdate> result) {
		Receipt.decoded(result.getReturnValue());
	}

	@Inject(method = "sendTo", at = @At("RETURN"))
	private void protectedProbe$sent(ServerPlayer recipient, CallbackInfoReturnable<Boolean> result) {
		if (result.getReturnValueZ()) Receipt.sent(recipient.getGameProfile().name(), (SkinModelUpdate) (Object) this);
	}
}
