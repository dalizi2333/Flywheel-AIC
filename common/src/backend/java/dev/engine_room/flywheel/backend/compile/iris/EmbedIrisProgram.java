package dev.engine_room.flywheel.backend.compile.iris;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL31;

import com.google.common.collect.ImmutableSet;
import com.mojang.blaze3d.opengl.GlStateManager;

import dev.engine_room.flywheel.backend.Samplers;
import dev.engine_room.flywheel.backend.compile.PipelineCompiler;
import dev.engine_room.flywheel.backend.engine.embed.EmbeddingUniforms;
import dev.engine_room.flywheel.backend.iris.EmbedProgram;
import net.irisshaders.iris.gl.program.ProgramImages;
import net.irisshaders.iris.gl.program.ProgramSamplers;
import net.irisshaders.iris.gl.program.ProgramUniforms;
import net.irisshaders.iris.gl.shader.GlShader;
import net.irisshaders.iris.gl.shader.ShaderType;
import net.irisshaders.iris.gl.state.FogMode;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.uniforms.CommonUniforms;
import net.irisshaders.iris.uniforms.custom.CustomUniforms;

/**
 * PLAN_IRIS_EMBEDDING.md S4：嵌入点 Iris 程序对象。
 * <p>
 * Iris 内部 API 交互的唯一收拢点（uniforms/samplers/images/flipped/attrib 绑定）。
 * 创建流程：Iris GlShader 编译 → glCreateProgram + attrib location（0-9 固定）+
 * link → Iris ProgramUniforms/ProgramSamplers/ProgramImages builder（保留 Flywheel
 * 已占用纹理单元）→ CommonUniforms + pack 自定义 uniform + gbuffer samplers。
 */
public class EmbedIrisProgram {
	/**
	 * 保留纹理单元（Flywheel 已占用）：Iris 分配 sampler 时跳过，防冲突。
	 * <p>COEFFICIENTS0-3/NOISE（P3）仅 OIT 变体使用，一并保留——OIT 程序经
	 * Iris sampler builder 分配时不会侵占这些单元。
	 */
	public static ImmutableSet<Integer> getReservedTextureUnits() {
		List<Integer> res = new ArrayList<>();
		res.add(Samplers.DIFFUSE.number);
		res.add(Samplers.OVERLAY.number);
		res.add(Samplers.LIGHT.number);
		res.add(Samplers.CRUMBLING.number);
		res.add(Samplers.INSTANCE_BUFFER.number);
		res.add(Samplers.LIGHT_LUT.number);
		res.add(Samplers.LIGHT_SECTIONS.number);
		res.add(Samplers.DEPTH_RANGE.number);
		res.add(Samplers.COEFFICIENTS0.number);
		res.add(Samplers.COEFFICIENTS1.number);
		res.add(Samplers.COEFFICIENTS2.number);
		res.add(Samplers.COEFFICIENTS3.number);
		res.add(Samplers.NOISE.number);
		return ImmutableSet.copyOf(res);
	}

	private final GlShader vertex;
	private final GlShader fragment;
	private final int handle;
	private final ProgramUniforms uniforms;
	private final CustomUniforms customUniforms;
	private final ProgramSamplers samplers;
	private final ProgramImages images;

	/** P2：程序对应的嵌入点契约（group 决定是否 shadow pass 程序）。 */
	private final EmbedProgram programId;

	/** P3：OIT 模式（非 OFF 时注册 OIT 采样器，程序输出 OIT attachment）。 */
	private final PipelineCompiler.OitMode oitMode;

	/** P3：OIT 配置（系数秩数决定采样器注册数量；非 OFF 时非 null）。 */
	@Nullable
	private final IrisOitInfo oitInfo;

	public final int baseVertexUniform;
	public final int baseInstanceUniform;
	public final int packedMaterialUniform;
	public final int modelMatrixUniform;
	public final int normalMatrixUniform;
	public final int meshCenterUniform;

	private EmbedIrisProgram(String name, EmbedProgram programId, String vertex, String fragment, IrisRenderingPipeline pipeline, PipelineCompiler.OitMode oitMode, @Nullable IrisOitInfo oitInfo) {
		this.programId = programId;
		this.oitMode = oitMode;
		this.oitInfo = oitInfo;
		this.vertex = new GlShader(ShaderType.VERTEX, name + ".vsh", vertex);
		this.fragment = new GlShader(ShaderType.FRAGMENT, name + ".fsh", fragment);

		this.handle = GL20.glCreateProgram();

		GL20.glAttachShader(this.handle, this.vertex.getHandle());
		GL20.glAttachShader(this.handle, this.fragment.getHandle());

		// attrib location 固定绑定（0-9，与 IrisVertex/vertex_input.vert 声明顺序一致）
		GL20.glBindAttribLocation(this.handle, 0, "_flw_aPos");
		GL20.glBindAttribLocation(this.handle, 1, "_flw_aColor");
		GL20.glBindAttribLocation(this.handle, 2, "_flw_aTexCoord");
		GL20.glBindAttribLocation(this.handle, 3, "_flw_aLight");
		GL20.glBindAttribLocation(this.handle, 4, "_flw_aNormal");
		GL20.glBindAttribLocation(this.handle, 5, "_clrwl_aEntity");
		GL20.glBindAttribLocation(this.handle, 6, "_clrwl_aMidTexCoord");
		GL20.glBindAttribLocation(this.handle, 7, "_clrwl_aTangent");
		GL20.glBindAttribLocation(this.handle, 8, "_clrwl_aMidBlock");
		GL20.glBindAttribLocation(this.handle, 9, "_flw_aOverlay");

		GL20.glLinkProgram(this.handle);

		if (GL20.glGetProgrami(this.handle, GL20.GL_LINK_STATUS) != GL20.GL_TRUE) {
			var err = new RuntimeException("Shader link error in Iris embedding program: " + GL20.glGetProgramInfoLog(this.handle));
			GL20.glDeleteProgram(this.handle);
			this.vertex.destroy();
			this.fragment.destroy();
			throw err;
		}

		var uniformBuilder = ProgramUniforms.builder(name, this.handle);
		var samplerBuilder = ProgramSamplers.builder(this.handle, getReservedTextureUnits());
		var imageBuilder = ProgramImages.builder(this.handle);

		samplerBuilder.addExternalSampler(Samplers.DIFFUSE.number, "flw_diffuseTex");
		samplerBuilder.addExternalSampler(Samplers.OVERLAY.number, "flw_overlayTex");
		samplerBuilder.addExternalSampler(Samplers.CRUMBLING.number, "_flw_crumblingTex");
		samplerBuilder.addExternalSampler(Samplers.INSTANCE_BUFFER.number, "_flw_instances");
		samplerBuilder.addExternalSampler(Samplers.LIGHT_LUT.number, "_flw_lightLut");
		samplerBuilder.addExternalSampler(Samplers.LIGHT_SECTIONS.number, "_flw_lightSections");
		samplerBuilder.addExternalSampler(Samplers.DEPTH_RANGE.number, "_flw_depthRange");

		if (oitMode != PipelineCompiler.OitMode.OFF) {
			// P3：OIT 变体程序按系数秩数注册采样器（每秩一张 sampler2DArray，Bliss
			// 双秩 2 张；纹理绑定在渲染侧 prepare 阶段完成）。
			for (int i = 0; i < oitInfo.rankCount(); i++) {
				samplerBuilder.addExternalSampler(Samplers.getCoefficient(i).number, "_flw_coefficients" + i);
			}
			samplerBuilder.addExternalSampler(Samplers.NOISE.number, "_flw_blueNoise");
		}

		// flipped：shadow/afterTranslucent/常规 三分（pack 的 flipped 缓冲状态，
		// 与 Colorwheel ClrwlProgram 同款；shadow 程序经 SHADOW 组判定）
		var flipped = flippedFor(pipeline);
		CommonUniforms.addDynamicUniforms(uniformBuilder, FogMode.PER_VERTEX);
		pipeline.getCustomUniforms().assignTo(uniformBuilder);
		pipeline.addGbufferOrShadowSamplers(samplerBuilder, imageBuilder, flipped, isShadow(),
				false, true, false); // Use Flywheel texture and overlay samplers
		pipeline.getCustomUniforms().mapholderToPass(uniformBuilder, this);

		this.uniforms = uniformBuilder.buildUniforms();
		this.customUniforms = pipeline.getCustomUniforms();
		this.samplers = samplerBuilder.build();
		this.images = imageBuilder.build();

		this.baseVertexUniform = tryGetUniformLocation("_flw_baseVertex");
		this.baseInstanceUniform = tryGetUniformLocation("_flw_baseInstance");
		this.packedMaterialUniform = tryGetUniformLocation("_clrwl_packedMaterial");
		this.modelMatrixUniform = tryGetUniformLocation(EmbeddingUniforms.MODEL_MATRIX);
		this.normalMatrixUniform = tryGetUniformLocation(EmbeddingUniforms.NORMAL_MATRIX);
		this.meshCenterUniform = tryGetUniformLocation("_clrwl_meshCenterUniform");
	}

	private boolean isShadow() {
		return programId.group() == EmbedProgram.Group.SHADOW;
	}

	private Supplier<ImmutableSet<Integer>> flippedFor(IrisRenderingPipeline pipeline) {
		if (isShadow()) {
			return pipeline::getFlippedBeforeShadow;
		} else if (programId.afterTranslucent()) {
			return pipeline::getFlippedAfterTranslucent;
		} else {
			return pipeline::getFlippedAfterPrepare;
		}
	}

	private int tryGetUniformLocation(CharSequence name) {
		return GL20.glGetUniformLocation(this.handle, name);
	}

	public static EmbedIrisProgram createProgram(String name, EmbedProgram programId, IrisProgramCompiler.EmbeddedSources source, IrisRenderingPipeline pipeline, PipelineCompiler.OitMode oitMode, @Nullable IrisOitInfo oitInfo) {
		return new EmbedIrisProgram(name, programId, source.vertex(), source.fragment(), pipeline, oitMode, oitInfo);
	}

	public void bind() {
		GlStateManager._glUseProgram(this.handle);

		samplers.update();
		uniforms.update();
		customUniforms.push(this);
		images.update();
	}

	public void unbind() {
		ProgramUniforms.clearActiveUniforms();
		ProgramSamplers.clearActiveSamplers();
	}

	public void setInstancingUniforms(int baseVertex, int baseInstance) {
		if (baseVertexUniform != -1) {
			GL31.glUniform1ui(baseVertexUniform, baseVertex);
		}
		if (baseInstanceUniform != -1) {
			GL31.glUniform1i(baseInstanceUniform, baseInstance);
		}
	}

	public void setMeshCenter(float x, float y, float z) {
		if (meshCenterUniform != -1) {
			GL31.glUniform4f(meshCenterUniform, x, y, z, 0.0f);
		}
	}

	public void free() {
		GL31.glDeleteProgram(this.handle);
		this.vertex.destroy();
		this.fragment.destroy();
	}
}
