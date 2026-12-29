package dev.engine_room.flywheel.protectedprobe.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import com.mojang.blaze3d.systems.RenderPass;

import dev.engine_room.flywheel.backend.item.RigidPartPass;
import dev.engine_room.flywheel.protectedprobe.SubmissionProbe;

@Mixin(value = RigidPartPass.class, remap = false)
abstract class SubmissionCountsMixin {
	@Redirect(method = "draw", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderPass;drawIndexed(IIII)V"))
	private static void protectedProbe$count(RenderPass pass, int base, int first, int count, int instances) {
		SubmissionProbe.draw(instances);
		pass.drawIndexed(base, first, count, instances);
	}
}
