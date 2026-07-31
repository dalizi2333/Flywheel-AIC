package dev.engine_room.flywheel.lib.model.baked;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.QuadInstance;

import dev.engine_room.flywheel.api.material.Material;
import dev.engine_room.flywheel.lib.model.ModelUtil;
import net.minecraft.client.renderer.block.BlockQuadOutput;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.resources.model.geometry.BakedQuad;

@ApiStatus.Internal
public class NeoforgeMeshEmitter extends MeshEmitter implements BlockQuadOutput {
	private final ChunkSectionLayer layer;

	private boolean defaultAo;

	NeoforgeMeshEmitter(ByteBufferBuilderStack byteBufferBuilderStack, ChunkSectionLayer layer) {
		super(byteBufferBuilderStack, layer);
		this.layer = layer;
	}

	/**
	 * Some mods have custom hooks to determine the default AO. In 26.1.2 the AO is decided per
	 * {@link net.minecraft.client.renderer.block.dispatch.BlockStateModelPart} inside ModelBlockRenderer,
	 * so this flag is combined with {@link BakedQuad.MaterialInfo#ambientOcclusion()} when picking a material.
	 */
	public void prepareForModelLayer(boolean defaultAo) {
		this.defaultAo = defaultAo;
	}

	@Override
	public void put(float x, float y, float z, BakedQuad quad, QuadInstance instance) {
		boolean shade = quad.materialInfo().shade();
		boolean ao = quad.materialInfo().ambientOcclusion() && defaultAo;
		// 26.1.2: 材质键不能用 quad.materialInfo().itemRenderType()（item 系 RenderType，与 ModelUtil.CHUNK_LAYERS 的 entity 系引用不相等），
		// 改用 layer.ordinal() 映射到 CHUNK_LAYERS 的下标
		Material key = blockMaterialFunction.apply(ModelUtil.CHUNK_LAYERS[quad.materialInfo().layer().ordinal()], shade, ao);
		if (key != null) {
			BufferBuilder bufferBuilder = getBuffer(key);
			if (bufferBuilder != null) {
				bufferBuilder.putBlockBakedQuad(x, y, z, quad, instance);
			}
		}
	}

	/**
	 * Get a buffer for fluid rendering (no per-quad material info available).
	 */
	@Nullable
	public BufferBuilder getBufferForFluid() {
		Material key = blockMaterialFunction.apply(ModelUtil.CHUNK_LAYERS[layer.ordinal()], true, false);
		if (key != null) {
			return getBuffer(key);
		} else {
			return null;
		}
	}
}
