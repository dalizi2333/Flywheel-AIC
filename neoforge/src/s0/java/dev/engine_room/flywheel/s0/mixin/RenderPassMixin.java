package dev.engine_room.flywheel.s0.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.mojang.blaze3d.systems.RenderPass;

import dev.engine_room.flywheel.s0.FrameStats;

@Mixin(RenderPass.class)
abstract class RenderPassMixin {
	@Inject(method = "drawIndexed", at = @At("RETURN"))
	private void s0$draw(int baseVertex, int firstIndex, int indexCount, int instanceCount, CallbackInfo ci) {
		if (FrameStats.current != null) {
			FrameStats.current.draw(indexCount, instanceCount);
		}
	}
}
