package dev.engine_room.flywheel.impl.mixin.fix;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.mojang.blaze3d.opengl.GlStateManager;

import net.minecraft.client.renderer.LevelRenderer;

@Mixin(LevelRenderer.class)
abstract class FixFabulousDepthMixin {
	@Inject(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/PostChain;addToFrame(Lcom/mojang/blaze3d/framegraph/FrameGraphBuilder;IILnet/minecraft/client/renderer/PostChain$TargetBundle;)V", ordinal = 1))
	private void flywheel$disableTransparencyShaderDepth(CallbackInfo ci) {
		GlStateManager._depthMask(false);
	}
}
