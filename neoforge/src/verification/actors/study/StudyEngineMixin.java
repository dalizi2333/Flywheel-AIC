package dev.engine_room.flywheel.actorcheck.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.engine_room.flywheel.actorcheck.ActorStudy;

@Mixin(targets = "dev.engine_room.flywheel.impl.visualization.VisualizationManagerImpl", remap = false)
abstract class StudyEngineMixin {
	@Inject(method = "render", at = @At("HEAD"))
	private void study$start(CallbackInfo ci) {
		ActorStudy.enter();
	}

	@Inject(method = "render", at = @At("RETURN"))
	private void study$end(CallbackInfo ci) {
		ActorStudy.leave();
	}
}
