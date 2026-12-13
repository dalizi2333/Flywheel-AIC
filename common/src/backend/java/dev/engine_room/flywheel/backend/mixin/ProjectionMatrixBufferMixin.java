package dev.engine_room.flywheel.backend.mixin;

import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.mojang.blaze3d.buffers.GpuBufferSlice;

import dev.engine_room.flywheel.backend.item.GpuItemRenderer;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;

@Mixin(ProjectionMatrixBuffer.class)
abstract class ProjectionMatrixBufferMixin {
	@Inject(method = "getBuffer(Lorg/joml/Matrix4f;)Lcom/mojang/blaze3d/buffers/GpuBufferSlice;", at = @At("HEAD"))
	private void flywheel$captureIrisHandProjection(Matrix4f projection, CallbackInfoReturnable<GpuBufferSlice> cir) {
		GpuItemRenderer.captureIrisHandProjection(projection);
	}
}
