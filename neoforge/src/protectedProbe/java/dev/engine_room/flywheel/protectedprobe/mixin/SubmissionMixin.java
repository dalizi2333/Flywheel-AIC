package dev.engine_room.flywheel.protectedprobe.mixin;

import org.joml.Matrix4fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTextureView;

import dev.engine_room.flywheel.backend.item.RigidPartMesh;
import dev.engine_room.flywheel.protectedprobe.SubmissionProbe;

@Pseudo
@Mixin(targets = "cn.sh1rocu.tacz.compat.meshloader.render.FlywheelParts", remap = false)
abstract class SubmissionMixin {
	@Inject(method = "submit", at = @At("HEAD"), cancellable = true, require = 0)
	private static void protectedProbe$frame(RigidPartMesh selected, Matrix4fc[] poses, int frame,
			GpuTextureView color, GpuTextureView depth, GpuTextureView texture, GpuTextureView light,
			GpuSampler linear, GpuSampler nearest, String label, boolean apertureClip, boolean preview, CallbackInfoReturnable<Boolean> result) {
		if (!preview && SubmissionProbe.liveRigid(selected, poses, frame, color, depth, texture, light, linear, nearest, label, apertureClip))
			result.setReturnValue(true);
	}

	@Inject(method = "submit", at = @At("RETURN"), require = 0)
	private static void protectedProbe$submit(RigidPartMesh selected, Matrix4fc[] poses, int frame,
			GpuTextureView color, GpuTextureView depth, GpuTextureView texture, GpuTextureView light,
			GpuSampler linear, GpuSampler nearest, String label, boolean apertureClip, boolean preview, CallbackInfoReturnable<Boolean> result) {
		if (!preview && result.getReturnValueZ()) SubmissionProbe.rigid(selected, poses, frame, texture, light, linear, nearest, label, apertureClip);
	}
}
