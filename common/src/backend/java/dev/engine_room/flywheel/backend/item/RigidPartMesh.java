package dev.engine_room.flywheel.backend.item;

import java.nio.ByteOrder;
import java.util.function.BiConsumer;

import org.joml.Matrix4fc;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.CompareOp;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;

import dev.engine_room.flywheel.lib.util.IdentifierUtil;
import net.minecraft.client.renderer.DynamicUniformStorage;
import net.minecraft.resources.Identifier;

/**
 * Experimental resident cutout mesh for a set of independently posed rigid parts.
 * The host owns the render pass, target, projection, texture and lightmap. Local vertices
 * use the unextended ENTITY format. UV1 is reserved here because this pass has no overlay.
 * All methods run on the render thread. One owner releases the mesh after its last submission.
 */
public final class RigidPartMesh implements AutoCloseable {
	public static final int MAX_PARTS = PartRanges.MAX_PARTS;
	private static final int MATRIX_BYTES = 64;
	private static final RenderPipeline PIPELINE = cutoutBuilder(IdentifierUtil.id("pipeline/rigid_part_cutout"),
			Identifier.parse("minecraft:core/entity"))
			.build();

	// A transparent PIP starts with alpha zero. RGB-only world writes leave the entire mesh
	// invisible when the GUI later composites this target, even if all depth tests passed.
	private static final RenderPipeline PREVIEW = cutoutBuilder(IdentifierUtil.id("pipeline/rigid_part_preview"),
			Identifier.parse("minecraft:core/entity"))
			.withColorTargetState(ColorTargetState.DEFAULT)
			.build();

	/** Derive a host material (e.g. a lens mask) without changing the vertex layout or rebaking the mesh. */
	public static RenderPipeline.Builder cutoutBuilder(Identifier location, Identifier fragment) {
		return RenderPipeline.builder()
				.withLocation(location)
				.withVertexShader(IdentifierUtil.id("core/rigid_part_cutout"))
				.withFragmentShader(fragment)
				.withShaderDefine("NO_CARDINAL_LIGHTING")
				.withShaderDefine("NO_OVERLAY")
				.withShaderDefine("ALPHA_CUTOUT", 0.1f)
				.withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
				.withUniform("Projection", UniformType.UNIFORM_BUFFER)
				.withUniform("Fog", UniformType.UNIFORM_BUFFER)
				.withUniform("FlwPartTransforms", UniformType.UNIFORM_BUFFER)
				.withSampler("Sampler0")
				.withSampler("Sampler2")
				.withCull(false)
				.withVertexFormat(DefaultVertexFormat.ENTITY, VertexFormat.Mode.QUADS)
				.withDepthStencilState(new DepthStencilState(CompareOp.LESS_THAN_OR_EQUAL, true))
				.withColorTargetState(new ColorTargetState(java.util.Optional.empty(), ColorTargetState.WRITE_COLOR));
	}

	private final GpuBuffer vertices;
	private final int[] starts;
	private final DynamicUniformStorage<DynamicUniformStorage.DynamicUniform> transforms;
	private long lastFrame = Long.MIN_VALUE;
	private boolean closed;

	public static boolean supported() {
		return RenderSystem.getDevice().precompilePipeline(PIPELINE).isValid();
	}

	/**
	 * Bake all parts in model order. Each part contributes complete quads with a uniform
	 * part id and keeps its own vertex interval for a compatible single-part fallback.
	 */
	public RigidPartMesh(int[] counts, BiConsumer<Integer, BufferBuilder> writer) {
		starts = PartRanges.offsets(counts);
		var format = DefaultVertexFormat.ENTITY;
		int stride = format.getVertexSize();
		int idOffset = format.getOffset(VertexFormatElement.UV1);
		int bytes = Math.multiplyExact(vertexCount(), stride);
		try (var scratch = ByteBufferBuilder.exactlySized(bytes)) {
			// Fixed capacity keeps the base address stable. Check each interval even when totals match.
			long base = scratch.reserve(0);
			var builder = new BufferBuilder(scratch, VertexFormat.Mode.QUADS, format);
			for (int i = 0; i < counts.length; i++) {
				writer.accept(i, builder);
				if (scratch.reserve(0) - base != (long) starts[i + 1] * stride) {
					throw new IllegalArgumentException("Unexpected vertex count in part " + i);
				}
			}
			try (var data = builder.buildOrThrow()) {
				var buffer = data.vertexBuffer().order(ByteOrder.nativeOrder());
				if (data.drawState().vertexCount() != vertexCount() || buffer.remaining() != bytes || idOffset < 0) {
					throw new IllegalArgumentException("Unexpected rigid mesh payload");
				}
				for (int i = 0; i < counts.length; i++) {
					for (int v = starts[i]; v < starts[i + 1]; v++) {
						buffer.putShort(buffer.position() + v * stride + idOffset, (short) i);
					}
				}
				vertices = RenderSystem.getDevice().createBuffer(() -> "Flywheel rigid parts", GpuBuffer.USAGE_VERTEX, buffer);
			}
		}
		try {
			transforms = new DynamicUniformStorage<>("Flywheel part transforms", MATRIX_BYTES * MAX_PARTS, 1);
		} catch (RuntimeException | Error failure) {
			vertices.close();
			throw failure;
		}
	}

	public int firstVertex(int part) {
		return starts[part];
	}

	public int vertexCount() {
		return starts[starts.length - 1];
	}

	/** Borrowed for the fallback. Never close separately. */
	public GpuBuffer vertexBuffer() {
		return vertices;
	}

	/** Prepare outside the render pass. Consume the returned slice in this frame. */
	public GpuBufferSlice prepare(long frame, Matrix4fc[] poses) {
		if (closed || poses.length != starts.length - 1) {
			throw new IllegalStateException("Missing or incompatible part transforms");
		}
		begin(frame);
		return transforms.writeUniform(buffer -> {
			for (int i = 0; i < poses.length; i++) {
				poses[i].get(i * MATRIX_BYTES, buffer);
			}
		});
	}

	int partCount() {
		return starts.length - 1;
	}

	GpuBufferSlice prepareGroup(long frame, Matrix4fc[][] instances) {
		if (closed || !PartRanges.fits(partCount(), instances.length)) {
			throw new IllegalArgumentException("Incompatible rigid group");
		}
		for (var parts : instances) {
			if (parts.length != partCount()) throw new IllegalArgumentException("Mismatched rigid layout");
		}
		if (instances.length == 1) return prepare(frame, instances[0]);
		begin(frame);
		return transforms.writeUniform(buffer -> {
			for (int slot = 0; slot < instances.length; slot++) {
				var parts = instances[slot];
				for (int i = 0; i < parts.length; i++) {
					parts[i].get((slot * PartRanges.GROUP_STRIDE + i) * MATRIX_BYTES, buffer);
				}
			}
		});
	}

	private void begin(long frame) {
		if (lastFrame != frame) {
			if (lastFrame != Long.MIN_VALUE) {
				transforms.endFrame();
			}
			lastFrame = frame;
		}
	}

	public static RenderPipeline previewPipeline() {
		return PREVIEW;
	}

	public static RenderPipeline pipeline() {
		return PIPELINE;
	}

	/** Caller binds the pipeline and all shared uniforms and samplers first. */
	public void draw(RenderPass pass, GpuBufferSlice palette, GpuBuffer indices, VertexFormat.IndexType indexType) {
		pass.setUniform("FlwPartTransforms", palette);
		pass.setVertexBuffer(0, vertices);
		pass.setIndexBuffer(indices, indexType);
		pass.drawIndexed(0, 0, VertexFormat.Mode.QUADS.indexCount(vertexCount()), 1);
	}

	@Override
	public void close() {
		if (!closed) {
			closed = true;
			transforms.close();
			vertices.close();
		}
	}
}
