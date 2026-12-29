package dev.engine_room.flywheel.s0.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import dev.engine_room.flywheel.s0.FrameStats;
import dev.engine_room.flywheel.s0.CompatibilityCheck;
import net.minecraft.client.gui.render.GuiItemAtlas;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.item.TrackingItemStackRenderState;

@Mixin(GuiItemAtlas.class)
abstract class GuiItemAtlasMixin {
	@Inject(method = "getOrUpdate", at = @At("HEAD"))
	private void s0$markAnimated(TrackingItemStackRenderState item, CallbackInfoReturnable<GuiItemAtlas.SlotView> cir) {
		var frame = FrameStats.current;
		if (frame != null && frame.forceRedraw() && frame.isGear(item)) {
			item.setAnimated();
		}
	}

	@Inject(method = "getOrUpdate", at = @At("RETURN"))
	private void s0$lookup(TrackingItemStackRenderState item, CallbackInfoReturnable<GuiItemAtlas.SlotView> cir) {
		CompatibilityCheck.lookup(item, cir.getReturnValue());
		if (FrameStats.current != null && cir.getReturnValue() != null && FrameStats.current.isGear(item)) {
			FrameStats.current.lookup();
		}
	}

	@Inject(method = "drawToSlot", at = @At("HEAD"))
	private void s0$redraw(int x, int y, boolean clear, ItemStackRenderState item, CallbackInfo ci) {
		CompatibilityCheck.redraw(item);
		if (FrameStats.current != null && FrameStats.current.isGear(item)) {
			FrameStats.current.redraw();
		}
	}
}
