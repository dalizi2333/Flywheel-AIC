package dev.engine_room.flywheel.backend.compile.iris;

import dev.engine_room.flywheel.backend.Samplers;
import dev.engine_room.flywheel.backend.compile.core.CompilationHarness;
import dev.engine_room.flywheel.backend.compile.core.Compile;
import dev.engine_room.flywheel.backend.engine.uniform.Uniforms;
import dev.engine_room.flywheel.backend.gl.GlCompat;
import dev.engine_room.flywheel.backend.gl.GlTextureUnit;
import dev.engine_room.flywheel.backend.gl.shader.GlProgram;
import dev.engine_room.flywheel.backend.gl.shader.ShaderType;
import dev.engine_room.flywheel.backend.glsl.GlslVersion;
import dev.engine_room.flywheel.backend.glsl.ShaderSources;
import dev.engine_room.flywheel.lib.util.ResourceUtil;
import net.minecraft.resources.Identifier;

/**
 * PLAN_IRIS_EMBEDDING.md P3：嵌入点 OIT 全屏程序（裸 GL 编译，按 pack 配置 key 化）。
 * <p>
 * composite 全屏 quad（fullscreen.vert + 动态生成的 fragment）在嵌入点场景无法走
 * AIC 的 RenderPipeline 委托（Iris 是裸 GL framebuffer）——fragment 由
 * {@link IrisOitCompositeComponent} 按 (drawBuffers, ranks, overrides) 生成
 * （Colorwheel 式 key 化，Bliss 双秩/frontmost 多目标）。采样器绑定沿用 1.21.1
 * 惯例（accumulate→T0 起、depthRange→T7、系数→T8 起）。
 * <p>
 * 生命周期：per-pipeline（切 pack/关 shader 时随 {@code onIrisPipelineDestroy} 删除）。
 */
public class IrisOitPrograms {
	private static final Identifier FULLSCREEN = ResourceUtil.rl("internal/fullscreen.vert");

	private static final Compile<IrisOitInfo> COMPILE = new Compile<>();

	private final CompilationHarness<IrisOitInfo> harness;

	public IrisOitPrograms(ShaderSources sources) {
		harness = COMPILE.program()
				.link(COMPILE.shader(GlCompat.MAX_GLSL_VERSION, ShaderType.VERTEX)
						.nameMapper($ -> "fullscreen/fullscreen")
						.withResource(FULLSCREEN))
				.link(COMPILE.shader(GlCompat.MAX_GLSL_VERSION, ShaderType.FRAGMENT)
						.nameMapper($ -> "fullscreen/oit_composite")
						.onCompile((info, compilation) -> {
							if (GlCompat.MAX_GLSL_VERSION.compareTo(GlslVersion.V400) < 0) {
								// Need to define FMA for the wavelet calculations
								compilation.define("fma(a, b, c)", "((a) * (b) + (c))");
							}
						})
						.withComponent(info -> new IrisOitCompositeComponent(sources, info)))
				.postLink((info, program) -> {
					program.bind();
					Uniforms.setUniformBlockBindings(program);
					// 1.21.1 惯例：accumulate 从 T0 起（composite 独立渲染，无单元冲突）
					for (int i = 0; i < info.drawBuffers().length; i++) {
						program.setSamplerBinding("_flw_accumulate" + info.drawBuffers()[i], GlTextureUnit.fromGlEnum(GlTextureUnit.T0.glEnum + i));
					}
					program.setSamplerBinding("_flw_depthRange", Samplers.DEPTH_RANGE);
					for (int i = 0; i < info.rankCount(); i++) {
						program.setSamplerBinding("_flw_coefficients" + i, Samplers.getCoefficient(i));
					}

					GlProgram.unbind();
				})
				.harness("fullscreen", sources);
	}

	public GlProgram getCompositeProgram(IrisOitInfo info) {
		return harness.get(info);
	}

	public void delete() {
		harness.delete();
	}
}
