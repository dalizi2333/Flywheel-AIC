package dev.engine_room.flywheel.s0.mixin;

import java.util.List;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import dev.engine_room.flywheel.s0.FrameStats;
import net.minecraft.client.renderer.SubmitNodeCollection;
import net.minecraft.client.resources.model.geometry.BakedQuad;

@Mixin(SubmitNodeCollection.class)
abstract class SubmitNodeCollectionMixin {
	@ModifyVariable(method = "submitItem", at = @At("HEAD"), argsOnly = true)
	private List<BakedQuad> s0$useGear(List<BakedQuad> quads) {
		var frame = FrameStats.current;
		return frame != null ? frame.selectMesh(quads) : quads;
	}
}
