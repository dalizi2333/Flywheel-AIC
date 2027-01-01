package dev.engine_room.flywheel.actorcheck.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import dev.engine_room.flywheel.actorcheck.ActorStudy;
import dev.engine_room.flywheel.backend.actor.ActorGeometry;
import dev.engine_room.flywheel.backend.actor.ActorPose;

@Mixin(targets = "dev.engine_room.flywheel.backend.actor.ActorPalette", remap = false)
abstract class StudyPaletteMixin {
	@Shadow int layerMask;

	@Inject(method = "fits", at = @At("HEAD"), cancellable = true)
	private void study$select(CallbackInfoReturnable<Boolean> cir) {
		if (!ActorStudy.ADAPTIVE && ActorStudy.path() < 2) cir.setReturnValue(false);
	}

	@Inject(method = "append", at = @At("RETURN"))
	private void study$append(ActorGeometry geometry, ActorPose pose, boolean center, CallbackInfoReturnable<Integer> cir) {
		ActorStudy.upload(layerMask, geometry.partCount());
	}
}
