package dev.engine_room.flywheel.actorcheck.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.engine_room.flywheel.api.backend.RenderContext;
import dev.engine_room.flywheel.lib.util.ShadersModHelper;

@Mixin(targets = "dev.engine_room.flywheel.impl.visualization.VisualizationManagerImpl", remap = false)
abstract class ActorPhaseMixin {
	@Unique private static int actor$visits;

	@Inject(method = "render", at = @At("HEAD"))
	private void actor$pass(RenderContext ctx, CallbackInfo ci) {
		if (actor$visits++ < 12) System.out.println("ACTOR_PHASE " + ctx.getClass().getSimpleName()
				+ " shadow=" + ShadersModHelper.isRenderingShadowPass() + " camera=" + ctx.cameraRenderState().pos);
	}
}
