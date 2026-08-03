package dev.engine_room.flywheel.lib.model.baked;

import java.util.Iterator;

import org.jetbrains.annotations.Nullable;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.QuadInstance;

import dev.engine_room.flywheel.lib.model.SimpleModel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.BlockQuadOutput;
import net.minecraft.client.renderer.block.FluidRenderer;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

final class BakedModelBufferer {
	private static final ThreadLocal<ThreadLocalObjects> THREAD_LOCAL_OBJECTS = ThreadLocal.withInitial(ThreadLocalObjects::new);

	private BakedModelBufferer() {
	}

	/**
	 * Buffer a single baked quad collection (e.g. from {@link dev.engine_room.flywheel.lib.model.baked.PartialModel#get()}) into a SimpleModel.
	 * 26.1.2: quads 经 StandaloneModelLoader 烘焙后直接提取，不再需要 ModelBaker。
	 * poseStack 参数保留用于 API 兼容，26.1.2 的 BlockQuadOutput 直接输出坐标，变换不再应用。
	 */
	public static SimpleModel bufferModel(QuadCollection quads, BlockPos pos, BlockAndTintGetter level, BlockState state, @Nullable PoseStack poseStack, BlockMaterialFunction blockMaterialFunction) {
		ThreadLocalObjects objects = THREAD_LOCAL_OBJECTS.get();
		MeshEmitterManager<NeoforgeMeshEmitter> emitters = objects.emitters;

		emitters.prepare(blockMaterialFunction);

		// 26.1.2: QuadInstance 光照默认全亮（15728880），须显式从 level getter 取值，
		// 对齐 1.21.1 的 tesselateBlock 语义（无 level 时为 FULL_DARK 的 0）。
		// 否则全亮光照被烘焙进 mesh 顶点，shader 侧 max(实例光照, 顶点光照) 恒为全亮，
		// 实例每帧设置的动态光照被覆盖（昼夜不变化）。
		QuadInstance instance = new QuadInstance();
		instance.setLightCoords(LightCoordsUtil.pack(
				level.getBrightness(LightLayer.BLOCK, pos),
				level.getBrightness(LightLayer.SKY, pos)));

		for (BakedQuad quad : quads.getAll()) {
			NeoforgeMeshEmitter emitter = emitters.getEmitter(quad.materialInfo().layer());
			emitter.prepareForModelLayer(true);
			emitter.put(0, 0, 0, quad, instance);
		}

		return emitters.end();
	}

	public static SimpleModel bufferBlocks(Iterator<BlockPos> posIterator, BlockAndTintGetter level, @Nullable PoseStack poseStack, boolean renderFluids, BlockMaterialFunction blockMaterialFunction) {
		ThreadLocalObjects objects = THREAD_LOCAL_OBJECTS.get();
		if (poseStack == null) {
			poseStack = objects.identityPoseStack;
		}
		RandomSource random = objects.random;
		MeshEmitterManager<NeoforgeMeshEmitter> emitters = objects.emitters;

		emitters.prepare(blockMaterialFunction);

		var mc = Minecraft.getInstance();
		boolean aoEnabled = mc.options.ambientOcclusion().get();
		ModelBlockRenderer blockRenderer = new ModelBlockRenderer(aoEnabled, false, mc.getBlockColors());
		var blockModelSet = mc.getModelManager().getBlockStateModelSet();
		FluidRenderer fluidRenderer = new FluidRenderer(mc.getModelManager().getFluidStateModelSet());

		// 26.1.2: BlockQuadOutput 直接输出 quad + 已计算光照的 QuadInstance（ModelBlockRenderer 内部管理）
		BlockQuadOutput output = (x, y, z, quad, instance) -> {
			NeoforgeMeshEmitter emitter = emitters.getEmitter(quad.materialInfo().layer());
			emitter.put(x, y, z, quad, instance);
		};
		FluidRenderer.Output fluidOutput = layer -> {
			NeoforgeMeshEmitter emitter = emitters.getEmitter(layer);
			BufferBuilder builder = emitter.getBufferForFluid();
			return builder == null ? null : builder;
		};

		while (posIterator.hasNext()) {
			BlockPos pos = posIterator.next();
			BlockState state = level.getBlockState(pos);

			emitters.prepareForBlock();

			if (renderFluids) {
				FluidState fluidState = state.getFluidState();

				if (!fluidState.isEmpty()) {
					// 26.1.2: FluidRenderer 对 null builder 无防护，先预检材质再 tesselate（getBuffer 同 Material 幂等）
					var fluidModel = mc.getModelManager().getFluidStateModelSet().get(fluidState);
					if (emitters.getEmitter(fluidModel.layer()).getBufferForFluid() != null) {
						fluidRenderer.tesselate(level, pos, fluidOutput, state, fluidState);
					}
				}
			}

			if (state.getRenderShape() == RenderShape.MODEL) {
				// 26.1.2: BlockQuadOutput 直接输出世界坐标（旧 poseStack 变换语义由坐标基准保留）
				blockRenderer.tesselateBlock(output, (float) pos.getX(), (float) pos.getY(), (float) pos.getZ(), level, pos, state, blockModelSet.get(state), state.getSeed(pos));
			}
		}

		return emitters.end();
	}

	private static class ThreadLocalObjects {
		public final PoseStack identityPoseStack = new PoseStack();
		public final RandomSource random = RandomSource.createThreadLocalInstance();

		public final MeshEmitterManager<NeoforgeMeshEmitter> emitters = new MeshEmitterManager<>(NeoforgeMeshEmitter::new);
	}
}
