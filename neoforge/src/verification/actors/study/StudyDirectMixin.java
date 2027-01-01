package dev.engine_room.flywheel.actorcheck.mixin;

import org.joml.Matrix4fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.mojang.blaze3d.pipeline.RenderPipeline;

import dev.engine_room.flywheel.actorcheck.ActorStudy;
import dev.engine_room.flywheel.backend.actor.ActorMesh;
import dev.engine_room.flywheel.backend.actor.ActorPose;
import dev.engine_room.flywheel.backend.actor.ActorRenderer;
import net.minecraft.client.renderer.texture.AbstractTexture;

@Mixin(value = ActorRenderer.class, remap = false)
abstract class StudyDirectMixin {
	private static final String DRAW = "draw(Ldev/engine_room/flywheel/backend/actor/ActorMesh;Ldev/engine_room/flywheel/backend/actor/ActorPose;JLcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/client/renderer/texture/AbstractTexture;Lorg/joml/Matrix4fc;)I";

	@Inject(method = DRAW, at = @At("HEAD"))
	private void study$start(ActorMesh mesh, ActorPose pose, long frame, RenderPipeline pipeline, AbstractTexture texture,
			Matrix4fc uvTransform, CallbackInfoReturnable<Integer> cir) {
		ActorStudy.pose(pose);
	}
}
