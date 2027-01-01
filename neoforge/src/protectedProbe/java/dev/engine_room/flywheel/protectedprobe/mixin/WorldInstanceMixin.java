package dev.engine_room.flywheel.protectedprobe.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.engine_room.flywheel.backend.gl.GlCompat;
import dev.engine_room.flywheel.backend.gl.shader.GlProgram;
import dev.engine_room.flywheel.protectedprobe.ColorwheelCheck;

/** Both indirect backends use this entry point. Attribute the call to the active backend at the checkpoint. */
@Mixin(value = GlCompat.class, remap = false)
abstract class WorldInstanceMixin {
	@Inject(method = "safeMultiDrawElementsIndirect", at = @At("HEAD"))
	private static void protectedProbe$before(GlProgram program, int mode, int type, int start, int end, long stride, CallbackInfo ci) {
		ColorwheelCheck.begin(start, end, stride);
	}

	@Inject(method = "safeMultiDrawElementsIndirect", at = @At("RETURN"))
	private static void protectedProbe$after(GlProgram program, int mode, int type, int start, int end, long stride, CallbackInfo ci) {
		ColorwheelCheck.end(start, end, stride);
	}
}
