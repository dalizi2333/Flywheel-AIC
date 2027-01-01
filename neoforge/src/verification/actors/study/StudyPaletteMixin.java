package dev.engine_room.flywheel.actorcheck.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import dev.engine_room.flywheel.actorcheck.ActorStudy;

@Mixin(targets = "dev.engine_room.flywheel.backend.actor.ActorPalette", remap = false)
abstract class StudyPaletteMixin {
	@Inject(method = "fits", at = @At("HEAD"), cancellable = true)
	private void study$select(CallbackInfoReturnable<Boolean> cir) {
		if (ActorStudy.path() != 2) cir.setReturnValue(false);
	}

	@Inject(method = "append", at = @At("HEAD"))
	private void study$append(CallbackInfoReturnable<Integer> cir) {
		ActorStudy.upload();
	}
}
