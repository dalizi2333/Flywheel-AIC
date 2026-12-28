package dev.engine_room.flywheel.s0.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.engine_room.flywheel.s0.FrameStats;
import net.minecraft.client.renderer.DynamicUniforms;

@Mixin(DynamicUniforms.Transform.class)
abstract class TransformMixin {
	@Inject(method = "write", at = @At("RETURN"))
	private void s0$transform(CallbackInfo ci) {
		if (FrameStats.current != null) {
			FrameStats.current.transform();
		}
	}
}
