package dev.engine_room.flywheel.lib.model.baked;

import java.util.Arrays;

import org.jetbrains.annotations.UnknownNullability;

import com.google.common.collect.ImmutableList;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;

import dev.engine_room.flywheel.api.material.Material;
import dev.engine_room.flywheel.api.model.Mesh;
import dev.engine_room.flywheel.api.model.Model;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;

class MeshEmitter {
	private static final int INITIAL_CAPACITY = 1;

	/**
	 * 26.1.2: MC 的 {@link net.minecraft.client.renderer.chunk.ChunkSectionLayer#vertexFormat()}
	 * （= {@code DefaultVertexFormat.BLOCK}）已移除 NORMAL 元素（仅 Position/Color/UV0/UV2，28B），
	 * 且 BufferBuilder 的 fastFormat 分支只在 ENTITY 格式下写法线——直接复用会导致顶点缓冲无法线，
	 * {@link MeshHelper#blockVerticesToMesh} 复制 31 字节时把下一顶点的 Position 读成法线。
	 * 自定义格式补齐 NORMAL（3×BYTE 归一化），字节布局与 NoOverlayVertexView 的 31B 前缀一致；
	 * 走 BufferBuilder 通用写入路径，setOverlay 对缺失的 UV1 元素安全跳过。
	 */
	private static final VertexFormat BLOCK_VERTEX_FORMAT = VertexFormat.builder()
			.add("Position", VertexFormatElement.POSITION)
			.add("Color", VertexFormatElement.COLOR)
			.add("UV0", VertexFormatElement.UV0)
			.add("UV2", VertexFormatElement.UV2)
			.add("Normal", VertexFormatElement.NORMAL)
			.padding(1) // 31B + 1B padding = 32B，满足 MC 26.1.2 的 4 字节对齐校验
			.build();

	private final ByteBufferBuilderStack byteBufferBuilderStack;
	private final ChunkSectionLayer layer;

	private Material @UnknownNullability [] materials = new Material[INITIAL_CAPACITY];
	private BufferBuilder @UnknownNullability [] bufferBuilders = new BufferBuilder[INITIAL_CAPACITY];

	// The number of valid elements in the above parallel arrays.
	private int numBufferBuildersPopulated = 0;

	@UnknownNullability
	BlockMaterialFunction blockMaterialFunction;

	private int currentIndex = 0;

	MeshEmitter(ByteBufferBuilderStack byteBufferBuilderStack, ChunkSectionLayer layer) {
		this.byteBufferBuilderStack = byteBufferBuilderStack;
		this.layer = layer;
	}

	public void prepare(BlockMaterialFunction blockMaterialFunction) {
		this.blockMaterialFunction = blockMaterialFunction;
	}

	public void prepareForBlock() {
		// Quad render order within blocks must be preserved for correctness, however between blocks we should try to
		// reduce the number of generated meshes as much as possible. Here we reset the head index without flushing
		// any buffers, so that the next block can start over scanning through the parallel arrays looking for a
		// matching Material/BufferBuilder pair.
		currentIndex = 0;
	}

	public void end(ImmutableList.Builder<Model.ConfiguredMesh> out) {
		for (int index = 0; index < numBufferBuildersPopulated; index++) {
			var renderedBuffer = bufferBuilders[index].build();

			if (renderedBuffer != null) {
				Material material = materials[index];
				Mesh mesh = MeshHelper.blockVerticesToMesh(renderedBuffer, "source=ModelBuilder" + ",material=" + material);
				out.add(new Model.ConfiguredMesh(material, mesh));
				renderedBuffer.close();
			}
		}

		// Not strictly necessary to clear the arrays, but best not to hold on to references for too long here.
		Arrays.fill(bufferBuilders, 0, numBufferBuildersPopulated, null);
		Arrays.fill(materials, 0, numBufferBuildersPopulated, null);

		currentIndex = 0;
		numBufferBuildersPopulated = 0;
		blockMaterialFunction = null;
	}

	public BufferBuilder getBuffer(Material material) {
		// First, scan through and try to find a matching Material.
		while (currentIndex < numBufferBuildersPopulated) {
			if (material.equals(materials[currentIndex])) {
				// Return the matching BufferBuilder, but do not increment as we
				// may still be able to use the same BufferBuilder in the next quad.
				return bufferBuilders[currentIndex];
			}
			++currentIndex;
		}

		// Nothing matched so we need to grab a new BufferBuilder.
		// Make sure we have room to represent it in the arrays.
		if (currentIndex >= materials.length) {
			// Only technically need to grow one at a time here, but doubling is
			// fine and should reduce the number of reallocations.
			resize(materials.length * 2);
		}

		ByteBufferBuilder byteBufferBuilder = byteBufferBuilderStack.nextOrCreate();

		// 26.1.2: 用含 NORMAL 的自定义格式（layer.vertexFormat() 的 BLOCK 格式已无法线）
		BufferBuilder bufferBuilder = new BufferBuilder(byteBufferBuilder, layer.pipeline().getVertexFormatMode(), BLOCK_VERTEX_FORMAT);

		// currentIndex == numBufferBuildersPopulated here.
		materials[currentIndex] = material;
		bufferBuilders[currentIndex] = bufferBuilder;

		// Again, do not increment currentIndex so we can re-use the new
		// BufferBuilder for the next quad if it matches.
		++numBufferBuildersPopulated;

		return bufferBuilder;
	}

	private void resize(int capacity) {
		BufferBuilder[] newBufferBuilders = new BufferBuilder[capacity];
		Material[] newMaterials = new Material[capacity];

		System.arraycopy(bufferBuilders, 0, newBufferBuilders, 0, numBufferBuildersPopulated);
		System.arraycopy(materials, 0, newMaterials, 0, numBufferBuildersPopulated);

		bufferBuilders = newBufferBuilders;
		materials = newMaterials;
	}
}
