package dev.engine_room.flywheel.actorcheck.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.engine_room.flywheel.actorcheck.WorldTrace;
import dev.engine_room.flywheel.backend.gl.GlCompat;
import dev.engine_room.flywheel.backend.gl.shader.GlProgram;

@Mixin(value = GlCompat.class, remap = false)
abstract class WorldCommandMixin {
	@Inject(method = "safeMultiDrawElementsIndirect", at = @At("HEAD"), cancellable = true)
	private static void check$before(GlProgram program, int mode, int type, int start, int end, long stride, CallbackInfo ci) {
		if (WorldTrace.suppress(start, end, stride)) ci.cancel();
	}

	@Inject(method = "safeMultiDrawElementsIndirect", at = @At("RETURN"))
	private static void check$after(CallbackInfo ci) {
		WorldTrace.after();
	}
}
