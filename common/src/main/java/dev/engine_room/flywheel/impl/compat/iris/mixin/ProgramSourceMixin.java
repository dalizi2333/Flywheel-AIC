package dev.engine_room.flywheel.impl.compat.iris.mixin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.engine_room.flywheel.impl.compat.iris.ShaderType;
import dev.engine_room.flywheel.impl.compat.iris.accessor.ProgramSourceAccessor;
import net.irisshaders.iris.gl.blending.BlendModeOverride;
import net.irisshaders.iris.shaderpack.programs.ProgramSet;
import net.irisshaders.iris.shaderpack.programs.ProgramSource;
import net.irisshaders.iris.shaderpack.properties.ShaderProperties;

/**
 * PLAN_IRIS_EMBEDDING.md S2：注入 Iris {@code ProgramSource} 构造，缓存 #version /
 * #extension / ShaderProperties / BlendModeOverride（S4 编译管线消费）。
 */
@Mixin(ProgramSource.class)
public class ProgramSourceMixin implements ProgramSourceAccessor {
	private static final Pattern VERSION_PATTERN = Pattern.compile("^.*#version\\h+(\\d+)\\V*", Pattern.DOTALL);

	@Unique
	private ShaderProperties flywheel$shaderProperties;

	@Unique
	private BlendModeOverride flywheel$blendMode;

	@Unique
	private Map<ShaderType, Integer> flywheel$shaderVersions;

	@Unique
	private Map<ShaderType, List<String>> flywheel$shaderExtensions;

	@Inject(method = "<init>(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Lnet/irisshaders/iris/shaderpack/programs/ProgramSet;Lnet/irisshaders/iris/shaderpack/properties/ShaderProperties;Lnet/irisshaders/iris/gl/blending/BlendModeOverride;)V",
			at = @At("TAIL"))
	private void flywheel$injectInit(String name, String vertex, String geometry, String tess, String tessEval, String fragment, ProgramSet programs, ShaderProperties properties, BlendModeOverride blendModeOverride, CallbackInfo ci) {
		flywheel$shaderVersions = new HashMap<>();
		flywheel$parseShaderVersion(vertex).ifPresent(v -> flywheel$shaderVersions.put(ShaderType.VERTEX, v));
		flywheel$parseShaderVersion(geometry).ifPresent(v -> flywheel$shaderVersions.put(ShaderType.GEOMETRY, v));
		flywheel$parseShaderVersion(fragment).ifPresent(v -> flywheel$shaderVersions.put(ShaderType.FRAGMENT, v));

		flywheel$shaderExtensions = Map.of(
				ShaderType.VERTEX, flywheel$parseShaderExtensions(vertex),
				ShaderType.GEOMETRY, flywheel$parseShaderExtensions(geometry),
				ShaderType.FRAGMENT, flywheel$parseShaderExtensions(fragment)
		);
		flywheel$shaderProperties = properties;
		flywheel$blendMode = blendModeOverride;
	}

	@Override
	public ShaderProperties flywheel$getShaderProperties() {
		return flywheel$shaderProperties;
	}

	@Override
	public BlendModeOverride flywheel$getBlendModeOverride() {
		return flywheel$blendMode;
	}

	@Override
	public Optional<Integer> flywheel$getShaderVersion(ShaderType type) {
		return Optional.ofNullable(flywheel$shaderVersions.get(type));
	}

	@Override
	public Map<ShaderType, List<String>> flywheel$getShaderExtensions() {
		return flywheel$shaderExtensions;
	}

	@Unique
	private Optional<Integer> flywheel$parseShaderVersion(String str) {
		if (str == null) {
			return Optional.empty();
		}

		var matcher = VERSION_PATTERN.matcher(str);

		if (matcher.matches()) {
			return Optional.of(Integer.parseInt(matcher.group(1)));
		}

		return Optional.empty();
	}

	@Unique
	private List<String> flywheel$parseShaderExtensions(String str) {
		List<String> res = new ArrayList<>();

		if (str == null) {
			return res;
		}

		str.lines().forEach(line -> {
			line = line.trim();

			if (line.startsWith("#extension ") && line.contains(":")) {
				var name = line.substring(11).split(":")[0].trim();
				res.add(name);
			}
		});

		return res;
	}
}
