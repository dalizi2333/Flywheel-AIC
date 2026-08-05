package dev.engine_room.flywheel.impl.compat.iris.accessor;

import dev.engine_room.flywheel.impl.compat.iris.IrisShaderProperties;

/**
 * ShaderPackMixin 注入到 Iris {@code ShaderPack} 的嵌入点访问接口。
 */
public interface ShaderPackAccessor {
	IrisShaderProperties flywheel$getProperties();
}
