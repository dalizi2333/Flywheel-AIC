package dev.engine_room.flywheel.protectedprobe.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import dev.engine_room.flywheel.protectedprobe.AtlasCheck;
import net.minecraft.client.gui.render.GuiItemAtlas;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.item.TrackingItemStackRenderState;

@Mixin(GuiItemAtlas.class)
abstract class GuiItemAtlasMixin {
	@Inject(method = "getOrUpdate", at = @At("RETURN"))
	private void protectedProbe$slot(TrackingItemStackRenderState item, CallbackInfoReturnable<GuiItemAtlas.SlotView> cir) {
		AtlasCheck.lookup(item, cir.getReturnValue());
	}

	@Inject(method = "drawToSlot", at = @At("HEAD"))
	private void protectedProbe$open(int x, int y, boolean clear, ItemStackRenderState item, CallbackInfo ci) {
		AtlasCheck.begin(item);
	}

	@Inject(method = "drawToSlot", at = @At("RETURN"))
	private void protectedProbe$close(int x, int y, boolean clear, ItemStackRenderState item, CallbackInfo ci) {
		AtlasCheck.end();
	}
}
