package dev.engine_room.flywheel.protectedprobe.mixin;

import static org.lwjgl.opengl.GL15C.*;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import com.mojang.blaze3d.systems.RenderPass;
import dev.engine_room.flywheel.backend.item.RigidPartMesh;
import dev.engine_room.flywheel.protectedprobe.GunCheck;
import dev.engine_room.flywheel.protectedprobe.SubmissionProbe;
import dev.engine_room.flywheel.protectedprobe.WorkbenchCheck;
import dev.engine_room.flywheel.protectedprobe.WorkbenchMeshCheck;

/** Test JVM only. Prove that a submitted mesh passes depth testing without saving any pixels. */
@Mixin(value = RigidPartMesh.class, remap = false)
abstract class WorldSamplesMixin {
	@Redirect(method = "draw", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderPass;drawIndexed(IIII)V"))
	private void protectedProbe$samples(RenderPass pass, int base, int first, int count, int instances) {
		if (SubmissionProbe.replaying() || !GunCheck.measureWorld()) {
			SubmissionProbe.draw(instances);
			pass.drawIndexed(base, first, count, instances);
			return;
		}
		int query = glGenQueries();
		try {
			glBeginQuery(GL_SAMPLES_PASSED, query);
			try {
				pass.drawIndexed(base, first, count, instances);
			} finally {
				glEndQuery(GL_SAMPLES_PASSED);
			}
			int passed = glGetQueryObjecti(query, GL_QUERY_RESULT);
			if (WorkbenchCheck.drawing())
				WorkbenchMeshCheck.measured((RigidPartMesh) (Object) this, count, instances, passed);
			else GunCheck.samples(passed);
		} finally {
			glDeleteQueries(query);
		}
	}
}
