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
 * PLAN_IRIS_EMBEDDING.md P3：嵌入点 OIT 全屏程序（裸 GL 编译）。
 * <p>
 * composite 全屏 quad（fullscreen.vert + oit_composite.frag，McGuire 2018 资产）
 * 在嵌入点场景无法走 AIC 的 RenderPipeline 委托（Iris 是裸 GL framebuffer）——
 * 用与 {@code OitPrograms} 相同的 harness 结构裸 GL 编译；采样器绑定沿用 1.21.1
 * 惯例（accumulate→T0、depthRange→T7、系数→T8-11）。
 * <p>
 * 生命周期：per-pipeline（切 pack/关 shader 时随 {@code onIrisPipelineDestroy} 删除）。
 */
public class IrisOitPrograms {
	private static final Identifier FULLSCREEN = ResourceUtil.rl("internal/fullscreen.vert");
	private static final Identifier OIT_COMPOSITE = ResourceUtil.rl("internal/oit_composite.frag");

	private static final Compile<Identifier> COMPILE = new Compile<>();

	private final CompilationHarness<Identifier> harness;

	public IrisOitPrograms(ShaderSources sources) {
		harness = COMPILE.program()
				.link(COMPILE.shader(GlCompat.MAX_GLSL_VERSION, ShaderType.VERTEX)
						.nameMapper($ -> "fullscreen/fullscreen")
						.withResource(FULLSCREEN))
				.link(COMPILE.shader(GlCompat.MAX_GLSL_VERSION, ShaderType.FRAGMENT)
						.nameMapper(rl -> "fullscreen/" + ResourceUtil.toDebugFileNameNoExtension(rl))
						.onCompile((rl, compilation) -> {
							if (GlCompat.MAX_GLSL_VERSION.compareTo(GlslVersion.V400) < 0) {
								// Need to define FMA for the wavelet calculations
								compilation.define("fma(a, b, c)", "((a) * (b) + (c))");
							}
						})
						.withResource(s -> s))
				.postLink((key, program) -> {
					program.bind();
					Uniforms.setUniformBlockBindings(program);
					// 1.21.1 惯例：accumulate 绑 T0（composite 独立渲染，无单元冲突）
					program.setSamplerBinding("_flw_accumulate", GlTextureUnit.T0);
					program.setSamplerBinding("_flw_depthRange", Samplers.DEPTH_RANGE);
					program.setSamplerBinding("_flw_coefficients0", Samplers.COEFFICIENTS0);
					program.setSamplerBinding("_flw_coefficients1", Samplers.COEFFICIENTS1);
					program.setSamplerBinding("_flw_coefficients2", Samplers.COEFFICIENTS2);
					program.setSamplerBinding("_flw_coefficients3", Samplers.COEFFICIENTS3);

					GlProgram.unbind();
				})
				.harness("fullscreen", sources);
	}

	public GlProgram getCompositeProgram() {
		return harness.get(OIT_COMPOSITE);
	}

	public void delete() {
		harness.delete();
	}
}
