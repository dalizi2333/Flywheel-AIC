package dev.engine_room.flywheel.protectedprobe.mixin;

import java.nio.ByteBuffer;

import dev.engine_room.flywheel.protectedprobe.AvatarCheck;
import dev.engine_room.flywheel.protectedprobe.SubmissionProbe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Optional test-only YSM target. The shader handoff test also compares main-target pixels. */
@Pseudo
@Mixin(targets = "com.elfmcys.ysm.client.render.gpu.PlayerModels", remap = false)
abstract class AvatarSamplesMixin {
	@Inject(method = "submit", at = @At("HEAD"))
	private void protectedProbe$start(CallbackInfoReturnable<Boolean> result) {
		if (!SubmissionProbe.wholeFrame()) AvatarCheck.beginDraw();
	}

	@Inject(method = "submit", at = @At("RETURN"))
	private void protectedProbe$end(@Coerce Object mesh, ByteBuffer bones, @Coerce Object inputs, int gpuPalette,
			CallbackInfoReturnable<Boolean> result) {
		if (SubmissionProbe.wholeFrame()) return;
		AvatarCheck.endDraw(result.getReturnValueZ(), mesh, bones, inputs, gpuPalette);
		if (result.getReturnValueZ()) SubmissionProbe.avatar(this, mesh, bones, inputs, gpuPalette);
	}
}
