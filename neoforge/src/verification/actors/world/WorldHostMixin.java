package dev.engine_room.flywheel.actorcheck.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.mojang.blaze3d.pipeline.RenderPipeline;

import dev.engine_room.flywheel.actorcheck.WorldTrace;
import dev.engine_room.flywheel.backend.actor.ActorGeometry;
import dev.engine_room.flywheel.backend.actor.ActorPose;
import dev.engine_room.flywheel.backend.actor.WorldActors;
import net.minecraft.resources.Identifier;

@Mixin(value = WorldActors.class, remap = false)
abstract class WorldHostMixin {
	@Inject(method = "begin", at = @At("HEAD"))
	private void check$begin(CallbackInfo ci) {
		WorldTrace.begin();
	}

	@Inject(method = "submit", at = @At("RETURN"))
	private void check$accepted(Identifier entity, ActorGeometry mesh, ActorPose pose, RenderPipeline pipeline,
			Identifier texture, CallbackInfoReturnable<Boolean> cir) {
		if (cir.getReturnValueZ()) WorldTrace.accept(entity, mesh, texture);
	}
}
