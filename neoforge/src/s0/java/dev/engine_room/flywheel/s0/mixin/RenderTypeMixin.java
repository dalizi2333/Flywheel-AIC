package dev.engine_room.flywheel.s0.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.mojang.blaze3d.vertex.MeshData;

import dev.engine_room.flywheel.s0.FrameStats;
import dev.engine_room.flywheel.s0.CompatibilityCheck;
import net.minecraft.client.renderer.rendertype.RenderType;

@Mixin(RenderType.class)
abstract class RenderTypeMixin {
	@Inject(method = "draw", at = @At("HEAD"))
	private void s0$beginBatch(MeshData data, CallbackInfo ci) {
		CompatibilityCheck.batch((RenderType) (Object) this);
		if (FrameStats.current != null) {
			FrameStats.current.beginBatch((RenderType) (Object) this, data);
		}
	}

	@Inject(method = "draw", at = @At("RETURN"))
	private void s0$endBatch(CallbackInfo ci) {
		CompatibilityCheck.batchEnd();
		if (FrameStats.current != null) {
			FrameStats.current.endBatch();
		}
	}
}
