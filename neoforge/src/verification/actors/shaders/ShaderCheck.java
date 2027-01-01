package dev.engine_room.flywheel.actorcheck;

import dev.engine_room.flywheel.api.backend.Backend;
import dev.engine_room.flywheel.api.backend.BackendManager;
import dev.engine_room.flywheel.lib.util.ShadersModHelper;
import net.irisshaders.iris.api.v0.IrisApi;

/** Compiled only for shader fixtures. The unmodified host baseline can launch without Flywheel. */
final class ShaderCheck implements ActorViewer.Shaders {
	@Override
	public boolean shadow() {
		return ShadersModHelper.isRenderingShadowPass();
	}

	@Override
	public String current() {
		String backend = Backend.REGISTRY.getIdOrThrow(BackendManager.currentBackend()).toString();
		return ShadersModHelper.isShaderPackInUse() ? backend : "shaders-disabled/" + backend;
	}

	@Override
	public void toggle(boolean enabled) {
		IrisApi.getInstance().getConfig().setShadersEnabledAndApply(enabled);
		Control.check(ShadersModHelper.isShaderPackInUse() == enabled, "Iris ignored the shader toggle");
	}
}
