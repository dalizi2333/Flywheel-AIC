package dev.engine_room.flywheel.actorcheck.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.engine_room.flywheel.actorcheck.ActorStudy;

@Mixin(targets = {"dev.engine_room.flywheel.backend.actor.ActorGeometry$Whole",
		"dev.engine_room.flywheel.backend.actor.ActorGeometry$Part"}, remap = false)
abstract class StudyGeometryMixin {
	@Inject(method = "write(Ldev/engine_room/flywheel/api/vertex/MutableVertexList;)V", at = @At("HEAD"))
	private void study$write(CallbackInfo ci) {
		ActorStudy.meshWrite();
	}
}
