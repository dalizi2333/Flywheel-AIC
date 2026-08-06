package dev.engine_room.flywheel.backend.compile.iris;

import java.util.Collection;
import java.util.List;

import dev.engine_room.flywheel.backend.glsl.SourceComponent;

/**
 * PLAN_IRIS_EMBEDDING.md S4：patched 后的 pack 着色器源组件（无 include）。
 */
public record IrisShaderComponent(String name, String source) implements SourceComponent {
	@Override
	public Collection<? extends SourceComponent> included() {
		return List.of();
	}
}
