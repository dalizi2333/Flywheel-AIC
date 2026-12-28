package dev.engine_room.flywheel.protectedprobe.mixin;

import dev.engine_room.flywheel.protectedprobe.AvatarCheck;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Check GL names immediately, before the next forced render can recycle them. */
@Pseudo
@Mixin(targets = "com.elfmcys.ysm.client.render.gpu.ModelPack", remap = false)
abstract class AvatarCloseMixin {
	@Inject(method = "close", at = @At("RETURN"))
	private void protectedProbe$closed(CallbackInfo ci) {
		AvatarCheck.closed(this);
	}
}
