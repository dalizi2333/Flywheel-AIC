package dev.engine_room.flywheel.protectedprobe.mixin;

import dev.engine_room.flywheel.api.skin.ArmSubmission;
import dev.engine_room.flywheel.protectedprobe.ActionCheck;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ArmSubmission.class, remap = false)
abstract class ActionArmMixin {
	@Shadow @Final private HumanoidArm side;
	@Shadow private boolean claimed;

	@Inject(method = "close", at = @At("RETURN"))
	private void test$scope(CallbackInfo ci) {
		ActionCheck.arm(side, claimed);
	}
}
