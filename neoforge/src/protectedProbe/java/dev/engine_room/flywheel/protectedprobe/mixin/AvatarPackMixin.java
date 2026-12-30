package dev.engine_room.flywheel.protectedprobe.mixin;

import java.nio.ByteBuffer;

import org.joml.Matrix3fc;
import org.joml.Matrix4fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.mojang.blaze3d.pipeline.RenderPipeline;

import dev.engine_room.flywheel.protectedprobe.AvatarCheck;
import net.minecraft.client.renderer.texture.AbstractTexture;

/** One query per opaque body. Ignore the second (translucent) slice and the shadow map. */
@Mixin(targets = "dev.engine_room.flywheel.backend.actor.SkinnedEntityPass", remap = false)
abstract class AvatarPackMixin {
	@Inject(method = "draw", at = @At("HEAD"))
	private void protectedProbe$begin(RenderPipeline pipeline, AbstractTexture texture, long ids, int source, int first,
			int count, int palette, ByteBuffer cpu, Matrix4fc pose, Matrix3fc normal, int tint, int light, int overlay, CallbackInfo ci) {
		if (first == 0) AvatarCheck.beginPack();
	}

	@Inject(method = "draw", at = @At("RETURN"))
	private void protectedProbe$end(RenderPipeline pipeline, AbstractTexture texture, long ids, int source, int first,
			int count, int palette, ByteBuffer cpu, Matrix4fc pose, Matrix3fc normal, int tint, int light, int overlay, CallbackInfo ci) {
		if (first == 0) AvatarCheck.endPack(texture, source, count, palette, cpu);
	}
}
