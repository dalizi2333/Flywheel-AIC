package dev.engine_room.flywheel.impl.compat.iris.accessor;

import net.irisshaders.iris.gl.framebuffer.GlFramebuffer;

/**
 * ShadowRenderTargetsMixin 注入到 Iris {@code ShadowRenderTargets} 的嵌入点访问接口
 * （P2：销毁 Flywheel 创建的 shadow framebuffer，同步从 owned 列表移除）。
 */
public interface ShadowRenderTargetsAccessor {
	void flywheel$destroyFramebuffer(GlFramebuffer framebuffer);
}
