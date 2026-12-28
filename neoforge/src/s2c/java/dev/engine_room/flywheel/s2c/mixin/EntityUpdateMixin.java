package dev.engine_room.flywheel.s2c.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.engine_room.flywheel.s2c.S2cClient;
import net.minecraft.world.entity.Entity;

@Mixin(targets = "dev.engine_room.flywheel.api.skin.EntitySkins$Update", remap = false)
abstract class EntityUpdateMixin {
	@Inject(method = "apply", at = @At("TAIL"))
	private void s2c$received(Entity entity, CallbackInfo ci) {
		if (entity != null) S2cClient.packet(entity);
	}
}
