package dev.engine_room.flywheel.backend.item;

import java.util.OptionalDouble;
import java.util.OptionalInt;

import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector4f;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.VertexFormat;

import dev.engine_room.flywheel.lib.util.IdentifierUtil;
import net.minecraft.resources.Identifier;

/**
 * Synchronous, same-mesh cutouts only. All instances must share the render target, material, light,
 * scissor, view and projection. No sorting, asynchronous references, Iris overrides or scope masks.
 * Grouping divides the existing palette into four regions. The ungrouped layout stays unchanged.
 */
public final class RigidPartPass {
	private static final Vector4f WHITE = new Vector4f(1);
	private static final Vector3f ZERO = new Vector3f();
	private static final Matrix4f IDENTITY = new Matrix4f();
	private static final RenderPipeline GROUP = RigidPartMesh.cutoutBuilder(
			IdentifierUtil.id("pipeline/rigid_part_group"), Identifier.parse("minecraft:core/entity"))
			.withShaderDefine("FLW_PART_STRIDE", PartRanges.GROUP_STRIDE).build();

	private RigidPartPass() {
	}

	/** Call at setup, before suppressing the host path. Never retry after starting a pass. */
	public static boolean supported() {
		return RigidPartMesh.supported() && RenderSystem.getDevice().precompilePipeline(GROUP).isValid();
	}

	public static boolean fits(RigidPartMesh mesh, int count) {
		return PartRanges.fits(mesh.partCount(), count);
	}

	public static void draw(RigidPartMesh mesh, long frame, Matrix4fc[][] instances,
			GpuTextureView color, GpuTextureView depth, GpuTextureView texture, GpuTextureView lightmap,
			GpuSampler linear, GpuSampler nearest) {
		var palette = mesh.prepareGroup(frame, instances);
		var transforms = RenderSystem.getDynamicUniforms().writeTransform(
				new Matrix4f(RenderSystem.getModelViewMatrix()), WHITE, ZERO, IDENTITY);
		var indices = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS);
		int count = VertexFormat.Mode.QUADS.indexCount(mesh.vertexCount());
		var buffer = indices.getBuffer(count);
		var encoder = RenderSystem.getDevice().createCommandEncoder();
		try (var pass = encoder.createRenderPass(() -> "Flywheel rigid group",
				color, OptionalInt.empty(), depth, OptionalDouble.empty())) {
			pass.setPipeline(instances.length == 1 ? RigidPartMesh.pipeline() : GROUP);
			var scissor = RenderSystem.getScissorStateForRenderTypeDraws();
			if (scissor.enabled()) pass.enableScissor(scissor.x(), scissor.y(), scissor.width(), scissor.height());
			RenderSystem.bindDefaultUniforms(pass);
			pass.setUniform("DynamicTransforms", transforms);
			pass.bindTexture("Sampler0", texture, linear);
			pass.bindTexture("Sampler2", lightmap, nearest);
			pass.setUniform("FlwPartTransforms", palette);
			pass.setVertexBuffer(0, mesh.vertexBuffer());
			pass.setIndexBuffer(buffer, indices.type());
			pass.drawIndexed(0, 0, count, instances.length);
		}
	}
}
