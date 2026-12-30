package dev.engine_room.flywheel.actorcheck.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import dev.engine_room.flywheel.actorcheck.AtlasTiming;
import net.minecraft.client.gui.render.GuiItemAtlas;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.item.TrackingItemStackRenderState;

/** Only registered by the separate fixture mod with -HandAtlas. */
@Mixin(GuiItemAtlas.class)
abstract class GuiItemAtlasMixin {
	@Inject(method = "getOrUpdate", at = @At("HEAD"))
	private void actor$start(TrackingItemStackRenderState item, CallbackInfoReturnable<GuiItemAtlas.SlotView> cir) {
		AtlasTiming.begin(item);
	}

	@Inject(method = "drawToSlot", at = @At("HEAD"))
	private void actor$redraw(int x, int y, boolean clear, ItemStackRenderState item, CallbackInfo ci) {
		AtlasTiming.redraw(clear);
	}

	@Inject(method = "getOrUpdate", at = @At("RETURN"))
	private void actor$end(TrackingItemStackRenderState item, CallbackInfoReturnable<GuiItemAtlas.SlotView> cir) {
		AtlasTiming.end(cir.getReturnValue());
	}
}
