package dev.engine_room.flywheel.protectedprobe.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import dev.engine_room.flywheel.api.skin.ClientSkins;
import dev.engine_room.flywheel.api.skin.SkinAsset;
import dev.engine_room.flywheel.protectedprobe.Receipt;
import net.minecraft.resources.Identifier;

/** In -Retry the first grant exceeds the real byte budget, without allocating or sending a giant test payload. */
@Mixin(value = ClientSkins.class, remap = false)
abstract class InboxMixin {
	@Inject(method = "lookup", at = @At("RETURN"), cancellable = true)
	private static void protectedProbe$miss(Identifier adapter, String digest, CallbackInfoReturnable<SkinAsset> result) {
		if (result.getReturnValue() != null && Receipt.missOnce()) result.setReturnValue(null);
	}

	@ModifyArg(method = "accept", index = 3, at = @At(value = "INVOKE",
			target = "Ldev/engine_room/flywheel/api/skin/RevisionQueue;offer(Ljava/lang/Object;JLjava/lang/Object;J)Ldev/engine_room/flywheel/api/skin/RevisionQueue$Result;"))
	private static long protectedProbe$charge(long bytes) {
		return Receipt.overfill() ? Long.MAX_VALUE : bytes;
	}
}
