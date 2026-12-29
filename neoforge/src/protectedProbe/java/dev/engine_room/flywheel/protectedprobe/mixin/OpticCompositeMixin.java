package dev.engine_room.flywheel.protectedprobe.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import com.mojang.blaze3d.systems.RenderPass;
import dev.engine_room.flywheel.protectedprobe.OpticCheck;

@Pseudo
@Mixin(targets = "com.tacz.guns.client.render.scope.ScopePipRenderState", remap = false)
abstract class OpticCompositeMixin {
	@Redirect(method = "compositeScene", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderPass;draw(II)V"))
	private static void protectedProbe$composite(RenderPass pass, int first, int count) {
		OpticCheck.composite(pass, first, count);
	}
}
