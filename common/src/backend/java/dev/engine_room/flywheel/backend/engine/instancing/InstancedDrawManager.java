package dev.engine_room.flywheel.backend.engine.instancing;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.OptionalDouble;
import java.util.OptionalInt;

import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL32;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.opengl.GlStateManager;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.VertexFormat;

import dev.engine_room.flywheel.api.backend.Engine;
import dev.engine_room.flywheel.api.instance.Instance;
import dev.engine_room.flywheel.api.material.Material;
import dev.engine_room.flywheel.api.material.Transparency;
import dev.engine_room.flywheel.backend.BackendConfig;
import dev.engine_room.flywheel.backend.FlwBackend;
import dev.engine_room.flywheel.backend.Samplers;
import dev.engine_room.flywheel.backend.compile.ContextShader;
import dev.engine_room.flywheel.backend.compile.FlwPipelines;
import dev.engine_room.flywheel.backend.compile.FlwPrograms;
import dev.engine_room.flywheel.backend.compile.InstancingPrograms;
import dev.engine_room.flywheel.backend.compile.PipelineCompiler;
import dev.engine_room.flywheel.backend.engine.AbstractInstancer;
import dev.engine_room.flywheel.backend.engine.CommonCrumbling;
import dev.engine_room.flywheel.backend.engine.DrawManager;
import dev.engine_room.flywheel.backend.engine.GroupKey;
import dev.engine_room.flywheel.backend.engine.InstancerKey;
import dev.engine_room.flywheel.backend.engine.LightStorage;
import dev.engine_room.flywheel.backend.engine.MaterialEncoder;
import dev.engine_room.flywheel.backend.engine.MaterialRenderState;
import dev.engine_room.flywheel.backend.engine.MeshPool;
import dev.engine_room.flywheel.backend.engine.TextureBinder;
import dev.engine_room.flywheel.backend.engine.embed.EnvironmentStorage;
import dev.engine_room.flywheel.backend.engine.uniform.MaterialBlock;
import dev.engine_room.flywheel.backend.engine.uniform.Uniforms;
import dev.engine_room.flywheel.backend.gl.TextureBuffer;
import dev.engine_room.flywheel.backend.gl.array.GlVertexArray;
import dev.engine_room.flywheel.backend.gl.shader.GlProgram;
import dev.engine_room.flywheel.lib.material.SimpleMaterial;
import dev.engine_room.flywheel.lib.memory.MemoryBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.DynamicUniformStorage;
import net.minecraft.client.resources.model.ModelBakery;

/**
 * 26.1.2 C 组: Instancing 后端已切换 RenderPipeline 委托路径（RenderPass 绘制）。
 * 实例数据/光照 texel buffer 为 RED8I GpuBuffer；材质参数块（_FlwMaterialUniforms）
 * 每 draw 上传一个对齐 slice；OIT（C10 已接回）为裸 GL 段；crumbling 已委托 RenderPipeline（独立 pass）。
 */
public class InstancedDrawManager extends DrawManager<InstancedInstancer<?>> {
	private static final Comparator<InstancedDraw> DRAW_COMPARATOR = Comparator.comparingInt(InstancedDraw::bias)
			.thenComparingInt(InstancedDraw::indexOfMeshInModel)
			.thenComparing(InstancedDraw::material, MaterialRenderState.COMPARATOR);

	private final List<InstancedDraw> allDraws = new ArrayList<>();
	private boolean needSort = false;

	private final List<InstancedDraw> draws = new ArrayList<>();
	/** 委托路径半透明组（TRANSLUCENT/ADDITIVE/GLINT/LIGHTNING）——fabulous 下画 itemEntity 合成目标参与合成链。 */
	private final List<InstancedDraw> translucentDraws = new ArrayList<>();
	private final List<InstancedDraw> oitDraws = new ArrayList<>();

	private final InstancingPrograms programs;
	/**
	 * A map of vertex types to their mesh pools.
	 */
	private final MeshPool meshPool;
	private final InstancedLight light;

	/**
	 * C10: 裸 GL OIT 路径的 VAO / 实例 texel 纹理 / OIT 帧缓冲（RenderPipeline 委托路径不经这些）。
	 */
	private final GlVertexArray vao;
	private final TextureBuffer instanceTexture;
	private final OitFramebuffer oitFramebuffer;
	/**
	 * C10: OIT 裸 GL 段异常后置位——仅跳过 OIT 绘制（保持现状），不触发整后端 fallback（非 OIT 不受影响）。
	 */
	private boolean oitDisabled;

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
	 * crumbling 材质块 buffer（独立于主 materialBuffer：主 buffer 在 allDraws 空时不存在，
	 * 且 RING_BUFFER 的 endFrame 环形语义不允许帧内二次写入）。BUFFER 模式语义，不经 materialUploadMode 配置。
	 */
	@Nullable
	private GpuBuffer crumblingMaterialBuffer;

	/** crumbling 连续失败帧数（成功帧清零）；达阈值置 {@link #crumblingDisabled}——
	 * 持续性故障（如 CRUMBLING 变体编译错误）降级，瞬时故障可自愈。 */
	private static final int CRUMBLING_MAX_FAILURES = 120; // ~2 秒 @60fps
	private int crumblingFailures;
	private boolean crumblingDisabled;

	/**
	 * C12: upload 阶段产出的本帧不透明组材质块 slice（与 {@link #draws} 对齐），供 draw 阶段（FrameGraph executes）使用。
	 */
	@Nullable
	private GpuBufferSlice[] materialSlices;
	/**
	 * C12: upload 阶段产出的本帧半透明组材质块 slice（与 {@link #translucentDraws} 对齐），供 draw 阶段使用。
	 */
	@Nullable
	private GpuBufferSlice[] translucentMaterialSlices;
	/**
	 * C12: upload 阶段产出的本帧 UBO slice，供 draw 阶段（FrameGraph executes）使用。
	 */
	@Nullable
	private GpuBufferSlice[] uboSlices;

	/**
	 * 单个 crumbling draw 的提交数据。Material 为不可变 {@link SimpleMaterial#build()} 结果
	 * （可变 Builder 存列表会全部别名到最后一份；材质块打包也必须用 crumbling 派生材质——
	 * packUberShader 含 fog/cutout 变化）。
	 * breakingTexture 在拍平阶段（createRenderPass 之前）预取——MC 26.1.2 禁止 pass 内
	 * 执行其他命令（getTexture 触发纹理上传会抛 "Close the existing render pass"）。
	 */
	private record CrumblingDraw(GroupKey<?> groupKey, InstancedInstancer<?> instancer, int handleIndex, InstancedDraw draw, int progress, Material material, GpuTextureView breakingTexture) {
	}

	public InstancedDrawManager(InstancingPrograms programs) {
		programs.acquire();
		this.programs = programs;

		meshPool = new MeshPool();
		vao = GlVertexArray.create();
		instanceTexture = new TextureBuffer();
		light = new InstancedLight();

		oitFramebuffer = new OitFramebuffer(programs.oitPrograms());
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
			translucentDraws.clear();
			oitDraws.clear();

			for (var draw : allDraws) {
				var transparency = draw.material()
								.transparency();
				if (transparency == Transparency.ORDER_INDEPENDENT && BackendConfig.INSTANCE.oitEnabled()) {
					oitDraws.add(draw);
				} else if (isOpaqueDelegated(transparency)) {
					// OPAQUE 与 OIT 降级材质：不透明，画主目标（fabulous 下绕开合成链 alpha 混合 → 完全不透明）
					draws.add(draw);
				} else {
					translucentDraws.add(draw);
				}
			}

			needSort = false;
		}

		if (allDraws.isEmpty()) {
			return;
		}

		var device = RenderSystem.getDevice();
		var encoder = device.createCommandEncoder();

		for (var instancer : instancers.values()) {
			instancer.updateBuffer(encoder);
		}

		meshPool.flush(encoder);
		light.flush(lightStorage, encoder);

		// 26.1.2 C3: 材质块上传方式由配置决定（BUFFER=单 buffer 无 fence，RING_BUFFER=环形 UBO）。
		// Q3（2026-08-11）：不透明/半透明两组 draw 合并上传（一次 mapBuffer），按组切分 slices。
		var materialSlices = BackendConfig.INSTANCE.materialUploadMode() == BackendConfig.MaterialUploadMode.BUFFER
						? uploadMaterialBlocks(encoder)
						: uploadMaterialBlocksRing(encoder);

		// UBO 上传必须在 createRenderPass 之前（MC 禁止 pass 内 writeToBuffer）
		var uboSlices = Uniforms.uploadAll(encoder);

		// 目标分流（Q3，2026-08-11）：不透明组（OPAQUE + OIT 降级）画主目标，半透明组画
		// renderTargetForFrame（fabulous=itemEntity 合成目标，否则主目标）。
		// 不透明画 main：与非 fabulous 同构（深度直写 main，MC 散播 → 玻璃被挡），
		// 且绕开合成链 transparency.fsh 的 alpha 混合 → OIT 降级材质完全不透明。
		RenderTarget mainTarget = Minecraft.getInstance().getMainRenderTarget();
		RenderTarget translucentTarget = DrawManager.renderTargetForFrame();

		// pass 1：不透明组 → main
		try (RenderPass pass = encoder.createRenderPass(
						() -> "Flywheel instancing opaque",
						mainTarget.getColorTextureView(),
						OptionalInt.empty(),
						mainTarget.getDepthTextureView(),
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
				submitDraw(pass, draws.get(i), materialSlices.opaque()[i]);
			}
		}

		// Q2 第一步：半透明组画 itemEntity 前，把 main opaque 深度灌入作基底
		// （itemEntity 深度此刻是旧帧残留；无基底绘制后拷回会把垃圾深度带进 main）。
		seedDepthFromMain(translucentTarget);

		// pass 2：半透明组 → translucentTarget（fabulous=itemEntity 合成目标，否则=main）
		try (RenderPass pass = encoder.createRenderPass(
						() -> "Flywheel instancing translucent",
						translucentTarget.getColorTextureView(),
						OptionalInt.empty(),
						translucentTarget.getDepthTextureView(),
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

			for (int i = 0; i < translucentDraws.size(); i++) {
				submitDraw(pass, translucentDraws.get(i), materialSlices.translucent()[i]);
			}
		}

		// Q2 第二步：含 Flywheel 深度的 itemEntity 深度拷回 main
		// （无损：基底即 main opaque 深度，拷回 = main ∪ Flywheel 深度），
		// MC 随后 copyDepthFrom(main→各合成目标) 把 Flywheel 深度散播给玻璃/云等
		// translucent，合成链据此排序遮挡。
		restoreDepthToMain(translucentTarget);

		// C10: OIT 四阶段在非 OIT RenderPass 之后执行（裸 GL 段，含状态恢复与降级）
		renderOitDraws(translucentTarget, uboSlices);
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
			translucentDraws.clear();
			oitDraws.clear();

			for (var draw : allDraws) {
				var transparency = draw.material()
						.transparency();
				if (transparency == Transparency.ORDER_INDEPENDENT && BackendConfig.INSTANCE.oitEnabled()) {
					oitDraws.add(draw);
				} else if (isOpaqueDelegated(transparency)) {
					// OPAQUE 与 OIT 降级材质：不透明，画主目标（fabulous 下绕开合成链 alpha 混合 → 完全不透明）
					draws.add(draw);
				} else {
					translucentDraws.add(draw);
				}
			}
		
			needSort = false;
		}
		
		if (allDraws.isEmpty()) {
			return;
		}
		
		var device = RenderSystem.getDevice();
		var encoder = device.createCommandEncoder();

		for (var instancer : instancers.values()) {
			instancer.updateBuffer(encoder);
		}

		meshPool.flush(encoder);
		light.flush(lightStorage, encoder);

		// 26.1.2 C3: 材质块上传方式由配置决定（BUFFER=单 buffer 无 fence，RING_BUFFER=环形 UBO）
		// Q3（2026-08-11）：两组 draw 合并上传（一次 mapBuffer），按组切分 slices
		var materialSlices = BackendConfig.INSTANCE.materialUploadMode() == BackendConfig.MaterialUploadMode.BUFFER
						? uploadMaterialBlocks(encoder)
						: uploadMaterialBlocksRing(encoder);
		
		// UBO 上传必须在 createRenderPass 之前（MC 禁止 pass 内 writeToBuffer）
		var uboSlices = Uniforms.uploadAll(encoder);
		
		this.materialSlices = materialSlices.opaque();
		this.translucentMaterialSlices = materialSlices.translucent();
		this.uboSlices = uboSlices;
	}

	@Override
	public void draw(RenderTarget target) {
		if (materialSlices == null || uboSlices == null) {
			return;
		}

		var encoder = RenderSystem.getDevice()
				.createCommandEncoder();

		// 目标分流（Q3，2026-08-11）：不透明组画主目标，半透明组画上层传入的 target
		// （fabulous=itemEntity 合成目标）。与 render() 入口同构。
		var mainTarget = Minecraft.getInstance().getMainRenderTarget();
		var translucentTarget = target;

		// pass 1：不透明组 → main
		try (RenderPass pass = encoder.createRenderPass(
				() -> "Flywheel instancing opaque",
				mainTarget.getColorTextureView(),
				OptionalInt.empty(),
				mainTarget.getDepthTextureView(),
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

		// Q2 第一步：半透明组画 itemEntity 前，把 main opaque 深度灌入作基底
		seedDepthFromMain(translucentTarget);

		// pass 2：半透明组 → translucentTarget
		try (RenderPass pass = encoder.createRenderPass(
				() -> "Flywheel instancing translucent",
				translucentTarget.getColorTextureView(),
				OptionalInt.empty(),
				translucentTarget.getDepthTextureView(),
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

			for (int i = 0; i < translucentDraws.size(); i++) {
				submitDraw(pass, translucentDraws.get(i), translucentMaterialSlices[i]);
			}
		}

		// Q2 第二步：含 Flywheel 深度的 itemEntity 深度拷回 main
		restoreDepthToMain(translucentTarget);

		// C10: OIT 四阶段在非 OIT RenderPass 之后执行（裸 GL 段，含状态恢复与降级）
		renderOitDraws(translucentTarget, uboSlices);
	}

	/**
	 * Q2 修复（2026-08-11）第一步：fabulous（improvedTransparency）下委托路径经
	 * {@link DrawManager#renderTargetForFrame()} 画到 itemEntity 合成目标，其深度
	 * 缓冲此刻是未初始化/旧帧残留（MC 在 AfterOpaqueFeatures 之后才用
	 * copyDepthFrom(main→itemEntity) 灌入 main 深度）。前置拷入 main opaque 深度
	 * 作基底，否则委托绘制后拷回会把垃圾深度带进 main（污染 opaque 遮挡，
	 * 实测现象：砂岩被玻璃/云穿透）。
	 */
	private static void seedDepthFromMain(RenderTarget target) {
		if (Minecraft.useShaderTransparency() && target != Minecraft.getInstance().getMainRenderTarget()) {
			target.copyDepthFrom(Minecraft.getInstance().getMainRenderTarget());
		}
	}

	/**
	 * Q2 修复（2026-08-11）第二步：把含 Flywheel 深度的合成目标深度拷回主目标
	 * （无损依赖 seedDepthFromMain 前置：基底即 main opaque 深度，拷回 =
	 * main ∪ Flywheel 深度），等价 MC 原生 translucent/itemEntity 目标
	 * copyDepthFrom 的反向——MC 随后把 main 深度散播回各合成目标，合成链据此
	 * 排序遮挡（与 OitFramebuffer.composite 的 Q1 拷回同构；enableOit=true 时
	 * OIT composite 随后重写 itemEntity 深度并由 Q1 再次拷回，幂等）。
	 */
	private static void restoreDepthToMain(RenderTarget target) {
		if (Minecraft.useShaderTransparency() && target != Minecraft.getInstance().getMainRenderTarget()) {
			Minecraft.getInstance().getMainRenderTarget().copyDepthFrom(target);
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
	 * C10: OIT 四阶段裸 GL 绘制编排（在非 OIT RenderPass 之后执行，两个入口——render/draw——共用）。
	 * 前置条件：upload 阶段已就绪（实例/光照/mesh 上传、UBO uploadAll、材质块上传）。
	 * 状态切换：入口快照 MC lastPipeline 状态（cull/depth/blend/polygonOffset/colorMask）并显式
	 * viewport + 禁用 scissor——MC applyPipelineState 有 lastPipeline 短路（同 pipeline 复用不重设），
	 * 不能依赖"重置为默认值"恢复，finally 按快照经 GlStateManager 恢复（缓存与 GL 同步）。
	 * finally 显式恢复 blend equation——26.1.2 无 equation 缓存、MC applyPipelineState 假定 FUNC_ADD，
	 * 异常残留 GL_MAX 会跨帧污染 MC 透明渲染。
	 * 降级：OIT 段异常仅置 oitDisabled 跳过 OIT（打一次 ERROR），不触发整后端 fallback。
	 *
	 * @param target 本帧绘制目标（与 RenderPass 入口一致，OIT composite 回主目标后恢复）
	 */
	private void renderOitDraws(RenderTarget target, GpuBufferSlice[] uboSlices) {
		if (oitDraws.isEmpty() || oitDisabled) {
			return;
		}

		// 快照进入时的 GL 状态（OIT 段是插在 MC pass 之间的裸 GL 段，恢复目标 = 进入时状态）
		boolean cullEnabled = GL11.glIsEnabled(GL11.GL_CULL_FACE);
		boolean depthTestEnabled = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
		boolean depthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
		int depthFunc = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
		boolean blendEnabled = GL11.glIsEnabled(GL11.GL_BLEND);
		boolean polygonOffsetEnabled = GL11.glIsEnabled(GL11.GL_POLYGON_OFFSET_FILL);
		int colorMask;
		try (var stack = MemoryStack.stackPush()) {
			var colorWrite = stack.malloc(4);
			GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, colorWrite);
			colorMask = (colorWrite.get(0) != 0 ? ColorTargetState.WRITE_RED : 0) | (colorWrite.get(1) != 0 ? ColorTargetState.WRITE_GREEN : 0)
					| (colorWrite.get(2) != 0 ? ColorTargetState.WRITE_BLUE : 0) | (colorWrite.get(3) != 0 ? ColorTargetState.WRITE_ALPHA : 0);
		}

		GL32.glViewport(0, 0, target.width, target.height);
		// 经 GlStateManager 禁用（同步缓存；MC 每 pass 按 isScissorEnabled 重设 scissor，缓存同步即自愈）
		GlStateManager._disableScissorTest();

		try {
			Uniforms.bindAll();                    // UBO 0/2/3/4 + fog 1（需 uploadAll 已执行）
			meshPool.bind(vao);                    // vbo/ebo 句柄每帧解析（适配 GpuBuffer 重建）
			vao.bindForDraw();
			TextureBinder.bindLightAndOverlay();   // T1/T2
			light.bind();                          // 光照 texel T5/T6（句柄每帧解析）

			oitFramebuffer.prepare();
			oitFramebuffer.depthRange();           // blend MAX（raw GL，绕过 GlStateManager）
			submitOitDraws(PipelineCompiler.OitMode.DEPTH_RANGE);
			oitFramebuffer.renderTransmittance();  // blend ADD（内部重置 equation）
			submitOitDraws(PipelineCompiler.OitMode.GENERATE_COEFFICIENTS);
			oitFramebuffer.renderDepthFromTransmittance();  // 全屏 quad
			vao.bindForDraw();                     // quad 后重新绑
			oitFramebuffer.accumulate();
			submitOitDraws(PipelineCompiler.OitMode.EVALUATE);
			oitFramebuffer.composite(uboSlices);       // RenderPass 委托回主目标
			// 无 VSync 时 GPU 执行与 swap 竞争导致撕裂（26.1.2 无帧同步 fence）——OIT 段后同步，
			// 保证本帧 OIT 内容在 swap 前完成（等效 1.21.1 浅流水线行为；非 OIT 场景零影响）。
			// 代价：glFinish 全局屏障把帧率钳到 GPU 总吞吐（实测 1210→750，见 PLAN_FIXES #16）
			GL11.glFinish();
		} catch (RuntimeException e) {
			// 反射/mixin 取句柄失败、OIT 程序惰性编译失败等——仅 OIT 降级，非 OIT 渲染不受影响
			FlwBackend.LOGGER.error("OIT 裸 GL 渲染失败，禁用 OIT（非 OIT 渲染不受影响）", e);
			oitDisabled = true;
		} finally {
			// 必须：26.1.2 无 blend equation 缓存、MC applyPipelineState 假定 FUNC_ADD，
			// 异常残留 GL_MAX 会污染本帧及后续帧所有 MC 透明渲染
			GL14.glBlendEquation(GL14.GL_FUNC_ADD);
			// 按快照恢复（经 GlStateManager，缓存与 GL 同步）
			if (cullEnabled) {
				GlStateManager._enableCull();
			} else {
				GlStateManager._disableCull();
			}
			if (depthTestEnabled) {
				GlStateManager._enableDepthTest();
			} else {
				GlStateManager._disableDepthTest();
			}
			GlStateManager._depthFunc(depthFunc);
			GlStateManager._depthMask(depthMask);
			if (blendEnabled) {
				GlStateManager._enableBlend();
			} else {
				GlStateManager._disableBlend();
			}
			if (polygonOffsetEnabled) {
				GlStateManager._enablePolygonOffset();
			} else {
				GlStateManager._disablePolygonOffset();
			}
			GlStateManager._colorMask(colorMask);
			TextureBinder.resetLightAndOverlay();
			unbindOitTextures();
			// 异常路径保险：回主目标 + viewport/scissor 复位（composite 正常路径已回主目标）
			try {
				OitFramebuffer.bindRenderTarget(Minecraft.getInstance().getMainRenderTarget());
			} catch (RuntimeException e) {
				// bindRenderTarget 内部 DSA 反射失败会再抛——吞掉避免逃逸到 EngineImpl 触发整后端 fallback
				FlwBackend.LOGGER.error("OIT 段后恢复主渲染目标失败", e);
			}
			GL32.glViewport(0, 0, target.width, target.height);
			GlStateManager._disableScissorTest();
		}
	}

	/**
	 * C10: 解绑 OIT 段占用的纹理单元（T4-T9，经 GlStateManager 同步缓存）。
	 * 裸 GL 绑定绕过 GlStateManager 缓存，若不解绑，MC 同单元重绑同 id 时会被缓存短路跳过 GL 调用。
	 */
	private static void unbindOitTextures() {
		// OIT 段占用：裸 GL T0/T7-T12 + composite RenderPass 经 MC 顺序分配 T0-T5——
		// 全量解绑防残留（经 GlStateManager 同步缓存；T12 超出 MC 缓存范围走裸 GL）
		Samplers.DIFFUSE.makeActive();
		GlStateManager._bindTexture(0);
		Samplers.OVERLAY.makeActive();
		GlStateManager._bindTexture(0);
		Samplers.LIGHT.makeActive();
		GlStateManager._bindTexture(0);
		Samplers.CRUMBLING.makeActive();
		GlStateManager._bindTexture(0);
		Samplers.INSTANCE_BUFFER.makeActive();
		GlStateManager._bindTexture(0);
		Samplers.LIGHT_LUT.makeActive();
		GlStateManager._bindTexture(0);
		Samplers.LIGHT_SECTIONS.makeActive();
		GlStateManager._bindTexture(0);
		Samplers.DEPTH_RANGE.makeActive();
		GlStateManager._bindTexture(0);
		Samplers.COEFFICIENTS0.makeActive();
		GlStateManager._bindTexture(0);
		Samplers.COEFFICIENTS1.makeActive();
		GlStateManager._bindTexture(0);
		Samplers.COEFFICIENTS2.makeActive();
		GlStateManager._bindTexture(0);
		Samplers.COEFFICIENTS3.makeActive();
		GlStateManager._bindTexture(0);
		// NOISE 在 T12——裸 GL 解绑（MC 缓存不覆盖 T12）
		GL13.glActiveTexture(GL13.GL_TEXTURE12);
		GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
	}

	/**
	 * C10: 以指定 OIT 阶段模式提交全部 OIT draws（裸 GL 程序 + 普通 uniform 材质块 + texel 实例绑定）。
	 */
	private void submitOitDraws(PipelineCompiler.OitMode mode) {
		for (var drawCall : oitDraws) {
			var material = drawCall.material();
			var groupKey = drawCall.groupKey;
			var environment = groupKey.environment();

			var program = programs.get(groupKey.instanceType(), environment.contextShader(), material, mode);
			program.bind();

			environment.setupDraw(program);

			uploadMaterialUniform(program, material);

			program.setUInt("_flw_baseVertex", drawCall.mesh()
					.baseVertex());

			MaterialRenderState.setupOit(material);

			Samplers.INSTANCE_BUFFER.makeActive();

			drawCall.render(instanceTexture);
		}
	}

	/**
	 * C10: OIT 材质块上传（普通 uniform，非 _FlwMaterialUniforms UBO；不经 materialUploadMode 配置）。
	 */
	private static void uploadMaterialUniform(GlProgram program, Material material) {
		int packedFogAndCutout = MaterialEncoder.packUberShader(material);
		int packedMaterialProperties = MaterialEncoder.packProperties(material);
		program.setUVec2("_flw_packedMaterial", packedFogAndCutout, packedMaterialProperties);
	}

	/**
	 * 26.1.2 C3: BUFFER 模式材质块上传——单个持久 GpuBuffer + mapBuffer（无 fence 同步，low 帧更稳）。
	 * Q3（2026-08-11）：不透明/半透明两组 draw 合并上传（一次 mapBuffer），按组切分 slices。
	 */
	private MaterialSlices uploadMaterialBlocks(CommandEncoder encoder) {
		int opaqueCount = draws.size();
		int translucentCount = translucentDraws.size();
		int count = opaqueCount + translucentCount;
		// 空时跳过：createBuffer(size=0) 会被 MC 拒绝
		// （"Buffer size must be greater than zero"，进世界即含 OIT 方块时首帧触发）
		if (count == 0) {
			return new MaterialSlices(new GpuBufferSlice[0], new GpuBufferSlice[0]);
		}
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
		for (var drawCall : translucentDraws) {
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
		return new MaterialSlices(Arrays.copyOfRange(slices, 0, opaqueCount), Arrays.copyOfRange(slices, opaqueCount, count));
	}

	/**
	 * 26.1.2 C3: RING_BUFFER 模式材质块上传——MC DynamicUniformStorage 环形 UBO（复用 MC 原生机制，但每帧有 fence 同步点）。
	 * Q3（2026-08-11）：不透明/半透明两组 draw 合并写入，按组切分 slices。
	 */
	private MaterialSlices uploadMaterialBlocksRing(CommandEncoder encoder) {
		int opaqueCount = draws.size();
		int translucentCount = translucentDraws.size();
		int count = opaqueCount + translucentCount;
		// 同 uploadMaterialBlocks：空时跳过（writeUniforms 空数组亦无意义）；
		// 但保持 MC 环形 UBO 每帧 endFrame 轮转语义（跳过会拉长轮转周期、延迟 oldBuffers 释放）
		if (count == 0) {
			if (materialStorage != null) {
				materialStorage.endFrame();
			}
			return new MaterialSlices(new GpuBufferSlice[0], new GpuBufferSlice[0]);
		}
		if (materialStorage == null) {
			materialStorage = new DynamicUniformStorage<>("Flywheel Material Blocks", FlwPipelines.MATERIAL_BLOCK_SIZE, 16);
		}

		// 环形 UBO 轮转到下一帧条目，再写入本帧全部材质块（mapBuffer 直写，须在 createRenderPass 之前）
		materialStorage.endFrame();
		var materialBlocks = new MaterialBlock[count];
		int i = 0;
		for (var drawCall : draws) {
			materialBlocks[i] = new MaterialBlock(
					MaterialEncoder.packUberShader(drawCall.material()),
					MaterialEncoder.packProperties(drawCall.material()),
					0, // _flw_baseInstance（每 instancer 独立 buffer，恒 0）
					drawCall.mesh().baseVertex()); // _flw_baseVertex
			i++;
		}
		for (var drawCall : translucentDraws) {
			materialBlocks[i] = new MaterialBlock(
					MaterialEncoder.packUberShader(drawCall.material()),
					MaterialEncoder.packProperties(drawCall.material()),
					0, // _flw_baseInstance（每 instancer 独立 buffer，恒 0）
					drawCall.mesh().baseVertex()); // _flw_baseVertex
			i++;
		}
		// 写入并取回全部 slice（顺序 = draws 在前、translucentDraws 在后）
		var slices = materialStorage.writeUniforms(materialBlocks);
		return new MaterialSlices(Arrays.copyOfRange(slices, 0, opaqueCount), Arrays.copyOfRange(slices, opaqueCount, count));
	}

	/**
	 * 委托路径分组（Q3，2026-08-11）：OPAQUE 与 OIT 降级材质（enableOit=false 时的
	 * ORDER_INDEPENDENT）为不透明组，画主目标（fabulous 下绕开合成链 alpha 混合）；
	 * 其余（TRANSLUCENT/ADDITIVE/GLINT/LIGHTNING）为半透明组，画合成目标参与合成链。
	 */
	private static boolean isOpaqueDelegated(Transparency transparency) {
		return transparency == Transparency.OPAQUE || transparency == Transparency.ORDER_INDEPENDENT;
	}

	/**
	 * 本帧两组材质块 slices（顺序与 {@link #draws}/{@link #translucentDraws} 对齐）。
	 */
	private record MaterialSlices(GpuBufferSlice[] opaque, GpuBufferSlice[] translucent) {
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

	/**
	 * Crumbling 单 draw 提交：镜像 {@link #submitDraw}，差异为 CRUMBLING context 管线、
	 * 裂纹纹理（_flw_crumblingTex）与单实例（drawIndexed instanceCount=1，_flw_baseInstance 走材质块）。
	 */
	private void submitCrumblingDraw(RenderPass pass, CrumblingDraw entry, GpuBufferSlice materialSlice) {
		var material = entry.material();

		var pipeline = FlwPrograms.PIPELINES.get(entry.groupKey().instanceType(), ContextShader.CRUMBLING, material, PipelineCompiler.OitMode.OFF);
		pass.setPipeline(pipeline);

		bindTextures(pass, material, entry.breakingTexture());

		var instancer = entry.instancer();
		if (instancer.vbo() == null) {
			return; // 拍平已过滤 vbo==null，防御性检查（与 submitDraw 模式一致）
		}
		pass.setUniform(FlwPipelines.INSTANCES_TEXEL_NAME, instancer.vbo()
				.slice());
		var lut = light.lut();
		var sections = light.sections();
		if (lut != null) {
			pass.setUniform(FlwPipelines.LIGHT_LUT_TEXEL_NAME, lut.slice());
		}
		if (sections != null) {
			pass.setUniform(FlwPipelines.LIGHT_SECTIONS_TEXEL_NAME, sections.slice());
		}
		pass.setUniform(FlwPipelines.MATERIAL_BLOCK_NAME, materialSlice);

		var mesh = entry.draw().mesh();
		pass.drawIndexed(mesh.baseVertex(), mesh.firstIndex(), mesh.indexCount(), 1);
	}

	/**
	 * crumbling 材质块上传——镜像 {@link #uploadMaterialBlocks}（单 buffer + 一次 mapBuffer 零拷贝）。
	 * 须在 createRenderPass 之前调用。
	 */
	private GpuBufferSlice[] uploadCrumblingMaterialBlocks(CommandEncoder encoder, List<CrumblingDraw> crumblingDraws) {
		int count = crumblingDraws.size();
		int alignment = RenderSystem.getDevice()
				.getUniformOffsetAlignment();
		long alignedSize = alignTo(FlwPipelines.MATERIAL_BLOCK_SIZE, alignment);
		long total = alignedSize * count;

		if (crumblingMaterialBuffer == null || crumblingMaterialBuffer.size() < total) {
			if (crumblingMaterialBuffer != null) {
				crumblingMaterialBuffer.close();
			}
			crumblingMaterialBuffer = RenderSystem.getDevice()
					.createBuffer(() -> "flw_crumbling_material_blocks", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_MAP_WRITE | GpuBuffer.USAGE_COPY_DST, total);
		}

		var block = MemoryBlock.malloc(total);
		block.clear();
		var slices = new GpuBufferSlice[count];
		int i = 0;
		for (var draw : crumblingDraws) {
			long offset = (long) i * alignedSize;
			writeCrumblingMaterialBlock(block.ptr() + offset, draw);
			slices[i] = crumblingMaterialBuffer.slice(offset, FlwPipelines.MATERIAL_BLOCK_SIZE);
			i++;
		}

		// mapBuffer 持久映射直写，零拷贝（须在 createRenderPass 之前）
		try (var mapped = encoder.mapBuffer(crumblingMaterialBuffer, false, true)) {
			MemoryUtil.memCopy(block.ptr(), MemoryUtil.memAddress(mapped.data()), total);
		}
		block.free();
		return slices;
	}

	private static void writeCrumblingMaterialBlock(long ptr, CrumblingDraw draw) {
		MemoryUtil.memPutInt(ptr, MaterialEncoder.packUberShader(draw.material()));
		MemoryUtil.memPutInt(ptr + 4, MaterialEncoder.packProperties(draw.material()));
		MemoryUtil.memPutInt(ptr + 8, draw.handleIndex()); // _flw_baseInstance（指定实例）
		MemoryUtil.memPutInt(ptr + 12, draw.draw().mesh()
				.baseVertex()); // _flw_baseVertex
		// embedded 矩阵（mat4/mat3 @16）：FLW_EMBEDDED 未用，保持 0（block.clear() 已清零）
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

	/**
	 * Crumbling 变体：基础绑定（diffuse/overlay/light）+ 裂纹纹理（_flw_crumblingTex）。
	 * 重载而非参数化——现有 2 参版调用点（submitDraw 两处）零触碰。
	 */
	private static void bindTextures(RenderPass pass, Material material, GpuTextureView crumblingTexture) {
		bindTextures(pass, material);
		var samplerCache = RenderSystem.getSamplerCache();
		// REPEAT：裂纹 UV 基于未归一化模型坐标（cogwheel -1..17），超 0-1 时重复采样（1.21.1 纹理默认参数同效）；
		// CLAMP_TO_EDGE 会钳到边缘像素（若边缘透明则完全不可见）
		pass.bindTexture(FlwPipelines.CRUMBLING_TEX_SAMPLER_NAME, crumblingTexture, samplerCache.getRepeat(FilterMode.NEAREST, false));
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
		instanceTexture.delete();
		vao.delete();

		light.delete();

		// C10: 先删 OIT 帧缓冲（持有 OitPrograms 引用），再 release 程序（与计划 delete 链一致）
		oitFramebuffer.delete();
		programs.release();

		if (materialBuffer != null) {
			materialBuffer.close();
			materialBuffer = null;
		}
		if (materialStorage != null) {
			materialStorage.close();
			materialStorage = null;
		}
		if (crumblingMaterialBuffer != null) {
			crumblingMaterialBuffer.close();
			crumblingMaterialBuffer = null;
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
		if (crumblingBlocks.isEmpty() || crumblingDisabled) {
			return;
		}

		// Sort draw calls into buckets, so we don't have to do as many shader binds.
		var byType = doCrumblingSort(crumblingBlocks, handle -> {
			// AbstractInstancer directly implement HandleState, so this check is valid.
			if (handle instanceof InstancedInstancer<?> instancer) {
				return instancer;
			}
			// This rejects instances that were created by a different engine,
			// and also instances that are hidden or deleted.
			return null;
		});

		if (byType.isEmpty()) {
			return;
		}

		// 拍平与提交全部包进 try——帧级降级契约覆盖所有可变步骤（排序/拍平/材质派生/上传/绘制），
		// 任何 RuntimeException 都不传播到 EngineImpl 的 catch（避免整后端 fallback 循环）。
		try {
			// 拍平为逐 draw 列表（slice 索引与提交循环一一对应）；跳过已删 draw/无效 mesh/无实例 buffer。
			// 每 draw 派生不可变 crumbling 材质（复用 builder：applyCrumblingProperties 内部 copyFrom 全字段覆盖）。
			var crumblingDraws = new ArrayList<CrumblingDraw>();
			var crumblingMaterial = SimpleMaterial.builder();
			for (var groupEntry : byType.entrySet()) {
				var byProgress = groupEntry.getValue();
				var groupKey = groupEntry.getKey();
				for (var progressEntry : byProgress.int2ObjectEntrySet()) {
					for (var instanceHandlePair : progressEntry.getValue()) {
						InstancedInstancer<?> instancer = instanceHandlePair.getFirst();
						if (instancer.vbo() == null) {
							continue;
						}
						var index = instanceHandlePair.getSecond().index;
						for (InstancedDraw draw : instancer.draws()) {
							if (draw.deleted() || draw.mesh().isInvalid()) {
								continue;
							}
							CommonCrumbling.applyCrumblingProperties(crumblingMaterial, draw.material());
							// 裂纹纹理在 pass 之前预取（26.1.2 禁止 pass 内 getTexture 触发的纹理上传）
							var breakingTexture = Minecraft.getInstance()
									.getTextureManager()
									.getTexture(ModelBakery.BREAKING_LOCATIONS.get(progressEntry.getIntKey()))
									.getTextureView();
							crumblingDraws.add(new CrumblingDraw(groupKey, instancer, index, draw, progressEntry.getIntKey(), crumblingMaterial.build(), breakingTexture));
						}
					}
				}
			}

			if (crumblingDraws.isEmpty()) {
				return;
			}

			var device = RenderSystem.getDevice();
			var encoder = device.createCommandEncoder();

			// 材质块与 UBO 上传必须在 createRenderPass 之前（MC 禁止 pass 内 writeToBuffer）。
			// uploadAll 幂等（UniformBuffer.uploadGpu 有 needsUpload 守卫），空帧/独立调用自足。
			var materialSlices = uploadCrumblingMaterialBlocks(encoder, crumblingDraws);
			var uboSlices = Uniforms.uploadAll(encoder);

			RenderTarget target = DrawManager.renderTargetForFrame();

			try (RenderPass pass = encoder.createRenderPass(
							() -> "Flywheel crumbling",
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

				for (int i = 0; i < crumblingDraws.size(); i++) {
					submitCrumblingDraw(pass, crumblingDraws.get(i), materialSlices[i]);
				}
			}

			crumblingFailures = 0; // 成功帧清零
		} catch (RuntimeException e) {
			// crumbling 是原版功能且失败面窄（pipeline 编译一次性、pass 全托管）——帧级降级：
			// 不传播到 EngineImpl 的 catch（避免整后端 fallback 循环）。
			// 持续性失败（computeIfAbsent 不缓存编译失败）下：首帧 ERROR 完整堆栈，后续帧 WARN 计数，
			// 连续失败超阈值置 crumblingDisabled（引擎重建复位）——避免每帧堆栈刷屏，
			// 同时区别于 C10 oitDisabled 的一次性永久禁用（这里给瞬时故障自愈机会）。
			if (crumblingFailures == 0) {
				FlwBackend.LOGGER.error("crumbling 渲染失败，连续失败 {} 帧后禁用（下帧重试）", CRUMBLING_MAX_FAILURES, e);
			} else if (crumblingFailures % 20 == 0) {
				FlwBackend.LOGGER.warn("crumbling 渲染失败（第 {} 次，连续 {} 帧后禁用）", crumblingFailures + 1, CRUMBLING_MAX_FAILURES);
			}
			if (++crumblingFailures >= CRUMBLING_MAX_FAILURES) {
				FlwBackend.LOGGER.error("crumbling 连续失败 {} 帧，禁用（引擎重建后复位）", CRUMBLING_MAX_FAILURES);
				crumblingDisabled = true;
			}
		}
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
