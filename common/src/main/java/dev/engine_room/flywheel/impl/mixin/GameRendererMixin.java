package dev.engine_room.flywheel.impl.mixin;

import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.sugar.Local;

import dev.engine_room.flywheel.impl.ProjectionMatrixCapture;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;

/**
 * 26.1.2: 视角摇晃/传送门/晕眩等相机后处理被乘进 {@code GameRenderer.renderLevel}
 * 的局部投影矩阵（不再随 renderLevel 参数传递，renderLevel 参数只有不含这些的
 * cameraState.projectionMatrix）。在 setProjectionMatrix 写 GPU 前捕获最终投影，
 * 供引擎渲染使用，保证齿轮等实例与方块随视角一致晃动。
 */
@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
	@Inject(method = "renderLevel(Lnet/minecraft/client/DeltaTracker;)V",
			at = @At(value = "INVOKE",
					target = "Lcom/mojang/blaze3d/systems/RenderSystem;setProjectionMatrix(Lcom/mojang/blaze3d/buffers/GpuBufferSlice;Lcom/mojang/blaze3d/ProjectionType;)V",
					shift = At.Shift.BEFORE))
	private void flywheel$captureProjection(DeltaTracker deltaTracker, CallbackInfo ci, @Local Matrix4f projectionMatrix) {
		ProjectionMatrixCapture.set(new Matrix4f(projectionMatrix));
	}
}
