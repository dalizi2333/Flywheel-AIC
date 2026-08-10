package dev.engine_room.flywheel.backend.compile;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.CompareOp;
import com.mojang.blaze3d.platform.DestFactor;
import com.mojang.blaze3d.platform.SourceFactor;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.TextureFormat;
import com.mojang.blaze3d.vertex.VertexFormat;

import dev.engine_room.flywheel.api.instance.InstanceType;
import dev.engine_room.flywheel.api.material.DepthTest;
import dev.engine_room.flywheel.api.material.Material;
import dev.engine_room.flywheel.api.material.Transparency;
import dev.engine_room.flywheel.api.material.WriteMask;
import dev.engine_room.flywheel.backend.InternalVertex;
import dev.engine_room.flywheel.backend.compile.core.Compile;
import dev.engine_room.flywheel.backend.compile.core.ShaderCache;
import dev.engine_room.flywheel.backend.engine.uniform.FrameUniforms;
import dev.engine_room.flywheel.backend.engine.uniform.Uniforms;
import dev.engine_room.flywheel.backend.gl.shader.ShaderType;
import dev.engine_room.flywheel.backend.glsl.SourceComponent;
import dev.engine_room.flywheel.lib.material.CutoutShaders;
import net.minecraft.resources.Identifier;

/**
 * 26.1.2 C 组：Instancing 后端 RenderPipeline 委托层。
 *
 * <p>{@link PipelineCompiler.PipelineProgramKey} → MC {@link RenderPipeline}（实例驻留，
 * 命中 MC 侧 pipelineCache 的 IdentityHashMap）+ 唯一 shader id 对（源码经
 * {@link FlwShaderSource} 供 precompilePipeline 拦截）。组件链与 GL 编译路径共享
 * （{@link PipelineCompiler#createStitcher}），保证两条路径的源码拼装单一事实源。
 *
 * <p>材质 GL 状态（cull/depthTest/transparency/writeMask/polygonOffset）编译进管线并参与
 * 缓存键（{@link FlwPipelineKey}）：polygonOffset 映射 DepthStencilState 的 depth bias；OIT
 * 变体不在委托范围（浮点格式墙，见 PLAN_FIXES_26.1.2.md C 组硬墙节），调用方只允许 OitMode.OFF。
 */
public class FlwPipelines {
	/** 每 draw 的材质/实例参数块（std140，见 flywheel:internal/flw_material_block.glsl）。 */
	public static final String MATERIAL_BLOCK_NAME = "_FlwMaterialUniforms";
	/** 实例数据 texel buffer 资源名（RED8I，1 字节/texel，位组装见 BufferTextureInstanceComponent）。 */
	public static final String INSTANCES_TEXEL_NAME = "_flw_instances";
	public static final String LIGHT_LUT_TEXEL_NAME = "_flw_lightLut";
	public static final String LIGHT_SECTIONS_TEXEL_NAME = "_flw_lightSections";
	/** crumbling 裂纹纹理 sampler（shader common.frag 的 _FLW_CRUMBLING 分支声明，带下划线，勿按 flw_* 风格改名）。 */
	public static final String CRUMBLING_TEX_SAMPLER_NAME = "_flw_crumblingTex";
	/** 材质块大小：uvec2(8) + int(4) + uint(4) + mat4(64) + mat3(48) = 128B。 */
	public static final int MATERIAL_BLOCK_SIZE = 128;

	private final ShaderCache shaderCache = new ShaderCache();
	private final FlwShaderSource shaderSource = new FlwShaderSource();
	private final Compile.ProgramStitcher<PipelineCompiler.PipelineProgramKey> stitcher;
	private final Map<FlwPipelineKey, RenderPipeline> pipelines = new HashMap<>();

	/**
	 * 管线缓存组合键：着色器程序变体 + 烘焙进 RenderPipeline 的固定功能状态。
	 *
	 * <p>{@link PipelineCompiler.PipelineProgramKey} 只描述着色器源码变体；混合/深度/剔除
	 * 状态（transparency/writeMask/depthTest/polygonOffset/backfaceCulling）编译进管线对象后
	 * 必须参与缓存键，否则固定功能状态不同的材质会互相复用管线（先编译者生效）——如
	 * TRANSLUCENT 与 ORDER_INDEPENDENT 降级组合的碰撞（见 README「C10 OIT 说明」）。
	 */
	private record FlwPipelineKey(PipelineCompiler.PipelineProgramKey program, Transparency transparency, WriteMask writeMask, DepthTest depthTest, boolean polygonOffset, boolean backfaceCulling) {
	}

	public FlwPipelines(Pipeline pipeline, List<SourceComponent> vertexComponents, List<SourceComponent> fragmentComponents, Collection<String> extensions) {
		stitcher = PipelineCompiler.createStitcher(pipeline, vertexComponents, fragmentComponents, extensions, InternalVertex.INSTANCING_LAYOUT_SHADER);
	}

	public FlwShaderSource shaderSource() {
		return shaderSource;
	}

	/**
	 * 获取（并按需编译）给定 key 的 RenderPipeline。
	 *
	 * @throws UnsupportedOperationException 传入非 OFF 的 OIT 模式（OIT 保持裸 GL，见 C10）
	 */
	public RenderPipeline get(InstanceType<?> instanceType, ContextShader contextShader, Material material, PipelineCompiler.OitMode oit) {
		if (oit != PipelineCompiler.OitMode.OFF) {
			throw new UnsupportedOperationException("RenderPipeline 委托路径不支持 OIT 变体: " + oit);
		}

		var programKey = new PipelineCompiler.PipelineProgramKey(instanceType, contextShader, material.light(), material.shaders(), material.cutout() != CutoutShaders.OFF, FrameUniforms.debugOn(), oit);
		// 固定功能状态（transparency/writeMask/depthTest/polygonOffset/backfaceCulling）烘焙进
		// 管线后参与缓存键，防止状态不同的材质互相复用管线（见 FlwPipelineKey javadoc）。
		var key = new FlwPipelineKey(programKey, material.transparency(), material.writeMask(), material.depthTest(), material.polygonOffset(), material.backfaceCulling());
		return pipelines.computeIfAbsent(key, k -> compile(k.program(), material));
	}

	private RenderPipeline compile(PipelineCompiler.PipelineProgramKey key, Material material) {
		var sources = stitcher.compileSources(key, shaderCache, FlwPrograms.SOURCES);
		var vertex = sources.get(ShaderType.VERTEX);
		var fragment = sources.get(ShaderType.FRAGMENT);

		var vertexId = Identifier.fromNamespaceAndPath("flywheel", vertex.name());
		var fragmentId = Identifier.fromNamespaceAndPath("flywheel", fragment.name());
		shaderSource.register(vertexId, vertex.source());
		shaderSource.register(fragmentId, fragment.source());

		var builder = RenderPipeline.builder()
				.withLocation(Identifier.fromNamespaceAndPath("flywheel", vertex.name()))
				.withVertexShader(vertexId)
				.withFragmentShader(fragmentId)
				.withVertexFormat(InternalVertex.VERTEX_FORMAT, VertexFormat.Mode.TRIANGLES)
				.withUniform(Uniforms.FRAME_BLOCK_NAME, UniformType.UNIFORM_BUFFER)
				.withUniform(Uniforms.FOG_BLOCK_NAME, UniformType.UNIFORM_BUFFER)
				.withUniform(Uniforms.OPTIONS_BLOCK_NAME, UniformType.UNIFORM_BUFFER)
				.withUniform(Uniforms.PLAYER_BLOCK_NAME, UniformType.UNIFORM_BUFFER)
				.withUniform(Uniforms.LEVEL_BLOCK_NAME, UniformType.UNIFORM_BUFFER)
				.withUniform(MATERIAL_BLOCK_NAME, UniformType.UNIFORM_BUFFER)
				.withUniform(INSTANCES_TEXEL_NAME, UniformType.TEXEL_BUFFER, TextureFormat.RED8I)
				.withUniform(LIGHT_LUT_TEXEL_NAME, UniformType.TEXEL_BUFFER, TextureFormat.RED8I)
				.withUniform(LIGHT_SECTIONS_TEXEL_NAME, UniformType.TEXEL_BUFFER, TextureFormat.RED8I)
				.withSampler("flw_diffuseTex")
				.withSampler("flw_overlayTex")
				.withSampler("flw_lightTex");
		// crumbling 变体专用 sampler（shader common.frag 的 _FLW_CRUMBLING 分支引用）。
		// 条件声明：非 crumbling pipeline 对象逐字节不变（零回归），且避免 MC 编译期
		// "does not use sampler" 警告噪音（GlProgram.setupUniforms 仅 warn，但污染日志）。
		if (key.contextShader() == ContextShader.CRUMBLING) {
			builder.withSampler(CRUMBLING_TEX_SAMPLER_NAME);
		}
		var pipeline = builder.withCull(material.backfaceCulling())
				.withColorTargetState(colorTargetState(material))
				.withDepthStencilState(depthStencilState(material))
				.build();

		// 用自定义 ShaderSource 预编译并注入 MC 管线缓存，
		// 后续 pass.setPipeline() 命中缓存，不再走 defaultShaderSource。
		RenderSystem.getDevice().precompilePipeline(pipeline, shaderSource);

		return pipeline;
	}

	private static ColorTargetState colorTargetState(Material material) {
		var writeMask = material.writeMask()
				.color() ? ColorTargetState.WRITE_ALL : ColorTargetState.WRITE_NONE;

		return switch (material.transparency()) {
		case OPAQUE -> new ColorTargetState(Optional.empty(), writeMask);
		case ADDITIVE -> new ColorTargetState(Optional.of(BlendFunction.ADDITIVE), writeMask);
		case LIGHTNING -> new ColorTargetState(Optional.of(BlendFunction.LIGHTNING), writeMask);
		case GLINT -> new ColorTargetState(Optional.of(BlendFunction.GLINT), writeMask);
		case CRUMBLING -> new ColorTargetState(Optional.of(new BlendFunction(SourceFactor.DST_COLOR, DestFactor.SRC_COLOR, SourceFactor.ONE, DestFactor.ZERO)), writeMask);
		case TRANSLUCENT -> new ColorTargetState(Optional.of(BlendFunction.TRANSLUCENT), writeMask);
		// OIT 材质默认走委托路径 = 降级为完全不透明（BackendConfig.oitEnabled 开启时
		// ORDER_INDEPENDENT 不进委托路径，走 OitFramebuffer 裸 GL 四阶段）。
		// 降级策略（2026-08-10 定调并验证）：不按 TRANSLUCENT 渲染——TRANSLUCENT blend +
		// writeMask.depth=true 是"半透明混合+不透明深度"混合态，自身多对象排序必错、与原版
		// translucent 无法同 pass 排序，只会产生"透过看消失/变亮"类伪影；降级为完全不透明是
		// 可预期正确的保底（近不透明方块视觉无差异，半透明方块实心化）。定调与实测
		// 见 README「C10 OIT 说明」2026-08-10 节。
		case ORDER_INDEPENDENT -> new ColorTargetState(Optional.empty(), writeMask);
		};
	}

	private static DepthStencilState depthStencilState(Material material) {
		var depthTest = switch (material.depthTest()) {
		case OFF, ALWAYS -> CompareOp.ALWAYS_PASS;
		case NEVER -> CompareOp.NEVER_PASS;
		case LESS -> CompareOp.LESS_THAN;
		case EQUAL -> CompareOp.EQUAL;
		case LEQUAL -> CompareOp.LESS_THAN_OR_EQUAL;
		case GREATER -> CompareOp.GREATER_THAN;
		case NOTEQUAL -> CompareOp.NOT_EQUAL;
		case GEQUAL -> CompareOp.GREATER_THAN_OR_EQUAL;
		};

		var writeDepth = material.writeMask()
				.depth();

		if (material.polygonOffset()) {
			// 与 MaterialRenderState.setupPolygonOffset 的 glPolygonOffset(-1, -10) 等价
			return new DepthStencilState(depthTest, writeDepth, -1.0F, -10.0F);
		}

		return new DepthStencilState(depthTest, writeDepth);
	}
}
