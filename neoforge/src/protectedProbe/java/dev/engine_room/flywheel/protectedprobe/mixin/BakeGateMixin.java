package dev.engine_room.flywheel.protectedprobe.mixin;

import dev.engine_room.flywheel.api.skin.SkinAsset;
import dev.engine_room.flywheel.protectedprobe.BakeGate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.elfmcys.ysm.client.render.gpu.ModelPack", remap = false)
abstract class BakeGateMixin {
	@Inject(method = "prepare(Ldev/engine_room/flywheel/api/skin/SkinAsset;Z)Lcom/elfmcys/ysm/client/render/gpu/ModelPack$Prepared;",
			at = @At("RETURN"))
	private static void protectedProbe$prepared(SkinAsset asset, boolean arms, CallbackInfoReturnable<Object> result) {
		BakeGate.prepared(asset, arms, result.getReturnValue());
	}

	@Group(name = "modelUpload", min = 1, max = 1)
	@Inject(method = "uploadBody", at = @At("RETURN"), require = 0)
	private static void protectedProbe$uploadedBody(@Coerce Object data, @Coerce Object mode,
			CallbackInfoReturnable<Object> ci) {
		BakeGate.adopted(data, true);
	}

	@Group(name = "modelUpload", min = 1, max = 1)
	@Inject(method = "<init>(Lcom/elfmcys/ysm/client/render/gpu/ModelPack$Prepared;Lcom/elfmcys/ysm/client/render/gpu/BonePalette;)V",
			at = @At("RETURN"), require = 0)
	private void protectedProbe$uploaded(@Coerce Object data, @Coerce Object mode, CallbackInfo ci) {
		BakeGate.adopted(data, true);
	}
}
