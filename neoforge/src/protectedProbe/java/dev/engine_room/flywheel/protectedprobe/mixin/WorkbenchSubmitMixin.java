package dev.engine_room.flywheel.protectedprobe.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.vertex.MeshData;

import dev.engine_room.flywheel.protectedprobe.WorkbenchCheck;
import dev.engine_room.flywheel.protectedprobe.AtlasCheck;
import dev.engine_room.flywheel.protectedprobe.PartCheck;
import net.minecraft.client.renderer.rendertype.RenderType;

/** Count only indexed draws inside the tested table's own offscreen color/depth pass. */
@Mixin(value = RenderType.class, remap = false)
abstract class WorkbenchSubmitMixin {
	@Redirect(method = "draw", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderPass;drawIndexed(IIII)V"))
	private void protectedProbe$draw(RenderPass pass, int base, int first, int count, int instances, MeshData mesh) {
		if (AtlasCheck.draw((RenderType) (Object) this, pass, base, first, count, instances)) return;
		if (PartCheck.draw((RenderType) (Object) this, pass, base, first, count, instances, mesh)) return;
		if (WorkbenchCheck.drawing())
			WorkbenchCheck.measure((RenderType) (Object) this, pass, base, first, count, instances, mesh.drawState().vertexCount());
		else pass.drawIndexed(base, first, count, instances);
	}
}
