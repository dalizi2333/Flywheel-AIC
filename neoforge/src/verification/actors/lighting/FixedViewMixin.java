package dev.engine_room.flywheel.actorcheck.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.MouseHandler;

/** Only in the disposable lighting scene. Preserve the server's view angles across focus changes. */
@Mixin(MouseHandler.class)
abstract class FixedViewMixin {
	@Inject(method = "turnPlayer", at = @At("HEAD"), cancellable = true)
	private void check$fixedView(double delta, CallbackInfo ci) {
		ci.cancel();
	}
}
