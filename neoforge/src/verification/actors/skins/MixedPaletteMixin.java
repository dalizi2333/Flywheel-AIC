package dev.engine_room.flywheel.actorcheck.mixin;

import java.nio.FloatBuffer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.engine_room.flywheel.actorcheck.Traffic;
import dev.engine_room.flywheel.lib.util.ShadersModHelper;

/** Only count the two kinds of palette allocation. No readback of session geometry. */
@Mixin(targets = "dev.engine_room.flywheel.backend.actor.ActorPalette", remap = false)
abstract class MixedPaletteMixin {
	@Shadow private int used;
	@Shadow private FloatBuffer data;

	@Inject(method = "upload", at = @At("HEAD"))
	private void actor$inspect(CallbackInfo ci) {
		int hostFloats = data == null ? 0 : data.position();
		if (used * 28 == hostFloats) return;
		Traffic.computed++;
		if (hostFloats == 0) return;
		if (ShadersModHelper.isRenderingShadowPass()) Traffic.mixedShadows++;
		else Traffic.mixed++;
	}
}
