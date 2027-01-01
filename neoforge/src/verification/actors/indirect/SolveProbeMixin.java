package dev.engine_room.flywheel.actorcheck.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import dev.engine_room.flywheel.actorcheck.SolveProbe;
import dev.engine_room.flywheel.backend.actor.ActorGeometry;
import dev.engine_room.flywheel.backend.actor.ActorPose;

@Mixin(targets = "dev.engine_room.flywheel.backend.actor.ActorPalette", remap = false)
abstract class SolveProbeMixin {
	@Shadow int layerMask;

	@Inject(method = "append", at = @At("RETURN"))
	private void probe$record(ActorGeometry geometry, ActorPose pose, boolean center, CallbackInfoReturnable<Integer> cir) {
		SolveProbe.record(geometry, pose, cir.getReturnValueI(), layerMask);
	}

	@Inject(method = "render", at = @At(value = "INVOKE",
			target = "Ldev/engine_room/flywheel/backend/actor/ActorSolver;dispatch()V", shift = At.Shift.AFTER))
	private void probe$check(CallbackInfo ci) {
		SolveProbe.check();
	}
}
