package dev.engine_room.flywheel.impl.compat.iris.accessor;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import dev.engine_room.flywheel.impl.compat.iris.ShaderType;
import net.irisshaders.iris.gl.blending.BlendModeOverride;
import net.irisshaders.iris.shaderpack.properties.ShaderProperties;

/**
 * ProgramSourceMixin 注入到 Iris {@code ProgramSource} 的嵌入点访问接口。
 */
public interface ProgramSourceAccessor {
	ShaderProperties flywheel$getShaderProperties();

	BlendModeOverride flywheel$getBlendModeOverride();

	Optional<Integer> flywheel$getShaderVersion(ShaderType type);

	Map<ShaderType, List<String>> flywheel$getShaderExtensions();
}
