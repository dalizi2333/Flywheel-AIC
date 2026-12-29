package dev.engine_room.flywheel.protectedprobe.mixin;

import dev.engine_room.flywheel.protectedprobe.ActionCheck;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.elfmcys.ysm.client.render.gpu.PlayerModels", remap = false)
abstract class ActionBodyMixin {
	@Inject(method = "drawBody", at = @At("RETURN"), require = 0)
	private void test$pose(RenderLevelStageEvent event, @Coerce Object body, @Coerce Object pack, int texture,
			CallbackInfoReturnable<Boolean> result) {
		if (result.getReturnValueZ()) ActionCheck.drawn(this, body, pack);
	}

	@Inject(method = "prepareBody", at = @At("RETURN"), require = 0)
	private static void test$pass(AvatarRenderState state, Matrix4f pose, int light, int overlay, int tint,
			CallbackInfoReturnable<Boolean> result) {
		ActionCheck.pass(state, result.getReturnValueZ());
	}
}
