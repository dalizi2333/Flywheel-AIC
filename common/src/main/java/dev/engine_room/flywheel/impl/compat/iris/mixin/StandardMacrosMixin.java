package dev.engine_room.flywheel.impl.compat.iris.mixin;

import java.util.ArrayList;
import java.util.List;

import com.google.common.collect.ImmutableList;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;

import net.irisshaders.iris.gl.shader.StandardMacros;
import net.irisshaders.iris.helpers.StringPair;

/**
 * PLAN_IRIS_EMBEDDING.md S2：注入嵌入点标准宏。
 * <p>
 * {@code HAS_COLORWHEEL} 是 shaderpack 嵌入点代码的门控宏（mellow/Steadfast 的
 * clrwl_* 代码依赖），必须与 Colorwheel 契约同名。契约语义：表示 Flywheel 装着
 * 且支持嵌入点，**不代表当前帧实际走嵌入后端**（是否走由后端选择/材质路径决定）。
 * {@code HAS_FLYWHEEL_EMBED} 为 Flywheel-AIC 专属宏，供 S4 编译管线区分。
 * <p>
 * 锚点是 CONSTANT 字符串 + LocalCapture（非结构性），Iris 版本迭代可能漂移——
 * require=0 + CAPTURE_FAILSOFT：失效时仅丢失嵌入点宏（pack clrwl 代码被
 * {@code #ifdef} 跳过 → 嵌入点程序编译失败 → 负缓存降级），不阻断启动。
 */
@Mixin(StandardMacros.class)
public abstract class StandardMacrosMixin {
	@Shadow
	private static void define(List<StringPair> defines, String key) {
		throw new AssertionError();
	}

	@Shadow
	private static void define(List<StringPair> defines, String key, String value) {
		throw new AssertionError();
	}

	@Inject(method = "createStandardEnvironmentDefines()Lcom/google/common/collect/ImmutableList;",
			at = @At(value = "CONSTANT", args = "stringValue=IS_IRIS"),
			locals = LocalCapture.CAPTURE_FAILSOFT,
			require = 0,
			remap = false)
	private static void flywheel$injectEmbedDefines(CallbackInfoReturnable<ImmutableList<StringPair>> cir, ArrayList<StringPair> standardDefines) {
		define(standardDefines, "HAS_COLORWHEEL");
		define(standardDefines, "HAS_FLYWHEEL_EMBED");
	}
}
