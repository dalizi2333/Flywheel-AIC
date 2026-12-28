package dev.engine_room.flywheel.s2c.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.engine_room.flywheel.s2c.S2cClient;
import net.minecraft.client.renderer.entity.SheepRenderer;
import net.minecraft.client.renderer.entity.state.SheepRenderState;
import net.minecraft.world.entity.animal.sheep.Sheep;

@Mixin(SheepRenderer.class)
abstract class SheepRendererMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/animal/sheep/Sheep;Lnet/minecraft/client/renderer/entity/state/SheepRenderState;F)V",
			at = @At("TAIL"))
	private void s2c$apply(Sheep sheep, SheepRenderState state, float partialTicks, CallbackInfo ci) {
		S2cClient.extract(sheep, state);
	}
}
