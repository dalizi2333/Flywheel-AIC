package dev.engine_room.flywheel.backend.engine.iris;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL32;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderSystem;

import dev.engine_room.flywheel.api.backend.Engine;
import dev.engine_room.flywheel.api.instance.Instance;
import dev.engine_room.flywheel.api.instance.InstanceType;
import dev.engine_room.flywheel.api.material.Material;
import dev.engine_room.flywheel.api.material.Transparency;
import dev.engine_room.flywheel.backend.FlwBackend;
import dev.engine_room.flywheel.backend.Samplers;
import dev.engine_room.flywheel.backend.compile.ContextShader;
import dev.engine_room.flywheel.backend.compile.iris.EmbedIrisProgram;
import dev.engine_room.flywheel.backend.compile.iris.EmbedPrograms;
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
	private boolean needSort;

	/**
	 * 当前 pipeline 的 gbuffers framebuffer（per-program；pipeline destroy 时清空重建）。
	 */
	private final Map<EmbedProgram, GlFramebuffer> framebuffers = new EnumMap<>(EmbedProgram.class);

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

		removeEmptyInstancers();

		// draw 的删除由 instancer 删除驱动（IrisDraw 不经 instancer.addDrawCall 注册——
		// 其签名绑定 AIC 的 InstancedDraw；mesh 引用由这里统一 release）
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

		if (allDraws.isEmpty()) {
			return;
		}

		// AFTER_OPAQUE（默认）模式：EngineImpl.render 调 drawManager.render——
		// 上传+绘制一体（与 AIC InstancedDrawManager.render 同语义）
		var encoder = RenderSystem.getDevice()
				.createCommandEncoder();

		for (var instancer : instancers.values()) {
			instancer.updateBuffer(encoder);
		}

		meshPool.flush(encoder);
		light.flush(lightStorage, encoder);
		Uniforms.uploadAll(encoder);

		renderIris(solidDraws);
	}

	@Override
	public void upload(LightStorage lightStorage, EnvironmentStorage environmentStorage) {
		flushInitializations();

		removeEmptyInstancers();

		// draw 的删除由 instancer 删除驱动（IrisDraw 不经 instancer.addDrawCall 注册——
		// 其签名绑定 AIC 的 InstancedDraw；mesh 引用由这里统一 release）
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
		Uniforms.uploadAll(encoder);
	}

	@Override
	public void draw(RenderTarget target) {
		if (allDraws.isEmpty()) {
			return;
		}

		renderIris(solidDraws);
	}

	/**
	 * 半透明提交（S6：RenderLevelStageEvent.AfterTranslucentFeatures 时机——
	 * translucent 地形之前，与 Colorwheel 的 translucentTerrain 注入位置语义一致）。
	 */
	public void renderTranslucent() {
		if (translucentDraws.isEmpty()) {
			return;
		}

		renderIris(translucentDraws);
	}

	private void splitDraws() {
		solidDraws.clear();
		translucentDraws.clear();

		for (var draw : allDraws) {
			var transparency = draw.material()
					.transparency();

			if (transparency == Transparency.TRANSLUCENT || transparency == Transparency.ORDER_INDEPENDENT) {
				translucentDraws.add(draw);
			} else {
				solidDraws.add(draw);
			}
		}
	}

	/**
	 * 裸 GL 绘制到 Iris gbuffers framebuffer（状态快照/恢复纪律参考 InstancedDrawManager
	 * 的 OIT 段；异常仅本帧降级，不触发整后端 fallback）。
	 */
	private void renderIris(List<IrisDraw> draws) {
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

			Uniforms.bindAll();
			meshPool.bind(vao);
			vao.bindForDraw();
			TextureBinder.bindLightAndOverlay();
			light.bind();

			for (var drawCall : draws) {
				var material = drawCall.material();
				var groupKey = drawCall.groupKey;
				var environment = groupKey.environment();

				var programId = EmbedProgram.fromTransparency(material.transparency(), false);
				var framebuffer = framebuffers.computeIfAbsent(programId, id -> (GlFramebuffer) IrisEmbedBridge.INSTANCE.createGbuffersFramebuffer(id));

				if (framebuffer == null) {
					continue;
				}

				framebuffer.bind();

				var key = new IrisShaderKey(programId, groupKey.instanceType(), material, environment.contextShader(), false);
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

				Samplers.INSTANCE_BUFFER.makeActive();
				drawCall.render(instanceTexture);
			}
		} catch (RuntimeException e) {
			FlwBackend.LOGGER.error("Iris 嵌入点渲染失败（本帧降级）", e);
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
					.get(new float[16]));
		}

		if (program.normalMatrixUniform != -1) {
			org.lwjgl.opengl.GL31.glUniformMatrix3fv(program.normalMatrixUniform, false, embedded.normalComposed()
					.get(new float[9]));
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
	 * Iris 渲染管线销毁（切 pack/关 shader）→ 清 framebuffer 与程序缓存。
	 */
	public void onIrisPipelineDestroy() {
		deleteFramebuffers();

		if (programCache != null) {
			programCache.delete();
			programCache = null;
		}
	}

	private void deleteFramebuffers() {
		for (var framebuffer : framebuffers.values()) {
			IrisEmbedBridge.INSTANCE.destroyGbuffersFramebuffer(framebuffer);
		}

		framebuffers.clear();
	}

	@Override
	public void delete() {
		deleteFramebuffers();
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
