package dev.engine_room.flywheel.actorcheck.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.engine_room.flywheel.actorcheck.SessionReadback;
import dev.engine_room.flywheel.backend.gl.GlCompat;
import dev.engine_room.flywheel.backend.gl.shader.GlProgram;

@Mixin(value = GlCompat.class, remap = false)
abstract class SessionDrawMixin {
	@Inject(method = "safeMultiDrawElementsIndirect", at = @At("HEAD"))
	private static void actor$before(GlProgram p, int mode, int type, int start, int end, long stride, CallbackInfo ci) {
		SessionReadback.before();
	}

	@Inject(method = "safeMultiDrawElementsIndirect", at = @At("RETURN"))
	private static void actor$after(GlProgram p, int mode, int type, int start, int end, long stride, CallbackInfo ci) {
		SessionReadback.after();
	}
}
