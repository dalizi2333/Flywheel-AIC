package dev.engine_room.flywheel.s0.mixin;

import java.nio.ByteBuffer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import dev.engine_room.flywheel.backend.item.GpuItemRenderer;
import dev.engine_room.flywheel.s0.FrameStats;
import dev.engine_room.flywheel.s0.CompatibilityCheck;
import net.minecraft.client.renderer.SubmitNodeStorage;

@Mixin(GpuItemRenderer.class)
abstract class GpuItemRendererMixin {
	@Inject(method = "draw", at = @At("HEAD"))
	private static void s0$begin(SubmitNodeStorage.ItemSubmit item, CallbackInfoReturnable<Boolean> cir) {
		if (FrameStats.current != null) {
			FrameStats.current.beginItem(item);
		}
	}

	@Inject(method = "draw", at = @At("RETURN"))
	private static void s0$end(SubmitNodeStorage.ItemSubmit item, CallbackInfoReturnable<Boolean> cir) {
		CompatibilityCheck.item(item, cir.getReturnValueZ());
		if (FrameStats.current != null) {
			FrameStats.current.endItem(cir.getReturnValueZ());
		}
	}

	@ModifyArg(method = "upload", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/GpuDevice;createBuffer(Ljava/util/function/Supplier;ILjava/nio/ByteBuffer;)Lcom/mojang/blaze3d/buffers/GpuBuffer;"), index = 2)
	private static ByteBuffer s0$upload(ByteBuffer data) {
		if (FrameStats.current != null) {
			FrameStats.current.upload(data.remaining());
		}
		return data;
	}
}
