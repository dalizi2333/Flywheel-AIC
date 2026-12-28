package dev.engine_room.flywheel.protectedprobe.mixin;

import dev.engine_room.flywheel.protectedprobe.AvatarCheck;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Optional test-only YSM target. No readback of pixels, model bytes or texture data. */
@Pseudo
@Mixin(targets = "com.elfmcys.ysm.client.render.gpu.PlayerModels", remap = false)
abstract class AvatarSamplesMixin {
	@Inject(method = "submit", at = @At("HEAD"))
	private void protectedProbe$start(CallbackInfoReturnable<Boolean> result) {
		AvatarCheck.beginDraw();
	}

	@Inject(method = "submit", at = @At("RETURN"))
	private void protectedProbe$end(CallbackInfoReturnable<Boolean> result) {
		AvatarCheck.endDraw(result.getReturnValueZ());
	}
}
