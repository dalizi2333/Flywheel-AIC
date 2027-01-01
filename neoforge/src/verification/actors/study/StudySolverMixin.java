package dev.engine_room.flywheel.actorcheck.mixin;

import java.nio.FloatBuffer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.engine_room.flywheel.actorcheck.ActorStudy;

@Mixin(targets = "dev.engine_room.flywheel.backend.actor.ActorSolver", remap = false)
abstract class StudySolverMixin {
	@Shadow private FloatBuffer input;
	@Shadow private FloatBuffer jobs;

	@Inject(method = "dispatch", at = @At("HEAD"))
	private void study$dispatch(CallbackInfo ci) {
		ActorStudy.compute(jobs.position() / 3, Float.BYTES * (input.position() + jobs.position()));
	}
}
