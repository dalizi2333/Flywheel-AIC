package dev.engine_room.flywheel.backend.engine.instancing;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.OptionalDouble;
import java.util.OptionalInt;

import org.jetbrains.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.vertex.VertexFormat;

import dev.engine_room.flywheel.api.backend.Engine;
import dev.engine_room.flywheel.api.instance.Instance;
import dev.engine_room.flywheel.api.material.Material;
import dev.engine_room.flywheel.api.material.Transparency;
import dev.engine_room.flywheel.backend.BackendConfig;
import dev.engine_room.flywheel.backend.FlwBackend;
import dev.engine_room.flywheel.backend.compile.FlwPipelines;
import dev.engine_room.flywheel.backend.compile.FlwPrograms;
import dev.engine_room.flywheel.backend.compile.InstancingPrograms;
import dev.engine_room.flywheel.backend.compile.PipelineCompiler;
import dev.engine_room.flywheel.backend.engine.AbstractInstancer;
import dev.engine_room.flywheel.backend.engine.DrawManager;
import dev.engine_room.flywheel.backend.engine.GroupKey;
import dev.engine_room.flywheel.backend.engine.InstancerKey;
import dev.engine_room.flywheel.backend.engine.LightStorage;
import dev.engine_room.flywheel.backend.engine.MaterialEncoder;
import dev.engine_room.flywheel.backend.engine.MaterialRenderState;
import dev.engine_room.flywheel.backend.engine.MeshPool;
import dev.engine_room.flywheel.backend.engine.embed.EnvironmentStorage;
import dev.engine_room.flywheel.backend.engine.uniform.MaterialBlock;
import dev.engine_room.flywheel.backend.engine.uniform.Uniforms;
import dev.engine_room.flywheel.lib.memory.MemoryBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.DynamicUniformStorage;

/**
 * 26.1.2 C 组: Instancing 后端已切换 RenderPipeline 委托路径（RenderPass 绘制）。
 * 实例数据/光照 texel buffer 为 RED8I GpuBuffer；材质参数块（_FlwMaterialUniforms）
 * 每 draw 上传一个对齐 slice；OIT 与 crumbling 尚未委托（C10 范围），跳过并记日志。
 */
public class InstancedDrawManager extends DrawManager<InstancedInstancer<?>> {
	private static final Comparator<InstancedDraw> DRAW_COMPARATOR = Comparator.comparingInt(InstancedDraw::bias)
			.thenComparingInt(InstancedDraw::indexOfMeshInModel)
			.thenComparing(InstancedDraw::material, MaterialRenderState.COMPARATOR);

	private final List<InstancedDraw> allDraws = new ArrayList<>();
	private boolean needSort = false;

	private final List<InstancedDraw> draws = new ArrayList<>();
	private final List<InstancedDraw> oitDraws = new ArrayList<>();

	private final InstancingPrograms programs;
	/**
	 * A map of vertex types to their mesh pools.
	 */
	private final MeshPool meshPool;
	private final InstancedLight light;

	/**
	 * 26.1.2 C3: BUFFER 模式（默认）的材质块持久 buffer（单个 GpuBuffer + mapBuffer，无 fence 同步）。
	 */
	@Nullable
	private GpuBuffer materialBuffer;

	/**
	 * 26.1.2 C3: RING_BUFFER 模式（可选）的环形 UBO 存储，按需懒创建。
	 */
	@Nullable
	private DynamicUniformStorage<MaterialBlock> materialStorage;

	/**
	 * C12: upload 阶段产出的本帧材质块 slice，供 draw 阶段（FrameGraph executes）使用。
	 */
	@Nullable
	private GpuBufferSlice[] materialSlices;
	/**
	 * C12: upload 阶段产出的本帧 UBO slice，供 draw 阶段（FrameGraph executes）使用。
	 */
	@Nullable
	private GpuBufferSlice[] uboSlices;

	public InstancedDrawManager(InstancingPrograms programs) {
		programs.acquire();
		this.programs = programs;

		meshPool = new MeshPool();
		light = new InstancedLight();
	}

	/**
	 * 26.1.2 C12-eq-revert: 恢复基线融合渲染路径（默认 AFTER_OPAQUE 模式使用）。
	 * 单 encoder 完成上传+绘制，无字段暂存，严格等价 dev-aic 基线；
	 * {@link #upload} + {@link #draw} 为 FRAME_START 拆分路径（上传提前到 FrameGraphSetupEvent）。
	 */
	@Override
	public void render(LightStorage lightStorage, EnvironmentStorage environmentStorage) {
		super.render(lightStorage, environmentStorage);

		this.instancers.values()
						.removeIf(instancer -> {
			if (instancer.instanceCount() == 0) {
				instancer.delete();
				return true;
			} else {
				return false;
			}
		});

		// Remove the draw calls for any instancers we deleted.
		needSort |= allDraws.removeIf(InstancedDraw::deleted);

		if (needSort) {
			allDraws.sort(DRAW_COMPARATOR);

			draws.clear();
			oitDraws.clear();

			for (var draw : allDraws) {
				if (draw.material()
								.transparency() == Transparency.ORDER_INDEPENDENT) {
					oitDraws.add(draw);
				} else {
					draws.add(draw);
				}
			}

			needSort = false;
		}

		if (allDraws.isEmpty()) {
			return;
		}

		// 26.1.2 C 组: OIT 浮点格式墙（TextureFormat 无 RGBA16F/R32F），OIT 材质尚未委托，跳过
		if (!oitDraws.isEmpty()) {
			FlwBackend.LOGGER.warn("Instancing 后端 OIT 材质未委托 RenderPipeline（C10 范围），跳过 {} 个 draw", oitDraws.size());
		}

		var device = RenderSystem.getDevice();
		var encoder = device.createCommandEncoder();

		for (var instancer : instancers.values()) {
			instancer.updateBuffer(encoder);
		}

		meshPool.flush(encoder);
		light.flush(lightStorage, encoder);

		// 26.1.2 C3: 材质块上传方式由配置决定（BUFFER=单 buffer 无 fence，RING_BUFFER=环形 UBO）
		GpuBufferSlice[] materialSlices;
		if (BackendConfig.INSTANCE.materialUploadMode() == BackendConfig.MaterialUploadMode.BUFFER) {
			materialSlices = uploadMaterialBlocks(encoder);
		} else {
			materialSlices = uploadMaterialBlocksRing(encoder);
		}

		// UBO 上传必须在 createRenderPass 之前（MC 禁止 pass 内 writeToBuffer）
		var uboSlices = Uniforms.uploadAll(encoder);

		// 绘制目标：等价基线（shader transparency 开启时绘制到 item entity 合成目标，否则主目标）
		RenderTarget target = DrawManager.renderTargetForFrame();

		try (RenderPass pass = encoder.createRenderPass(
						() -> "Flywheel instancing",
						target.getColorTextureView(),
						OptionalInt.empty(),
						target.getDepthTextureView(),
						OptionalDouble.empty())) {
			RenderSystem.bindDefaultUniforms(pass);
			Uniforms.bindToPass(pass, uboSlices);

			var vbo = meshPool.gpuVbo();
			var ebo = meshPool.gpuEbo();
			if (vbo == null || ebo == null) {
				return;
			}
			pass.setVertexBuffer(0, vbo);
			pass.setIndexBuffer(ebo, VertexFormat.IndexType.INT);

			for (int i = 0; i < draws.size(); i++) {
				submitDraw(pass, draws.get(i), materialSlices[i]);
			}
		}
	}

	@Override
	public void upload(LightStorage lightStorage, EnvironmentStorage environmentStorage) {
		flushInitializations();

		this.instancers.values()
				.removeIf(instancer -> {
			if (instancer.instanceCount() == 0) {
				instancer.delete();
				return true;
			} else {
				return false;
			}
		});

		// Remove the draw calls for any instancers we deleted.
		needSort |= allDraws.removeIf(InstancedDraw::deleted);

		if (needSort) {
			allDraws.sort(DRAW_COMPARATOR);

			draws.clear();
			oitDraws.clear();

			for (var draw : allDraws) {
				if (draw.material()
						.transparency() == Transparency.ORDER_INDEPENDENT) {
					oitDraws.add(draw);
				} else {
					draws.add(draw);
				}
			}

			needSort = false;
		}

		if (allDraws.isEmpty()) {
			return;
		}

		// 26.1.2 C 组: OIT 浮点格式墙（TextureFormat 无 RGBA16F/R32F），OIT 材质尚未委托，跳过
		if (!oitDraws.isEmpty()) {
			FlwBackend.LOGGER.warn("Instancing 后端 OIT 材质未委托 RenderPipeline（C10 范围），跳过 {} 个 draw", oitDraws.size());
		}

		var device = RenderSystem.getDevice();
		var encoder = device.createCommandEncoder();

		for (var instancer : instancers.values()) {
			instancer.updateBuffer(encoder);
		}

		meshPool.flush(encoder);
		light.flush(lightStorage, encoder);

		// 26.1.2 C3: 材质块上传方式由配置决定（BUFFER=单 buffer 无 fence，RING_BUFFER=环形 UBO）
		GpuBufferSlice[] materialSlices;
		if (BackendConfig.INSTANCE.materialUploadMode() == BackendConfig.MaterialUploadMode.BUFFER) {
			materialSlices = uploadMaterialBlocks(encoder);
		} else {
			materialSlices = uploadMaterialBlocksRing(encoder);
		}

		// UBO 上传必须在 createRenderPass 之前（MC 禁止 pass 内 writeToBuffer）
		var uboSlices = Uniforms.uploadAll(encoder);

		this.materialSlices = materialSlices;
		this.uboSlices = uboSlices;
	}

	@Override
	public void draw(RenderTarget target) {
		if (materialSlices == null || uboSlices == null) {
			return;
		}

		var encoder = RenderSystem.getDevice()
				.createCommandEncoder();

		try (RenderPass pass = encoder.createRenderPass(
				() -> "Flywheel instancing",
				target.getColorTextureView(),
				OptionalInt.empty(),
				target.getDepthTextureView(),
				OptionalDouble.empty())) {
			RenderSystem.bindDefaultUniforms(pass);
			Uniforms.bindToPass(pass, uboSlices);

			var vbo = meshPool.gpuVbo();
			var ebo = meshPool.gpuEbo();
			if (vbo == null || ebo == null) {
				return;
			}
			pass.setVertexBuffer(0, vbo);
			pass.setIndexBuffer(ebo, VertexFormat.IndexType.INT);

			for (int i = 0; i < draws.size(); i++) {
				submitDraw(pass, draws.get(i), materialSlices[i]);
			}
		}
	}

	private void submitDraw(RenderPass pass, InstancedDraw drawCall, GpuBufferSlice materialSlice) {
		var material = drawCall.material();
		var groupKey = drawCall.groupKey;
		var environment = groupKey.environment();

		var pipeline = FlwPrograms.PIPELINES.get(groupKey.instanceType(), environment.contextShader(), material, PipelineCompiler.OitMode.OFF);
		pass.setPipeline(pipeline);

		bindTextures(pass, material);

		var instancer = drawCall.instancer();
		if (instancer.vbo() != null) {
			pass.setUniform(FlwPipelines.INSTANCES_TEXEL_NAME, instancer.vbo()
					.slice());
		}
		var lut = light.lut();
		var sections = light.sections();
		if (lut != null) {
			pass.setUniform(FlwPipelines.LIGHT_LUT_TEXEL_NAME, lut.slice());
		}
		if (sections != null) {
			pass.setUniform(FlwPipelines.LIGHT_SECTIONS_TEXEL_NAME, sections.slice());
		}
		pass.setUniform(FlwPipelines.MATERIAL_BLOCK_NAME, materialSlice);

		var mesh = drawCall.mesh();
		pass.drawIndexed(mesh.baseVertex(), mesh.firstIndex(), mesh.indexCount(), instancer.instanceCount());
	}

	/**
	 * 26.1.2 C3: BUFFER 模式材质块上传——单个持久 GpuBuffer + mapBuffer（无 fence 同步，low 帧更稳）。
	 */
	private GpuBufferSlice[] uploadMaterialBlocks(CommandEncoder encoder) {
		int count = draws.size();
		int alignment = RenderSystem.getDevice()
				.getUniformOffsetAlignment();
		long alignedSize = alignTo(FlwPipelines.MATERIAL_BLOCK_SIZE, alignment);
		long total = alignedSize * count;

		if (materialBuffer == null || materialBuffer.size() < total) {
			if (materialBuffer != null) {
				materialBuffer.close();
			}
			materialBuffer = RenderSystem.getDevice()
					.createBuffer(() -> "flw_material_blocks", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_MAP_WRITE | GpuBuffer.USAGE_COPY_DST, total);
		}

		var block = MemoryBlock.malloc(total);
		block.clear();
		var slices = new GpuBufferSlice[count];
		int i = 0;
		for (var drawCall : draws) {
			long offset = (long) i * alignedSize;
			writeMaterialBlock(block.ptr() + offset, drawCall);
			slices[i] = materialBuffer.slice(offset, FlwPipelines.MATERIAL_BLOCK_SIZE);
			i++;
		}

		// 26.1.2 C4: mapBuffer 持久映射直写，零拷贝。
		try (var mapped = encoder.mapBuffer(materialBuffer, false, true)) {
			MemoryUtil.memCopy(block.ptr(), MemoryUtil.memAddress(mapped.data()), total);
		}
		block.free();
		return slices;
	}

	/**
	 * 26.1.2 C3: RING_BUFFER 模式材质块上传——MC DynamicUniformStorage 环形 UBO（复用 MC 原生机制，但每帧有 fence 同步点）。
	 */
	private GpuBufferSlice[] uploadMaterialBlocksRing(CommandEncoder encoder) {
		if (materialStorage == null) {
			materialStorage = new DynamicUniformStorage<>("Flywheel Material Blocks", FlwPipelines.MATERIAL_BLOCK_SIZE, 16);
		}

		// 环形 UBO 轮转到下一帧条目，再写入本帧全部材质块（mapBuffer 直写，须在 createRenderPass 之前）
		materialStorage.endFrame();
		var materialBlocks = new MaterialBlock[draws.size()];
		for (int i = 0; i < draws.size(); i++) {
			var drawCall = draws.get(i);
			materialBlocks[i] = new MaterialBlock(
					MaterialEncoder.packUberShader(drawCall.material()),
					MaterialEncoder.packProperties(drawCall.material()),
					0, // _flw_baseInstance（每 instancer 独立 buffer，恒 0）
					drawCall.mesh().baseVertex()); // _flw_baseVertex
		}
		return materialStorage.writeUniforms(materialBlocks);
	}

	private static void writeMaterialBlock(long ptr, InstancedDraw drawCall) {
		int packedFogAndCutout = MaterialEncoder.packUberShader(drawCall.material());
		int packedMaterialProperties = MaterialEncoder.packProperties(drawCall.material());
		MemoryUtil.memPutInt(ptr, packedFogAndCutout);
		MemoryUtil.memPutInt(ptr + 4, packedMaterialProperties);
		MemoryUtil.memPutInt(ptr + 8, 0); // _flw_baseInstance（每 instancer 独立 buffer，恒 0）
		MemoryUtil.memPutInt(ptr + 12, drawCall.mesh()
				.baseVertex()); // _flw_baseVertex
		// embedded 矩阵（mat4/mat3 @16）：FLW_EMBEDDED 未用，保持 0（block.clear() 已清零）
	}

	private static long alignTo(long size, int alignment) {
		return (size + alignment - 1) / alignment * alignment;
	}

	private static void bindTextures(RenderPass pass, Material material) {
		var samplerCache = RenderSystem.getSamplerCache();
		var gameRenderer = Minecraft.getInstance()
				.gameRenderer;

		var texture = Minecraft.getInstance()
				.getTextureManager()
				.getTexture(material.texture());
		pass.bindTexture("flw_diffuseTex", texture.getTextureView(), samplerCache.getClampToEdge(material.blur() ? FilterMode.LINEAR : FilterMode.NEAREST, material.mipmap()));
		pass.bindTexture("flw_overlayTex", gameRenderer.overlayTexture()
				.getTextureView(), samplerCache.getClampToEdge(FilterMode.LINEAR));
		pass.bindTexture("flw_lightTex", gameRenderer.lightmap(), samplerCache.getClampToEdge(FilterMode.LINEAR));
	}

	@Override
	public void delete() {
		instancers.values()
				.forEach(InstancedInstancer::delete);

		allDraws.forEach(InstancedDraw::delete);
		allDraws.clear();
		draws.clear();
		oitDraws.clear();

		meshPool.delete();
		programs.release();
		light.delete();

		if (materialBuffer != null) {
			materialBuffer.close();
			materialBuffer = null;
		}
		if (materialStorage != null) {
			materialStorage.close();
			materialStorage = null;
		}

		super.delete();
	}

	@Override
	protected <I extends Instance> InstancedInstancer<I> create(InstancerKey<I> key) {
		return new InstancedInstancer<>(key, new AbstractInstancer.Recreate<>(key, this));
	}

	@Override
	protected <I extends Instance> void initialize(InstancerKey<I> key, InstancedInstancer<?> instancer) {
		instancer.init();

		var meshes = key.model()
				.meshes();
		for (int i = 0; i < meshes.size(); i++) {
			var entry = meshes.get(i);
			var mesh = meshPool.alloc(entry.mesh());

			GroupKey<?> groupKey = new GroupKey<>(key.type(), key.environment());
			InstancedDraw instancedDraw = new InstancedDraw(instancer, mesh, groupKey, entry.material(), key.bias(), i);

			allDraws.add(instancedDraw);
			needSort = true;
			instancer.addDrawCall(instancedDraw);
		}
	}

	@Override
	public void renderCrumbling(List<Engine.CrumblingBlock> crumblingBlocks) {
		if (crumblingBlocks.isEmpty()) {
			return;
		}

		// 26.1.2 C 组: crumbling 未委托 RenderPipeline（C9 范围外），跳过
		FlwBackend.LOGGER.warn("Instancing 后端 crumbling 未委托 RenderPipeline（C9 范围外），跳过 {} 个方块", crumblingBlocks.size());
	}

	@Override
	public void triggerFallback() {
		InstancingPrograms.kill();
		Minecraft.getInstance()
				.levelRenderer.allChanged();
	}

	@Override
	public MeshPool meshPool() {
		return meshPool;
	}
}
