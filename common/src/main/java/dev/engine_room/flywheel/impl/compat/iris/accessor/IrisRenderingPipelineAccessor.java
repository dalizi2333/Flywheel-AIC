package dev.engine_room.flywheel.impl.compat.iris.accessor;

import net.irisshaders.iris.gl.framebuffer.GlFramebuffer;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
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
}
