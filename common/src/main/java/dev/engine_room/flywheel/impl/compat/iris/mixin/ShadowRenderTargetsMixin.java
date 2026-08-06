package dev.engine_room.flywheel.impl.compat.iris.mixin;

import java.util.List;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import dev.engine_room.flywheel.impl.compat.iris.accessor.ShadowRenderTargetsAccessor;
import net.irisshaders.iris.gl.framebuffer.GlFramebuffer;
import net.irisshaders.iris.shadows.ShadowRenderTargets;

/**
 * PLAN_IRIS_EMBEDDING.md P2：注入 Iris {@code ShadowRenderTargets}——销毁 Flywheel
 * 创建的 shadow framebuffer（Iris 的 destroy 只清 owned，不释放第三方创建的实例；
 * 必须同步移除 owned 引用防 Iris 侧重复销毁）。
 */
@Mixin(ShadowRenderTargets.class)
public class ShadowRenderTargetsMixin implements ShadowRenderTargetsAccessor {
	@Shadow
	@Final
	private List<GlFramebuffer> ownedFramebuffers;

	@Override
	public void flywheel$destroyFramebuffer(GlFramebuffer framebuffer) {
		framebuffer.destroy();
		this.ownedFramebuffers.remove(framebuffer);
	}
}
