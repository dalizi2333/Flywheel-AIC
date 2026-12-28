package dev.engine_room.flywheel.protectedprobe.mixin;

import dev.engine_room.flywheel.protectedprobe.BakeGate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.elfmcys.ysm.client.render.gpu.ModelPack$Prepared", remap = false)
abstract class BakeDiscardMixin {
	@Inject(method = "close", at = @At("RETURN"))
	private void protectedProbe$discarded(CallbackInfo ci) {
		BakeGate.closed(this);
	}
}
