package dev.engine_room.flywheel.actorcheck.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.engine_room.flywheel.actorcheck.Samples;
import dev.engine_room.flywheel.backend.actor.SkinnedEntityPass;

@Mixin(SkinnedEntityPass.class)
abstract class ShaderDrawMixin {
    @Inject(method = "emit", at = @At("HEAD"), cancellable = true)
    private void control(CallbackInfo ci) {
        if (Samples.skipCaster()) ci.cancel();
    }

    @Inject(method = "emit", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderPass;draw(II)V"))
    private void sampleBefore(CallbackInfo ci) {
        Samples.before();
    }

    @Inject(method = "emit", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderPass;draw(II)V", shift = At.Shift.AFTER))
    private void sampleAfter(CallbackInfo ci) {
        Samples.after();
    }
}
