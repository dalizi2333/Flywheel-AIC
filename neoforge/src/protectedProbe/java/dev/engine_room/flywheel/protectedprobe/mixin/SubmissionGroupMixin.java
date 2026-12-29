package dev.engine_room.flywheel.protectedprobe.mixin;

import org.lwjgl.opengl.GL43C;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import dev.engine_room.flywheel.backend.pose.SkinPass;
import dev.engine_room.flywheel.protectedprobe.SubmissionProbe;

@Mixin(value = SkinPass.class, remap = false)
abstract class SubmissionGroupMixin {
	@Redirect(method = "draw", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL43C;glDrawArrays(III)V"))
	private static void protectedProbe$count(int mode, int first, int count) {
		SubmissionProbe.draw(1);
		GL43C.glDrawArrays(mode, first, count);
	}
}
