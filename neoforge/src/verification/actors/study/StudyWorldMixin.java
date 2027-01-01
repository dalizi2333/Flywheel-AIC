package dev.engine_room.flywheel.actorcheck.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.mojang.blaze3d.pipeline.RenderPipeline;

import dev.engine_room.flywheel.actorcheck.ActorStudy;
import dev.engine_room.flywheel.backend.actor.ActorGeometry;
import dev.engine_room.flywheel.backend.actor.ActorPose;
import dev.engine_room.flywheel.backend.actor.WorldActors;
import net.minecraft.resources.Identifier;

@Mixin(value = WorldActors.class, remap = false)
abstract class StudyWorldMixin {
	@Inject(method = "current", at = @At("HEAD"), cancellable = true)
	private static void study$switch(CallbackInfoReturnable<WorldActors> cir) {
		if (!ActorStudy.ADAPTIVE && ActorStudy.path() == 0) cir.setReturnValue(null);
	}

	@Inject(method = "supportsLocalPoses", at = @At("HEAD"), cancellable = true)
	private void study$solver(CallbackInfoReturnable<Boolean> cir) {
		if (ActorStudy.path() != 3 && !ActorStudy.ADAPTIVE) cir.setReturnValue(false);
	}

	@Inject(method = "submit", at = @At("HEAD"))
	private void study$start(Identifier entity, ActorGeometry mesh, ActorPose pose, RenderPipeline pipeline,
			Identifier texture, CallbackInfoReturnable<Boolean> cir) {
		ActorStudy.pose(pose);
	}
}
