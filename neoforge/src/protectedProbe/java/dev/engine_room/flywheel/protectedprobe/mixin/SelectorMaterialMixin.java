package dev.engine_room.flywheel.protectedprobe.mixin;

import dev.engine_room.flywheel.protectedprobe.SelectorCheck;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.elfmcys.ysm.client.render.gpu.BoneProgram", remap = false)
abstract class SelectorMaterialMixin {
	@Inject(method = "bind(Lcom/elfmcys/ysm/client/render/gpu/DrawInputs;)V", at = @At("RETURN"), require = 0)
	private void protectedProbe$bound(@Coerce Object inputs, CallbackInfo ci) {
		SelectorCheck.bound(inputs);
	}
}
