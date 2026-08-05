package dev.engine_room.flywheel.impl.compat.iris.mixin;

import com.google.common.collect.ImmutableList;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;

import dev.engine_room.flywheel.backend.iris.EmbedProgram;
import net.irisshaders.iris.shaderpack.include.ShaderPackSourceNames;

/**
 * PLAN_IRIS_EMBEDDING.md S2：把 clrwl_* 文件名加入 Iris 的文件名白名单
 * （Iris 按文件名识别可能存在的 program，缺名单则不会尝试加载 clrwl 源）。
 */
@Mixin(ShaderPackSourceNames.class)
public abstract class ShaderPackSourceNamesMixin {
	@Invoker
	private static void callAddStarts(ImmutableList.Builder<String> potentialFileNames, String baseName) {
	}

	@Inject(method = "findPotentialStarts",
			at = @At(value = "INVOKE", target = "com/google/common/collect/ImmutableList$Builder.build ()Lcom/google/common/collect/ImmutableList;"),
			locals = LocalCapture.CAPTURE_FAILHARD,
			remap = false)
	private static void flywheel$injectPotentialStarts(CallbackInfoReturnable<ImmutableList<String>> cir, ImmutableList.Builder<String> builder) {
		for (var program : EmbedProgram.values()) {
			callAddStarts(builder, program.programName());
		}
	}
}
