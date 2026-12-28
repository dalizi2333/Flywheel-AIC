package dev.engine_room.flywheel.protectedprobe.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.engine_room.flywheel.protectedprobe.WorkbenchCheck;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;

/** Enclose the real panel and endBatch, not just the earlier item extraction. */
@Mixin(value = PictureInPictureRenderer.class, remap = false)
abstract class WorkbenchPipMixin {
	@Inject(method = "prepare", at = @At("HEAD"))
	private void protectedProbe$begin(PictureInPictureRenderState state, GuiRenderState gui, int scale, CallbackInfo ci) {
		WorkbenchCheck.begin(state, scale);
	}

	@Inject(method = "prepare", at = @At("RETURN"))
	private void protectedProbe$end(PictureInPictureRenderState state, GuiRenderState gui, int scale, CallbackInfo ci) {
		WorkbenchCheck.end(state);
	}
}
