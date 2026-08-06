package dev.engine_room.flywheel.impl.compat.iris.accessor;

import net.irisshaders.iris.shadows.ShadowRenderTargets;

/**
 * ShadowRendererMixin 注入到 Iris {@code ShadowRenderer} 的嵌入点访问接口
 * （P2：shadow framebuffer 创建所需的 targets）。
 */
public interface ShadowRendererAccessor {
	ShadowRenderTargets getTargets();
}
