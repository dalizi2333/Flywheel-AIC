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
import net.minecraft.client.renderer.block.dispatch.BlockModelRotation;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ModelBakery;
import net.minecraft.client.resources.model.ResolvedModel;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

final class BakedModelBufferer {
	private static final ThreadLocal<ThreadLocalObjects> THREAD_LOCAL_OBJECTS = ThreadLocal.withInitial(ThreadLocalObjects::new);

	private BakedModelBufferer() {
	}

	/**
	 * 26.1.2: ModelBaker 只在烘焙流程内部可用（ModelBakery.ModelBakerImpl），外部无公开入口，
	 * 通过反射按类型从 ModelBakery 中取出。
	 */
	private static ModelBaker getBaker() {
		try {
			var bakery = Minecraft.getInstance().getModelManager().getModelBakery();
			for (var field : ModelBakery.class.getDeclaredFields()) {
				field.setAccessible(true);
				if (ModelBaker.class.isAssignableFrom(field.getType())) {
					return (ModelBaker) field.get(bakery);
			}
		}
		throw new IllegalStateException("No ModelBaker field found in ModelBakery");
	} catch (ReflectiveOperationException e) {
		throw new RuntimeException("Failed to access ModelBaker", e);
	}
}

	/**
	 * Buffer a single resolved model (e.g. PartialModel) into a SimpleModel.
	 * 26.1.2: quads 从 ResolvedModel.getTopGeometry().bakeTopGeometry 提取，不再经 ModelBlockRenderer。
	 * poseStack 参数保留用于 API 兼容，26.1.2 的 BlockQuadOutput 直接输出坐标，变换不再应用。
	 */
	public static SimpleModel bufferModel(ResolvedModel model, BlockPos pos, BlockAndTintGetter level, BlockState state, @Nullable PoseStack poseStack, BlockMaterialFunction blockMaterialFunction) {
		ThreadLocalObjects objects = THREAD_LOCAL_OBJECTS.get();
		MeshEmitterManager<NeoforgeMeshEmitter> emitters = objects.emitters;

		emitters.prepare(blockMaterialFunction);

		QuadCollection quads = model.bakeTopGeometry(
				model.getTopTextureSlots(),
				getBaker(),
				BlockModelRotation.IDENTITY
		);

		for (BakedQuad quad : quads.getAll()) {
			NeoforgeMeshEmitter emitter = emitters.getEmitter(quad.materialInfo().layer());
			emitter.prepareForModelLayer(true);
			emitter.put(0, 0, 0, quad, new QuadInstance());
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
					fluidRenderer.tesselate(level, pos, fluidOutput, state, fluidState);
				}
			}

			if (state.getRenderShape() == RenderShape.MODEL) {
				poseStack.pushPose();
				poseStack.translate(pos.getX(), pos.getY(), pos.getZ());
				blockRenderer.tesselateBlock(output, 0, 0, 0, level, pos, state, blockModelSet.get(state), state.getSeed(pos));
				poseStack.popPose();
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
