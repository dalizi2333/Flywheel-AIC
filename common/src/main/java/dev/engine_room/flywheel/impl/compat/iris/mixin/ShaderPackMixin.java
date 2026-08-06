package dev.engine_room.flywheel.impl.compat.iris.mixin;

import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;

import com.google.common.collect.ImmutableList;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.engine_room.flywheel.impl.compat.iris.IrisShaderProperties;
import dev.engine_room.flywheel.impl.compat.iris.accessor.ShaderPackAccessor;
import net.irisshaders.iris.helpers.StringPair;
import net.irisshaders.iris.shaderpack.ShaderPack;

/**
 * PLAN_IRIS_EMBEDDING.md S2：注入 Iris {@code ShaderPack} 构造，解析嵌入点配置
 * （colorwheel.properties，OIT 契约键）。
 */
@Mixin(ShaderPack.class)
public abstract class ShaderPackMixin implements ShaderPackAccessor {
	@Shadow
	private static Optional<String> loadProperties(Path shaderPath, String name) {
		throw new AssertionError();
	}

	@Unique
	private IrisShaderProperties flywheel$properties;

	@Inject(method = "<init>(Ljava/nio/file/Path;Ljava/util/Map;Lcom/google/common/collect/ImmutableList;Z)V",
			at = @At("RETURN"))
	private void flywheel$injectInit(Path root, Map<String, String> changedConfigs, ImmutableList<StringPair> environmentDefines, boolean isZip, CallbackInfo ci) {
		// colorwheel.properties 解析（P2：ShadowRendererMixin 经 pipeline 的 pack 读取
		// shouldRenderShadow；P3：OIT 契约键消费）
		flywheel$properties = loadProperties(root, "colorwheel.properties")
				.map(IrisShaderProperties::parse)
				.orElseGet(IrisShaderProperties::new);
	}

	@Override
	public IrisShaderProperties flywheel$getProperties() {
		return flywheel$properties;
	}
}
