package dev.engine_room.flywheel.protectedprobe.mixin;

import dev.engine_room.flywheel.protectedprobe.BakeGate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.elfmcys.ysm.client.render.gpu.SkinQueue", remap = false)
abstract class BakeTakeMixin {
	@Inject(method = "take", at = @At("RETURN"))
	private void protectedProbe$taken(CallbackInfoReturnable<Object> result) {
		BakeGate.adopted(result.getReturnValue(), false);
	}
}
