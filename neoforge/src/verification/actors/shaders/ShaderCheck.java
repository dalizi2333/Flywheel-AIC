package dev.engine_room.flywheel.actorcheck;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import dev.engine_room.flywheel.api.backend.Backend;
import dev.engine_room.flywheel.api.backend.BackendManager;
import dev.engine_room.flywheel.lib.util.ShadersModHelper;

/** Compiled only for shader fixtures. The unmodified host baseline can launch without Flywheel. */
final class ShaderCheck implements Supplier<String>, BooleanSupplier {
	@Override
	public boolean getAsBoolean() {
		return ShadersModHelper.isRenderingShadowPass();
	}

	@Override
	public String get() {
		return ShadersModHelper.isShaderPackInUse()
				? Backend.REGISTRY.getIdOrThrow(BackendManager.currentBackend()).toString()
				: "shaders-disabled";
	}
}
