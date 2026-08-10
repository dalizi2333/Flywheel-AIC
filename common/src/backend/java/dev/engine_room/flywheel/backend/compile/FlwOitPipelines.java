package dev.engine_room.flywheel.backend.compile;

import java.io.IOException;
import java.io.Reader;
import java.util.Optional;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.CompareOp;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;

import dev.engine_room.flywheel.backend.engine.uniform.Uniforms;
import dev.engine_room.flywheel.backend.gl.GlCompat;
import dev.engine_room.flywheel.backend.glsl.FlywheelGlslPreprocessor;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;

/**
 * OIT 全屏后处理管线（RenderPipeline 委托路径）：
 * composite 全屏 quad（fullscreen.vert + oit_composite.frag）编译为 MC RenderPipeline，
 * 使 OIT composite 阶段脱离裸 GL 状态机（FBO 绑定/手动 blend/深度状态），
 * 经 {@code createRenderPass} + {@code pass.draw(0,3)} 绘制到主目标/itemEntity 目标。
 *
 * <p>fragment 的 {@code #moj_import} 经 {@link FlywheelGlslPreprocessor} 展开为扁平源
 * 注册到 {@link FlwShaderSource}，由 {@code precompilePipeline} 编译并注入 MC 管线缓存。</p>
 */
public final class FlwOitPipelines {
	private static final Identifier FULLSCREEN = Identifier.fromNamespaceAndPath("flywheel", "flywheel/internal/fullscreen.vert");
	private static final Identifier OIT_COMPOSITE = Identifier.fromNamespaceAndPath("flywheel", "flywheel/internal/oit_composite.frag");

	private static RenderPipeline composite;

	private FlwOitPipelines() {
	}

	/**
	 * OIT composite 全屏管线（惰性编译一次）。
	 */
	public static RenderPipeline composite() {
		if (composite == null) {
			composite = compileComposite();
		}
		return composite;
	}

	/**
	 * 资源重载后调用：MC 清 shaderCache/pipelineCache，旧管线对象重编译会用默认 shader 源
	 * 找不到 flywheel 源而失效——重置缓存使下次 {@link #composite()} 用新 FlwShaderSource 重编译。
	 */
	public static void reset() {
		composite = null;
	}

	private static RenderPipeline compileComposite() {
		var manager = Minecraft.getInstance().getResourceManager();

		// MC 的 RenderPipeline 编译要求源自带 #version（裸 GL harness 的 Compilation.version 自动加，
		// RenderPipeline 路径需显式——否则编译器默认 GLSL 110，vec4 数组/gl_VertexID 全报错）
		String vertexSource = withVersion(readResource(manager, FULLSCREEN));
		String fragmentSource = withVersion(expandImports(manager, OIT_COMPOSITE));

		var vertexId = Identifier.fromNamespaceAndPath("flywheel", "oit_fullscreen");
		var fragmentId = Identifier.fromNamespaceAndPath("flywheel", "oit_composite");

		var shaderSource = new FlwShaderSource();
		shaderSource.register(vertexId, vertexSource);
		shaderSource.register(fragmentId, fragmentSource);

		var pipeline = RenderPipeline.builder()
				.withLocation(Identifier.fromNamespaceAndPath("flywheel", "oit_composite"))
				.withVertexShader(vertexId)
				.withFragmentShader(fragmentId)
				.withVertexFormat(DefaultVertexFormat.EMPTY, VertexFormat.Mode.TRIANGLES)
				.withUniform(Uniforms.FRAME_BLOCK_NAME, UniformType.UNIFORM_BUFFER)
				.withSampler("_flw_accumulate")
				.withSampler("_flw_depthRange")
				.withSampler("_flw_coefficients0")
				.withSampler("_flw_coefficients1")
				.withSampler("_flw_coefficients2")
				.withSampler("_flw_coefficients3")
				.withCull(false)
				// final color = (1 - transmittance_total) * sum(...) / sum(...) + color_dst * transmittance_total
				// alpha 输出 (1 - transmittance_total)（fabulous blit shader 消费）——与裸 GL composite 一致
				.withColorTargetState(new ColorTargetState(Optional.of(BlendFunction.TRANSLUCENT), ColorTargetState.WRITE_ALL))
				// 深度写入 = true（对齐 1.21.1 官方 OitFramebuffer.composite 的 depthMask(true)）：
				// composite shader 输出最浅片元深度到 gl_FragDepth，OIT 方块挡住后方 MC translucent
				// （玻璃/云被 OIT 挡住是官方明确选择的语义；移植时误写 false 导致玻璃/云叠上来变亮，
				// runClient 实测复现后恢复，见 README「C10 OIT 说明」2026-08-10 节）。depth test ALWAYS（有 OIT 片元的像素才
				// 有 discard 守卫，无条件写深度不会破坏已有 opaque 深度——shader 用 gl_FragDepth 覆盖）。
				.withDepthStencilState(new DepthStencilState(CompareOp.ALWAYS_PASS, true))
				.build();

		RenderSystem.getDevice().precompilePipeline(pipeline, shaderSource);

		return pipeline;
	}

	private static String withVersion(String source) {
		return "#version " + GlCompat.MAX_GLSL_VERSION.version + "\n" + source;
	}

	private static String readResource(net.minecraft.server.packs.resources.ResourceManager manager, Identifier id) {
		Resource resource = manager.getResource(id).orElseThrow(() -> new IllegalStateException("Missing resource: " + id));
		try (Reader reader = resource.openAsReader()) {
			var builder = new StringBuilder();
			char[] buf = new char[4096];
			int n;
			while ((n = reader.read(buf)) != -1) {
				builder.append(buf, 0, n);
			}
			return builder.toString();
		} catch (IOException e) {
			throw new IllegalStateException("Failed to read resource: " + id, e);
		}
	}

	private static String expandImports(net.minecraft.server.packs.resources.ResourceManager manager, Identifier id) {
		String source = readResource(manager, id);
		var preprocessor = new FlywheelGlslPreprocessor(manager);
		return String.join("\n", preprocessor.process(source));
	}
}
