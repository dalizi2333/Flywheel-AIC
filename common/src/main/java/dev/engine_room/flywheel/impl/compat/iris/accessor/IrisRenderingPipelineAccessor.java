package dev.engine_room.flywheel.impl.compat.iris.accessor;

import net.irisshaders.iris.gl.framebuffer.GlFramebuffer;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.shaderpack.ShaderPack;
import net.irisshaders.iris.shaderpack.programs.ProgramSource;
import net.irisshaders.iris.targets.RenderTargets;

/**
 * IrisRenderingPipelineMixin 注入到 Iris {@code IrisRenderingPipeline} 的嵌入点访问接口。
 */
public interface IrisRenderingPipelineAccessor {
	GlFramebuffer flywheel$createSolidGbuffersFramebuffer(ProgramSource sources);

	GlFramebuffer flywheel$createTranslucentGbuffersFramebuffer(ProgramSource sources);

	RenderTargets flywheel$getGbuffersRenderTargets();

	boolean flywheel$consumeFramebufferChanged();

	void flywheel$destroyGbuffersFramebuffer(GlFramebuffer framebuffer);

	/**
	 * pipeline 所属 shaderpack（P2：shadow 门控判定入口）。
	 */
	ShaderPack flywheel$getPack();

	/**
	 * 创建写入 Iris shadow render targets 的 framebuffer（P2 shadow pass）。
	 */
	GlFramebuffer flywheel$createShadowFramebuffer(ProgramSource sources);

	void flywheel$destroyShadowFramebuffer(GlFramebuffer framebuffer);
}
