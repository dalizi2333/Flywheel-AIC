package dev.engine_room.flywheel.backend.engine.iris;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL32;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderSystem;

import dev.engine_room.flywheel.api.backend.Engine;
import dev.engine_room.flywheel.api.instance.Instance;
import dev.engine_room.flywheel.api.instance.InstanceType;
import dev.engine_room.flywheel.api.material.Material;
import dev.engine_room.flywheel.api.material.Transparency;
import dev.engine_room.flywheel.backend.BackendConfig;
import dev.engine_room.flywheel.backend.FlwBackend;
import dev.engine_room.flywheel.backend.Samplers;
import dev.engine_room.flywheel.backend.compile.ContextShader;
import dev.engine_room.flywheel.backend.compile.FlwPrograms;
import dev.engine_room.flywheel.backend.compile.PipelineCompiler;
import dev.engine_room.flywheel.backend.compile.iris.EmbedIrisProgram;
import dev.engine_room.flywheel.backend.compile.iris.EmbedPrograms;
import dev.engine_room.flywheel.backend.compile.iris.IrisOitInfo;
import dev.engine_room.flywheel.backend.compile.iris.IrisOitPrograms;
import dev.engine_room.flywheel.backend.compile.iris.IrisShaderKey;
import dev.engine_room.flywheel.backend.engine.AbstractInstancer;
import dev.engine_room.flywheel.backend.engine.DrawManager;
import dev.engine_room.flywheel.backend.engine.GroupKey;
import dev.engine_room.flywheel.backend.engine.InstancerKey;
import dev.engine_room.flywheel.backend.engine.LightStorage;
import dev.engine_room.flywheel.backend.engine.MaterialRenderState;
import dev.engine_room.flywheel.backend.engine.MeshPool;
import dev.engine_room.flywheel.backend.engine.TextureBinder;
import dev.engine_room.flywheel.backend.engine.embed.EmbeddedEnvironment;
import dev.engine_room.flywheel.backend.engine.embed.Environment;
import dev.engine_room.flywheel.backend.engine.embed.EnvironmentStorage;
import dev.engine_room.flywheel.backend.engine.instancing.InstancedInstancer;
import dev.engine_room.flywheel.backend.engine.instancing.InstancedLight;
import dev.engine_room.flywheel.backend.engine.uniform.IrisShadowFrameUniforms;
import dev.engine_room.flywheel.backend.engine.uniform.Uniforms;
import dev.engine_room.flywheel.backend.gl.GlStateTracker;
import dev.engine_room.flywheel.backend.gl.TextureBuffer;
import dev.engine_room.flywheel.backend.gl.array.GlVertexArray;
import dev.engine_room.flywheel.backend.iris.EmbedProgram;
import dev.engine_room.flywheel.backend.iris.IrisEmbedBridge;
import dev.engine_room.flywheel.backend.iris.IrisVertex;
import net.irisshaders.iris.gl.framebuffer.GlFramebuffer;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.minecraft.client.Minecraft;

/**
 * PLAN_IRIS_EMBEDDING.md S5：嵌入点实例化绘制管理器。
 * <p>
 * 复用 AIC 的 {@link InstancedInstancer}（实例 VBO 增量上传）/ {@link InstancedLight}
 * / {@link Uniforms}，绘制走裸 GL 段（Iris 是裸 GL framebuffer，无法进 MC RenderPipeline）：
 * 材质参数首发经普通 uniform 直传（材质块 UBO + glBindBufferRange 优化列入后续迭代，
 * 见 PLAN 待优化项），framebuffer 经桥创建（per-program，pipeline destroy 时重建）。
 */
public class IrisInstancedDrawManager extends DrawManager<InstancedInstancer<?>> {
	private static final Comparator<IrisDraw> DRAW_COMPARATOR = Comparator.comparingInt(IrisDraw::bias)
			.thenComparingInt(IrisDraw::indexOfMeshInModel)
			.thenComparing(IrisDraw::material, MaterialRenderState.COMPARATOR);

	private final EmbedPrograms programs;
	private final IrisMeshPool meshPool;
	private final InstancedLight light;
	private final GlVertexArray vao;
	private final TextureBuffer instanceTexture;

	private final List<IrisDraw> allDraws = new ArrayList<>();
	private final List<IrisDraw> solidDraws = new ArrayList<>();
	private final List<IrisDraw> translucentDraws = new ArrayList<>();
	/**
	 * P3：ORDER_INDEPENDENT 材质分流（嵌入 OIT 启用时走四阶段；未启用时降级为
	 * 完全不透明并入 solid——2026-08-10 定调，与原生委托路径契约一致，见
	 * {@link dev.engine_room.flywheel.api.material.Transparency#ORDER_INDEPENDENT}）。
	 */
	private final List<IrisDraw> oitDraws = new ArrayList<>();
	private boolean needSort;

	/**
	 * S4：热路径 scratch 复用（渲染单线程访问，安全）——setupEmbeddedMatrices 每 draw
	 * 写矩阵、renderShadowSolid 每帧合并 shadow 列表，避免反复堆分配。
	 */
	private final float[] modelMatrixScratch = new float[16];
	private final float[] normalMatrixScratch = new float[9];
	private final List<IrisDraw> shadowScratch = new ArrayList<>();

	/**
	 * P3：嵌入点 OIT 帧缓冲与 composite 程序（lazy 创建，per-pipeline 生命周期）。
	 */
	@Nullable
	private IrisOitFramebuffers oitFramebuffers;

	@Nullable
	private IrisOitPrograms oitPrograms;

	/**
	 * P3：当前 pack 的 OIT 配置（编译 key 与 framebuffer 共享；pipeline 重建时更新）。
	 */
	private IrisOitInfo oitInfo;

	/**
	 * P3：OIT 段异常后置位——仅跳过 OIT 绘制（保持现状），不触发整后端 fallback（AIC C10 同款）。
	 */
	private boolean oitDisabled;

	/**
	 * 当前 pipeline 的 gbuffers framebuffer（per-program；pipeline destroy 时清空重建）。
	 */
	private final Map<EmbedProgram, GlFramebuffer> framebuffers = new EnumMap<>(EmbedProgram.class);

	/**
	 * P2：当前 pipeline 的 shadow framebuffer（per-program，写入 Iris shadow render
	 * targets；与 gbuffers 同生命周期）。
	 */
	private final Map<EmbedProgram, GlFramebuffer> shadowFramebuffers = new EnumMap<>(EmbedProgram.class);

	/**
	 * 程序缓存（per-pipeline；持久复用——每帧新建+释放会导致每帧重编译，严重卡顿）。
	 */
	@Nullable
	private EmbedPrograms.PipelineProgramCache programCache;

	public IrisInstancedDrawManager(EmbedPrograms programs) {
		this.programs = programs;
		meshPool = new IrisMeshPool();
		vao = GlVertexArray.create();
		instanceTexture = new TextureBuffer();
		light = new InstancedLight();
	}

	@Override
	public void render(LightStorage lightStorage, EnvironmentStorage environmentStorage) {
		super.render(lightStorage, environmentStorage);

		cleanupAndSort();

		if (allDraws.isEmpty()) {
			return;
		}

		// AFTER_OPAQUE（默认）模式：EngineImpl.render 调 drawManager.render——
		// 上传+绘制一体（与 AIC InstancedDrawManager.render 同语义）
		var encoder = RenderSystem.getDevice()
				.createCommandEncoder();

		uploadAllData(encoder, lightStorage);

		renderIris(solidDraws, false);
	}

	@Override
	public void upload(LightStorage lightStorage, EnvironmentStorage environmentStorage) {
		flushInitializations();

		cleanupAndSort();

		if (allDraws.isEmpty()) {
			return;
		}

		var device = RenderSystem.getDevice();
		var encoder = device.createCommandEncoder();

		uploadAllData(encoder, lightStorage);
	}

	/**
	 * P2：shadow pass SOLID 相位（Iris "build blockentities" 锚点）。
	 * <p>
	 * shadow pass 在帧早期（addMainPass 之前、framegraph 未执行）——此处做完整
	 * "上传+绘制"（与主 render() 同语义，首帧 shadow 即有数据）；TRANSLUCENT 相位
	 * 数据已就绪，仅绘制（{@link #renderShadowTranslucent()}）。
	 */
	public void renderShadowSolid(LightStorage lightStorage) {
		cleanupAndSort();

		if (allDraws.isEmpty()) {
			return;
		}

		var encoder = RenderSystem.getDevice()
				.createCommandEncoder();

		uploadAllData(encoder, lightStorage);
		// 阴影矩阵 frame buffer 上传（update 在引擎层完成，此处推送 GPU）
		IrisShadowFrameUniforms.BUFFER.uploadGpu(encoder);

		// OIT 材质（ORDER_INDEPENDENT，嵌入 OIT 启用时在 oitDraws）shadow 相位按实心提交——
		// 否则 oitDraws 不入任何 shadow 相位 → 无阴影（OIT_EMBED_FIX_PLAN 2026-08-12 验收）。
		// fromTransparency(ORDER_INDEPENDENT, true)=SHADOW 程序，OitMode.OFF，blend off。
		var shadowDraws = solidDraws;
		if (!oitDraws.isEmpty()) {
			// S4：复用字段 scratch 列表，避免每帧新建（renderIris 同步消费不保留引用）
			shadowScratch.clear();
			shadowScratch.addAll(solidDraws);
			shadowScratch.addAll(oitDraws);
			shadowDraws = shadowScratch;
		}

		renderIris(shadowDraws, true);
	}

	/**
	 * P2：shadow pass TRANSLUCENT 相位（Iris "translucent terrain" 锚点）。
	 */
	public void renderShadowTranslucent() {
		if (translucentDraws.isEmpty()) {
			return;
		}

		renderIris(translucentDraws, true);
	}

	@Override
	public void draw(RenderTarget target) {
		if (allDraws.isEmpty()) {
			return;
		}

		renderIris(solidDraws, false);
	}

	/**
	 * 半透明提交（S6：RenderLevelStageEvent.AfterTranslucentFeatures 时机——
	 * translucent 地形之前，与 Colorwheel 的 translucentTerrain 注入位置语义一致）。
	 * <p>P3：ORDER_INDEPENDENT 材质在嵌入 OIT 启用时走四阶段（renderOitIris）；
	 * 未启用时降级为完全不透明，已随 solid 在主 pass 渲染（不进本方法）。
	 */
	public void renderTranslucent() {
		if (!translucentDraws.isEmpty()) {
			renderIris(translucentDraws, false);
		}

		if (!oitDraws.isEmpty()) {
			renderOitIris();
		}
	}

	private void splitDraws() {
		solidDraws.clear();
		translucentDraws.clear();
		oitDraws.clear();

		boolean oit = embeddedOitEnabled();

		for (var draw : allDraws) {
			var transparency = draw.material()
					.transparency();

			if (transparency == Transparency.ORDER_INDEPENDENT && oit) {
				oitDraws.add(draw);
			} else if (transparency == Transparency.TRANSLUCENT) {
				translucentDraws.add(draw);
			} else {
				// ORDER_INDEPENDENT（嵌入 OIT 未启用）走到这里：降级为完全不透明随 solid
				// 渲染（2026-08-10 契约：TRANSLUCENT 混合态排序必错，不透明是可预期正确的保底）
				solidDraws.add(draw);
			}
		}
	}

	/**
	 * P3：嵌入 OIT 启用判定——配置开（enableOit + OitBackend ∈ {AUTO, EMBEDDED}）+
	 * pack 声明 gbuffers OIT（ranks 非空）且 translucent 程序有输出 attachment。
	 * 单秩（mellow）与双秩（Bliss 3,3 + frontmost）均启用；rank > 3 在
	 * {@link IrisOitInfo} 构造时拒绝（vec4[4] 数组容纳上限）。
	 * <p>
	 * OIT_EMBED_FIX_PLAN F2 新增两道防线：
	 * <ul>
	 * <li>运行期失败：{@code oitDisabled} 置位后 ORDER_INDEPENDENT 回退 solid（不透明降级），
	 * 消除"oitDraws 卡死消失"。</li>
	 * <li>容量前移：双 FBO 附件峰值（mainFbo=1+drawBuffers、coeffsFbo=coefficientCount）超
	 * {@code GL_MAX_COLOR_ATTACHMENTS} 时直接 false（Bliss 双秩单 FBO 需 13，双 FBO 峰值 8，
	 * RTX 3060 上限 8 可跑；llvmpipe 上限 8 同样可跑）——不再渲染期构造抛异常。</li>
	 * </ul>
	 */
	private boolean embeddedOitEnabled() {
		if (oitDisabled) {
			return false;
		}

		if (!(BackendConfig.INSTANCE.oitEnabled()
				&& (BackendConfig.INSTANCE.oitBackend() == BackendConfig.OitBackend.EMBEDDED
						|| BackendConfig.INSTANCE.oitBackend() == BackendConfig.OitBackend.AUTO))) {
			return false;
		}

		if (!IrisEmbedBridge.INSTANCE.isOitEnabled()) {
			return false;
		}

		int[] ranks = IrisEmbedBridge.INSTANCE.getGbuffersCoeffRanks();

		if (ranks.length == 0) {
			return false;
		}

		int[] drawBuffers = IrisEmbedBridge.INSTANCE.getGbuffersDrawBuffers();

		if (drawBuffers.length == 0) {
			return false;
		}

		// F2 容量前移：双 FBO 附件峰值超限 → 降级（不透明），不在渲染期抛异常
		try {
			var info = new IrisOitInfo(ranks, drawBuffers, IrisEmbedBridge.INSTANCE.getGbuffersOitOverrides());
			return info.maxFboAttachments() <= org.lwjgl.opengl.GL11.glGetInteger(GL32.GL_MAX_COLOR_ATTACHMENTS);
		} catch (IllegalArgumentException e) {
			// W2：pack 声明非法 rank（如 ranks=4）→ 记日志并禁用 OIT，不抛异常——
			// 否则 EngineImpl catch → triggerFallback → allChanged → 下帧再抛，逐帧重载刷屏
			FlwBackend.LOGGER.warn("Invalid OIT coefficientRanks, OIT disabled", e);
			oitDisabled = true;
			return false;
		}
	}

	/**
	 * draw 的删除由 instancer 删除驱动（IrisDraw 不经 instancer.addDrawCall 注册——
	 * 其签名绑定 AIC 的 InstancedDraw；mesh 引用由这里统一 release）+ 排序分流。
	 */
	private void cleanupAndSort() {
		removeEmptyInstancers();

		needSort |= allDraws.removeIf(draw -> {
			if (draw.deleted()) {
				draw.delete();
				return true;
			} else {
				return false;
			}
		});

		if (needSort) {
			allDraws.sort(DRAW_COMPARATOR);

			splitDraws();
			needSort = false;
		}
	}

	/**
	 * 上传本帧实例/网格/光照/全局 uniform 数据到 GPU（主 pass 与 shadow pass 共用）。
	 */
	private void uploadAllData(CommandEncoder encoder, LightStorage lightStorage) {
		for (var instancer : instancers.values()) {
			instancer.updateBuffer(encoder);
		}

		meshPool.flush(encoder);
		light.flush(lightStorage, encoder);
		Uniforms.uploadAll(encoder);
	}

	/**
	 * 裸 GL 绘制到 Iris gbuffers/shadow framebuffer（状态快照/恢复纪律参考
	 * InstancedDrawManager 的 OIT 段；异常仅本帧降级，不触发整后端 fallback）。
	 *
	 * @param isShadow P2：true 走 shadow pass（SHADOW 系列 program + shadow framebuffer
	 *                 + 阴影矩阵 frame uniform + blend 强制 OFF）
	 */
	private void renderIris(List<IrisDraw> draws, boolean isShadow) {
		Object pipelineObj = IrisEmbedBridge.INSTANCE.getPipeline();

		if (!(pipelineObj instanceof IrisRenderingPipeline pipeline)) {
			return;
		}

		if (programCache == null) {
			programCache = programs.createPipelineProgramsCache();
		}
		try (var state = GlStateTracker.getRestoreState()) {
			// framebuffer 尺寸变更（窗口 resize）→ 重建
			if (IrisEmbedBridge.INSTANCE.consumeFramebufferChanged()) {
				deleteFramebuffers();
			}
		
			// 裸 GL 绘制显式设置视口（不依赖外部 GL 状态——切 pack 后 Iris 阶段状态
			// 可能残留错误 viewport，导致内容画到贴图外/错位不可见）；shadow 用 Iris 的阴影视口
			if (!isShadow) {
				var window = Minecraft.getInstance().getWindow();
				com.mojang.blaze3d.opengl.GlStateManager._viewport(0, 0, window.getWidth(), window.getHeight());
			}
			
			Uniforms.bindAll();
			if (isShadow) {
				// 槽 0 覆盖为阴影矩阵版（主 pass renderIris 重新 bindAll 恢复）
				IrisShadowFrameUniforms.BUFFER.bind();
			}
			meshPool.bind(vao);
			vao.bindForDraw();
			TextureBinder.bindLightAndOverlay();
			light.bind();

			for (var drawCall : draws) {
				var material = drawCall.material();
				var groupKey = drawCall.groupKey;
				var environment = groupKey.environment();

				var programId = EmbedProgram.fromTransparency(material.transparency(), isShadow);
				var framebuffer = isShadow
						? shadowFramebuffers.computeIfAbsent(programId, id -> (GlFramebuffer) IrisEmbedBridge.INSTANCE.createShadowFramebuffer(id))
						: framebuffers.computeIfAbsent(programId, id -> (GlFramebuffer) IrisEmbedBridge.INSTANCE.createGbuffersFramebuffer(id));

				if (framebuffer == null) {
					continue;
				}

				framebuffer.bind();

				var key = new IrisShaderKey(programId, groupKey.instanceType(), material, environment.contextShader(), isShadow, PipelineCompiler.OitMode.OFF, null);
				var program = programCache.get(key, pipeline);

				if (program == null) {
					continue;
				}

				program.bind();
				program.setInstancingUniforms(drawCall.mesh().baseVertex(), 0);

				var meshCenter = drawCall.mesh().meshCenter();
				program.setMeshCenter(meshCenter.x, meshCenter.y, meshCenter.z);

				setupEmbeddedMatrices(program, environment);

				MaterialRenderState.setup(material);
				if (isShadow) {
					// shadowcolor0 等 shadow target 不做混合（Colorwheel 的 shadow program
					// 默认 blendOverride=OFF 语义；材质级 blend 只适用于主 pass）
					com.mojang.blaze3d.opengl.GlStateManager._disableBlend();
				}

				Samplers.INSTANCE_BUFFER.makeActive();
				drawCall.render(instanceTexture);
			}
		} catch (RuntimeException e) {
			FlwBackend.LOGGER.error("Iris 嵌入点渲染失败（本帧降级）", e);
		}
	}

	/**
	 * P3：嵌入点 OIT 四阶段（Colorwheel 编排同款）：depthRange → 系数收集 →
	 * 累积 → composite 到 pack translucent framebuffer（mellow colortex0）。
	 * <p>
	 * 状态纪律同 {@link #renderIris}（GlStateTracker 恢复）；异常仅置 oitDisabled
	 * 跳过 OIT（AIC C10 同款），不触发整后端 fallback。GL_MAX blend equation 为
	 * 裸 GL 调用（绕过缓存），异常路径显式复位，防污染后续 MC 透明渲染。
	 */
	private void renderOitIris() {
		if (oitDisabled) {
			return;
		}

		Object pipelineObj = IrisEmbedBridge.INSTANCE.getPipeline();

		if (!(pipelineObj instanceof IrisRenderingPipeline pipeline)) {
			return;
		}

		if (programCache == null) {
			programCache = programs.createPipelineProgramsCache();
		}

		try (var state = GlStateTracker.getRestoreState()) {
			// 窗口 resize 或首次进入 → 建 OIT framebuffer/composite 程序（per-pipeline）
			if (oitFramebuffers == null || IrisEmbedBridge.INSTANCE.consumeFramebufferChanged()) {
				deleteOitResources();
				oitInfo = new IrisOitInfo(IrisEmbedBridge.INSTANCE.getGbuffersCoeffRanks(),
						IrisEmbedBridge.INSTANCE.getGbuffersDrawBuffers(),
						IrisEmbedBridge.INSTANCE.getGbuffersOitOverrides());
				oitPrograms = new IrisOitPrograms(FlwPrograms.SOURCES);
				oitFramebuffers = new IrisOitFramebuffers(oitPrograms, oitInfo);
			}

			// composite 目标：pack translucent framebuffer（mellow 的 colortex0）
			var target = (GlFramebuffer) framebuffers.computeIfAbsent(EmbedProgram.GBUFFERS_TRANSLUCENT,
					id -> (GlFramebuffer) IrisEmbedBridge.INSTANCE.createGbuffersFramebuffer(id));

			if (target == null) {
				return;
			}

			oitFramebuffers.prepare();
			if (!oitFramebuffers.isReady()) {
				// 无 Iris 深度纹理（resize 窗口期等）→ 本帧跳过
				return;
			}

			// 裸 GL 绘制显式设置视口（不依赖外部 GL 状态——translucentDraws 为空时
			// 本帧 renderIris 未执行，无残留视口可用）
			var window = Minecraft.getInstance().getWindow();
			com.mojang.blaze3d.opengl.GlStateManager._viewport(0, 0, window.getWidth(), window.getHeight());

			Uniforms.bindAll();
			meshPool.bind(vao);
			vao.bindForDraw();
			TextureBinder.bindLightAndOverlay();
			light.bind();

			oitFramebuffers.depthRange();
			submitOitDraws(PipelineCompiler.OitMode.DEPTH_RANGE, pipeline);
			oitFramebuffers.renderTransmittance();
			submitOitDraws(PipelineCompiler.OitMode.GENERATE_COEFFICIENTS, pipeline);
			oitFramebuffers.accumulate();
			submitOitDraws(PipelineCompiler.OitMode.EVALUATE, pipeline);
			oitFramebuffers.composite(target);
			// 无 VSync 时 GPU 执行与 swap 竞争导致撕裂（26.1.2 无帧同步 fence）——OIT 段后同步，
			// 保证本帧 OIT 内容在 swap 前完成（对齐 AIC 委托路径 InstancedDrawManager:447 同款）。
			// 代价：glFinish 全局屏障把帧率钳到 GPU 总吞吐。
			GL11.glFinish();
		} catch (RuntimeException e) {
			// 程序惰性编译失败/状态异常等——仅 OIT 降级，非 OIT 渲染不受影响
			FlwBackend.LOGGER.error("Iris 嵌入点 OIT 渲染失败，禁用 OIT（非 OIT 渲染不受影响）", e);
			oitDisabled = true;
			// GL_MAX 经裸 GL 设置（绕过缓存）——GlStateTracker 恢复不到，显式复位
			GL14.glBlendEquation(GL14.GL_FUNC_ADD);
			// F2：置位后强制重分流——否则已进 oitDraws 的 ORDER_INDEPENDENT 因
			// renderOitIris 早退永久消失（oitDisabled 后 splitDraws 认 oitDisabled 回退 solid）
			needSort = true;
			splitDraws();
		}
	}

	/**
	 * P3：OIT 阶段 draw 提交（OIT FBO 已由阶段方法绑定；program 按 OIT 变体 key 取）。
	 */
	private void submitOitDraws(PipelineCompiler.OitMode mode, IrisRenderingPipeline pipeline) {
		for (var drawCall : oitDraws) {
			var material = drawCall.material();
			var groupKey = drawCall.groupKey;
			var environment = groupKey.environment();

			var key = new IrisShaderKey(EmbedProgram.GBUFFERS_TRANSLUCENT, groupKey.instanceType(), material, environment.contextShader(), false, mode, oitInfo);
			var program = programCache.get(key, pipeline);

			if (program == null) {
				continue;
			}

			program.bind();
			program.setInstancingUniforms(drawCall.mesh().baseVertex(), 0);

			var meshCenter = drawCall.mesh().meshCenter();
			program.setMeshCenter(meshCenter.x, meshCenter.y, meshCenter.z);

			setupEmbeddedMatrices(program, environment);

			// setupOit 不设 blend（OIT 各阶段 blend 由 IrisOitFramebuffers 管理）
			MaterialRenderState.setupOit(material);

			Samplers.INSTANCE_BUFFER.makeActive();
			drawCall.render(instanceTexture);
		}
	}

	/**
	 * 嵌入环境矩阵上传（EmbeddedEnvironment 的组合矩阵；非嵌入环境跳过）。
	 */
	private void setupEmbeddedMatrices(EmbedIrisProgram program, Environment environment) {
		if (!(environment instanceof EmbeddedEnvironment embedded) || program.modelMatrixUniform == -1 && program.normalMatrixUniform == -1) {
			return;
		}

		if (program.modelMatrixUniform != -1) {
			org.lwjgl.opengl.GL31.glUniformMatrix4fv(program.modelMatrixUniform, false, embedded.poseComposed()
					.get(modelMatrixScratch));
		}

		if (program.normalMatrixUniform != -1) {
			org.lwjgl.opengl.GL31.glUniformMatrix3fv(program.normalMatrixUniform, false, embedded.normalComposed()
					.get(normalMatrixScratch));
		}
	}

	private void removeEmptyInstancers() {
		instancers.values()
				.removeIf(instancer -> {
					if (instancer.instanceCount() == 0) {
						instancer.delete();
						return true;
					} else {
						return false;
					}
				});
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
			IrisDraw draw = new IrisDraw(instancer, mesh, groupKey, entry.material(), key.bias(), i);

			allDraws.add(draw);
			needSort = true;
		}
	}

	@Override
	public void renderCrumbling(List<Engine.CrumblingBlock> crumblingBlocks) {
		// 首发：crumbling 不进嵌入点路径（P2 后续迭代）
	}

	@Override
	public void triggerFallback() {
		Minecraft.getInstance().levelRenderer.allChanged();
	}

	@Override
	public MeshPool meshPool() {
		// IrisMeshPool 是独立实现（扩展顶点格式），与 DrawManager.meshPool() 的 MeshPool
		// 类型不兼容；当前无外部调用者，返回 null 满足抽象（后续需要时再适配）
		return null;
	}

	/**
	 * Iris 渲染管线销毁（切 pack/关 shader）→ 清 framebuffer、OIT 资源与程序缓存。
	 */
	public void onIrisPipelineDestroy() {
		deleteFramebuffers();
		deleteOitResources();
		oitDisabled = false;
		// 切 pack 后旧 pack 下编译失败的 key 本可编译却命中负缓存 → 清空（C2）
		programs.clearBrokenShaders();

		if (programCache != null) {
			programCache.delete();
			programCache = null;
		}
	}

	private void deleteFramebuffers() {
		for (var framebuffer : framebuffers.values()) {
			IrisEmbedBridge.INSTANCE.destroyGbuffersFramebuffer(framebuffer);
		}

		for (var framebuffer : shadowFramebuffers.values()) {
			IrisEmbedBridge.INSTANCE.destroyShadowFramebuffer(framebuffer);
		}

		framebuffers.clear();
		shadowFramebuffers.clear();
	}

	/**
	 * P3：清理嵌入点 OIT 帧缓冲与 composite 程序（pipeline 销毁/resize 重建时）。
	 */
	private void deleteOitResources() {
		if (oitFramebuffers != null) {
			oitFramebuffers.delete();
			oitFramebuffers = null;
		}

		if (oitPrograms != null) {
			oitPrograms.delete();
			oitPrograms = null;
		}

		oitInfo = null;
	}

	@Override
	public void delete() {
		// W3：退世界/切后端（引擎销毁）时 Iris pipeline 可能仍存活、不触发
		// onIrisPipelineDestroy——programCache 的 GL 程序必须在此显式释放，否则反复
		// 进出世界累积泄漏
		if (programCache != null) {
			programCache.delete();
			programCache = null;
		}
		deleteFramebuffers();
		deleteOitResources();
		meshPool.delete();
		light.delete();
		instanceTexture.delete();
		vao.delete();
		programs.delete();
		super.delete();
	}

	/**
	 * 单个 draw 调用（等价 InstancedDraw：实例纹理绑定 + 网格绘制）。
	 */
	public class IrisDraw {
		public final GroupKey<?> groupKey;
		private final InstancedInstancer<?> instancer;
		private final IrisMeshPool.PooledMesh mesh;
		private final Material material;
		private final int bias;
		private final int indexOfMeshInModel;

		public IrisDraw(InstancedInstancer<?> instancer, IrisMeshPool.PooledMesh mesh, GroupKey<?> groupKey, Material material, int bias, int indexOfMeshInModel) {
			this.instancer = instancer;
			this.mesh = mesh;
			this.groupKey = groupKey;
			this.material = material;
			this.bias = bias;
			this.indexOfMeshInModel = indexOfMeshInModel;

			mesh.acquire();
		}

		public Material material() {
			return material;
		}

		public GroupKey<?> groupKey() {
			return groupKey;
		}

		public int bias() {
			return bias;
		}

		public int indexOfMeshInModel() {
			return indexOfMeshInModel;
		}

		public IrisMeshPool.PooledMesh mesh() {
			return mesh;
		}

		public int baseInstance() {
			return 0;
		}

		public void render(TextureBuffer instanceBuffer) {
			instancer.bind(instanceBuffer);
			mesh.draw(instancer.instanceCount());
		}

		public boolean deleted() {
			// vbo 在 updateBuffer 时才创建（init 是空方法）——不能以 vbo==null 判断删除，
			// 否则首帧（上传前）draw 全被误删。与 removeEmptyInstancers 同语义：
			// 空 instancer 的 draw 删除（非空 instancer 的 draw 保留）
			return instancer.instanceCount() == 0;
		}

		public void delete() {
			mesh.release();
		}
	}
}
