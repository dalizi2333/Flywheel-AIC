package dev.engine_room.flywheel.protectedprobe.mixin;

import dev.engine_room.flywheel.api.skin.PreviewTimeline;
import dev.engine_room.flywheel.protectedprobe.SelectorCheck;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.elfmcys.ysm.client.render.gpu.SkinSelector$Card", remap = false)
abstract class SelectorCardMixin {
	private static final String GPU = "Lcom/elfmcys/ysm/client/render/gpu/";

	@Inject(method = "render", at = @At(value = "INVOKE", target = GPU + "BonePipeline;draw("
			+ GPU + "StaticMesh;Ljava/nio/ByteBuffer;" + GPU + "DrawInputs;I)V"), require = 0)
	private void protectedProbe$beginCard(CallbackInfo ci) {
		SelectorCheck.begin();
	}

	@Inject(method = "render", at = @At("RETURN"), require = 0)
	private void protectedProbe$endCard(@Coerce Object model, int texture, @Coerce Object pipeline,
			PreviewTimeline.Sample sample, boolean session, CallbackInfo ci) {
		SelectorCheck.end(this, model, texture, sample, session);
	}

	@Inject(method = "close", at = @At("RETURN"), require = 0)
	private void protectedProbe$closeCard(CallbackInfo ci) {
		SelectorCheck.closedCard(this);
	}
}
