package dev.engine_room.flywheel.actorcheck.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.engine_room.flywheel.actorcheck.ActorStudy;

@Mixin(targets = "net.minecraft.client.renderer.feature.FeatureRenderDispatcher", remap = false)
abstract class StudyFeaturesMixin {
	@Inject(method = {"renderSolidFeatures", "renderTranslucentFeatures"}, at = @At("HEAD"))
	private void study$start(CallbackInfo ci) {
		ActorStudy.enter();
	}

	@Inject(method = {"renderSolidFeatures", "renderTranslucentFeatures"}, at = @At("RETURN"))
	private void study$end(CallbackInfo ci) {
		ActorStudy.leave();
	}
}
