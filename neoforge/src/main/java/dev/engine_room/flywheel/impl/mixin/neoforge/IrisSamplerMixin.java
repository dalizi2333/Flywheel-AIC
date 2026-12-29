package dev.engine_room.flywheel.impl.mixin.neoforge;

import java.util.HashMap;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.mojang.blaze3d.opengl.GlRenderPipeline;
import com.mojang.blaze3d.systems.RenderPassBackend;

import dev.engine_room.flywheel.impl.IrisSamplerDefaults;
import dev.engine_room.flywheel.impl.compat.IrisCompat;

/** Only dev GL validation runs before Iris binds its implicit overlay and lightmap defaults. */
@Mixin(targets = "com.mojang.blaze3d.opengl.GlRenderPass")
abstract class IrisSamplerMixin {
	@Shadow @Final private static boolean VALIDATION;
	@Shadow protected GlRenderPipeline pipeline;
	@Shadow @Final protected HashMap<String, ?> samplers;

	@Inject(method = "setPipeline", at = @At("RETURN"))
	private void flywheel$earlyDefaults(CallbackInfo ci) {
		if (VALIDATION && pipeline != null && IrisCompat.ACTIVE)
			IrisSamplerDefaults.bind((RenderPassBackend) (Object) this, pipeline, samplers);
	}
}
