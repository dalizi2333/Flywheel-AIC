package dev.engine_room.flywheel.protectedprobe.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import dev.engine_room.flywheel.api.skin.ClientSkins;
import dev.engine_room.flywheel.protectedprobe.Receipt;

/** In -Retry the first grant exceeds the real byte budget, without allocating or sending a giant test payload. */
@Mixin(value = ClientSkins.class, remap = false)
abstract class InboxMixin {
	@ModifyArg(method = "accept", index = 3, at = @At(value = "INVOKE",
			target = "Ldev/engine_room/flywheel/api/skin/RevisionQueue;offer(Ljava/lang/Object;JLjava/lang/Object;J)Ldev/engine_room/flywheel/api/skin/RevisionQueue$Result;"))
	private static long protectedProbe$charge(long bytes) {
		return Receipt.overfill() ? Long.MAX_VALUE : bytes;
	}
}
