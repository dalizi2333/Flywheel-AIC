package dev.engine_room.flywheel.protectedprobe.mixin;

import java.nio.ByteBuffer;

import org.lwjgl.opengl.GL33C;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.engine_room.flywheel.protectedprobe.SubmissionProbe;

@Pseudo
@Mixin(targets = "com.elfmcys.ysm.client.render.gpu.BonePipeline", remap = false)
abstract class SubmissionHostMixin {
	private static final String GPU = "Lcom/elfmcys/ysm/client/render/gpu/";

	@Inject(method = "draw(" + GPU + "StaticMesh;Ljava/nio/ByteBuffer;" + GPU + "DrawInputs;I)V",
			at = @At("HEAD"), cancellable = true, require = 0)
	private void protectedProbe$frame(@Coerce Object mesh, ByteBuffer bones, @Coerce Object input, int palette, CallbackInfo result) {
		if (SubmissionProbe.liveActor(this, mesh, bones, input, palette)) result.cancel();
	}

	@Redirect(method = "draw(" + GPU + "StaticMesh;Ljava/nio/ByteBuffer;" + GPU + "DrawInputs;I)V",
			at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL33C;glDrawArrays(III)V"), require = 0)
	private void protectedProbe$count(int mode, int first, int count) {
		SubmissionProbe.draw(1);
		GL33C.glDrawArrays(mode, first, count);
	}
}
