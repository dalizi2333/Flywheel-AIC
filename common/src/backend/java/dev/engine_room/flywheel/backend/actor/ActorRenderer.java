package dev.engine_room.flywheel.backend.actor;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.Set;

import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector4f;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;

import dev.engine_room.flywheel.lib.util.IdentifierUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.DynamicUniformStorage;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;

/**
 * Synchronous entity geometry submission for a world render pass. The caller selects the host
 * material and owns the pose. A renderer owns one stream of uniform pages across all meshes.
 * Close it with its meshes on reload, world teardown or context replacement.
 */
public final class ActorRenderer implements AutoCloseable {
	private static final Identifier ENTITY = Identifier.parse("minecraft:core/entity");
	private static final Set<String> FLAGS = Set.of("NO_CARDINAL_LIGHTING", "EMISSIVE", "NO_OVERLAY", "PER_FACE_LIGHTING");
	private static final Set<String> SAMPLERS = Set.of("Sampler0", "Sampler1", "Sampler2");
	private static final Set<String> UNIFORMS = Set.of("DynamicTransforms", "Projection", "Fog", "Lighting", "Globals");
	private static final Vector4f WHITE = new Vector4f(1);
	private static final Vector3f ZERO = new Vector3f();
	private static final Matrix4f IDENTITY = new Matrix4f();

	private final Map<RenderPipeline, Optional<RenderPipeline>> programs = new IdentityHashMap<>();
	private final DynamicUniformStorage<DynamicUniformStorage.DynamicUniform> stream =
			new DynamicUniformStorage<>("Flywheel actor poses", ActorPose.PAGE_BYTES, 4);
	private long lastFrame = Long.MIN_VALUE;
	private boolean closed;

	/** Check before taking ownership. The host must exclude outlines, stencil and texture transforms. */
	public boolean supports(RenderPipeline source) {
		return !closed && programs.computeIfAbsent(source, ActorRenderer::adapt).isPresent();
	}

	private static Optional<RenderPipeline> adapt(RenderPipeline source) {
		var defines = source.getShaderDefines();
		if (!source.getVertexShader().equals(ENTITY) || !source.getFragmentShader().equals(ENTITY)
				|| source.getVertexFormat() != DefaultVertexFormat.ENTITY || source.getVertexFormatMode() != VertexFormat.Mode.QUADS
				|| !FLAGS.containsAll(defines.flags()) || !SAMPLERS.containsAll(source.getSamplers())
				|| !source.getSamplers().contains("Sampler0") || !Set.of("ALPHA_CUTOUT").containsAll(defines.values().keySet())) {
			return Optional.empty();
		}

		var name = source.getLocation();
		var builder = RenderPipeline.builder()
				.withLocation(IdentifierUtil.id("pipeline/actor/" + name.getNamespace() + "/" + name.getPath()))
				.withVertexShader(IdentifierUtil.id("core/actor"))
				.withFragmentShader(ENTITY)
				.withShaderDefine("FLW_PAGE", ActorPose.PAGE)
				.withUniform("FlwActor", UniformType.UNIFORM_BUFFER)
				.withVertexFormat(DefaultVertexFormat.ENTITY, VertexFormat.Mode.QUADS)
				.withColorTargetState(source.getColorTargetState())
				.withDepthStencilState(Optional.ofNullable(source.getDepthStencilState()))
				.withCull(source.isCull())
				.withPolygonMode(source.getPolygonMode());
		for (var uniform : source.getUniforms()) {
			if (uniform.type() != UniformType.UNIFORM_BUFFER || !UNIFORMS.contains(uniform.name())) return Optional.empty();
			builder.withUniform(uniform.name(), uniform.type());
		}
		source.getSamplers().forEach(builder::withSampler);
		defines.flags().forEach(builder::withShaderDefine);
		String alpha = defines.values().get("ALPHA_CUTOUT");
		if (alpha != null) builder.withShaderDefine("ALPHA_CUTOUT", Float.parseFloat(alpha));
		var pipeline = builder.build();
		return RenderSystem.getDevice().precompilePipeline(pipeline).isValid() ? Optional.of(pipeline) : Optional.empty();
	}

	/** Returns the number of indexed draws. A fully hidden page requires no buffer update or draw. */
	public int draw(ActorMesh mesh, ActorPose pose, long frame, RenderPipeline source, AbstractTexture texture) {
		return draw(mesh, pose, frame, source, texture, IDENTITY);
	}

	/** Draw animated UVs without modifying the shared geometry. The matrix is copied during this call. */
	public int draw(ActorMesh mesh, ActorPose pose, long frame, RenderPipeline source, AbstractTexture texture, Matrix4fc uvTransform) {
		if (closed || mesh.vertices.isClosed() || mesh.partCount() != pose.size()) {
			throw new IllegalStateException("Closed renderer or invalid actor pose");
		}
		var pipeline = programs.getOrDefault(source, Optional.empty()).orElseThrow();
		if (frame != lastFrame) {
			if (lastFrame != Long.MIN_VALUE) stream.endFrame();
			lastFrame = frame;
		}
		int draws = 0;
		for (int i = 0; i + 1 < mesh.starts.length; i++) {
			int first = i * ActorPose.PAGE;
			if (!pose.preparePage(first)) continue;
			int base = mesh.starts[i];
			drawPage(mesh, pose, pipeline, texture, uvTransform, first, base, mesh.starts[i + 1] - base);
			draws++;
		}
		return draws;
	}

	private void drawPage(ActorMesh mesh, ActorPose pose, RenderPipeline pipeline, AbstractTexture texture, Matrix4fc uvTransform, int first, int base, int count) {
		// A fresh uniform identity is necessary when the operator reuses a mutable pose scratch.
		var palette = stream.writeUniform(buffer -> pose.write(buffer, first));
		var transforms = RenderSystem.getDynamicUniforms().writeTransform(new Matrix4f(RenderSystem.getModelViewMatrix()), WHITE, ZERO, uvTransform);
		var indices = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS);
		int length = VertexFormat.Mode.QUADS.indexCount(count);
		var elements = indices.getBuffer(length);
		var client = Minecraft.getInstance();
		var target = client.getMainRenderTarget();
		var color = RenderSystem.outputColorTextureOverride != null ? RenderSystem.outputColorTextureOverride : target.getColorTextureView();
		var depth = RenderSystem.outputDepthTextureOverride != null ? RenderSystem.outputDepthTextureOverride : target.getDepthTextureView();
		var encoder = RenderSystem.getDevice().createCommandEncoder();
		try (var pass = encoder.createRenderPass(() -> "Flywheel actor", color, OptionalInt.empty(), depth, OptionalDouble.empty())) {
			pass.setPipeline(pipeline);
			var scissor = RenderSystem.getScissorStateForRenderTypeDraws();
			if (scissor.enabled()) pass.enableScissor(scissor.x(), scissor.y(), scissor.width(), scissor.height());
			RenderSystem.bindDefaultUniforms(pass);
			pass.setUniform("DynamicTransforms", transforms);
			pass.setUniform("FlwActor", palette);
			pass.bindTexture("Sampler0", texture.getTextureView(), texture.getSampler());
			if (pipeline.getSamplers().contains("Sampler1")) {
				pass.bindTexture("Sampler1", client.gameRenderer.overlayTexture().getTextureView(),
						RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
			}
			if (pipeline.getSamplers().contains("Sampler2")) {
				pass.bindTexture("Sampler2", client.gameRenderer.levelLightmap(),
						RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
			}
			pass.setVertexBuffer(0, mesh.vertices);
			pass.setIndexBuffer(elements, indices.type());
			pass.drawIndexed(base, 0, length, 1);
		}
	}

	@Override
	public void close() {
		if (!closed) {
			closed = true;
			stream.close();
			programs.clear();
		}
	}
}
