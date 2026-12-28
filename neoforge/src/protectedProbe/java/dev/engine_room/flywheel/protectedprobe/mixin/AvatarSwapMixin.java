package dev.engine_room.flywheel.protectedprobe.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import dev.engine_room.flywheel.api.skin.SkinRemoteAvatarSwap;
import dev.engine_room.flywheel.protectedprobe.Receipt;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;

/** The inner remote avatar already passes through ModelPayloadMixin during decode. */
@Mixin(value = SkinRemoteAvatarSwap.class, remap = false)
abstract class AvatarSwapMixin {
	@Inject(method = "read", at = @At("RETURN"))
	private static void protectedProbe$decoded(RegistryFriendlyByteBuf buf, CallbackInfoReturnable<SkinRemoteAvatarSwap> result) {
		Receipt.decodedSwap(result.getReturnValue());
	}

	@Inject(method = "sendTo", at = @At("RETURN"))
	private void protectedProbe$sent(ServerPlayer recipient, CallbackInfoReturnable<Boolean> result) {
		if (result.getReturnValueZ()) Receipt.sentSwap(recipient.getGameProfile().name(), (SkinRemoteAvatarSwap) (Object) this);
	}
}
