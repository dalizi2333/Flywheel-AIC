package dev.engine_room.flywheel.impl.compat.iris.mixin;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.engine_room.flywheel.backend.iris.EmbedProgram;
import dev.engine_room.flywheel.impl.compat.iris.accessor.ProgramSetAccessor;
import net.irisshaders.iris.shaderpack.ShaderPack;
import net.irisshaders.iris.shaderpack.include.AbsolutePackPath;
import net.irisshaders.iris.shaderpack.loading.ProgramId;
import net.irisshaders.iris.shaderpack.programs.ProgramSet;
import net.irisshaders.iris.shaderpack.programs.ProgramSource;
import net.irisshaders.iris.shaderpack.properties.ShaderProperties;

/**
 * PLAN_IRIS_EMBEDDING.md S2：注入 Iris {@code ProgramSet} 构造，加载 shaderpack 的
 * 嵌入点 program 源（clrwl_*）。
 * <p>
 * pack 提供 clrwl_gbuffers → 加载全部 clrwl program（原生嵌入模式）；否则进入
 * fallback 模式，按 {@link EmbedProgram#fallbackProgram()} 链加载 Iris 标准 program。
 */
@Mixin(ProgramSet.class)
public abstract class ProgramSetMixin implements ProgramSetAccessor {
	@Shadow
	public abstract Optional<ProgramSource> get(ProgramId programId);

	@Shadow
	private static ProgramSource readProgramSource(AbsolutePackPath directory, Function<AbsolutePackPath, String> sourceProvider, String program, ProgramSet programSet, ShaderProperties properties, boolean readTesselation) {
		throw new AssertionError();
	}

	@Unique
	private final Map<EmbedProgram, ProgramSource> flywheel$programSrcs = new HashMap<>();

	@Unique
	private boolean flywheel$isFallbackMode = false;

	@Inject(method = "<init>(Lnet/irisshaders/iris/shaderpack/include/AbsolutePackPath;Ljava/util/function/Function;Lnet/irisshaders/iris/shaderpack/properties/ShaderProperties;Lnet/irisshaders/iris/shaderpack/ShaderPack;)V",
			at = @At("RETURN"))
	private void flywheel$injectInit(AbsolutePackPath directory, Function<AbsolutePackPath, String> sourceProvider, ShaderProperties shaderProperties, ShaderPack pack, CallbackInfo ci) {
		var clrwlGbuffers = readProgramSource(directory, sourceProvider, EmbedProgram.GBUFFERS.programName(), (ProgramSet) (Object) this, shaderProperties, false)
				.requireValid();

		if (clrwlGbuffers.isPresent()) {
			flywheel$programSrcs.put(EmbedProgram.GBUFFERS, clrwlGbuffers.get());

			for (var program : EmbedProgram.values()) {
				if (program == EmbedProgram.GBUFFERS) {
					continue;
				}

				readProgramSource(directory, sourceProvider, program.programName(), (ProgramSet) (Object) this, shaderProperties, false)
						.requireValid()
						.ifPresent(programSource -> flywheel$programSrcs.put(program, programSource));
			}
		} else {
			flywheel$isFallbackMode = true;

			for (var program : EmbedProgram.values()) {
				flywheel$getFallbackProgramSrc(program.fallbackProgram())
						.ifPresent(programSource -> flywheel$programSrcs.put(program, programSource));
			}
		}
	}

	@Unique
	private Optional<ProgramSource> flywheel$getFallbackProgramSrc(@Nullable ProgramId programId) {
		if (programId == null) {
			return Optional.empty();
		}

		var src = get(programId);

		if (src.isPresent()) {
			return src;
		} else {
			return flywheel$getFallbackProgramSrc(programId.getFallback().orElse(null));
		}
	}

	@Override
	public Optional<EmbedProgram> flywheel$getRealClrwlProgram(EmbedProgram programId) {
		EmbedProgram cur = programId;

		while (cur != null) {
			if (flywheel$programSrcs.containsKey(cur)) {
				return Optional.of(cur);
			}

			cur = cur.base();
		}

		return Optional.empty();
	}

	@Override
	public Optional<ProgramId> flywheel$getRealFallbackProgram(EmbedProgram programId) {
		var clrwlCur = programId;

		while (clrwlCur != null && clrwlCur.fallbackProgram() == null) {
			clrwlCur = clrwlCur.base();
		}

		if (clrwlCur == null) {
			return Optional.empty();
		}

		var cur = Optional.of(clrwlCur.fallbackProgram());

		while (cur.isPresent()) {
			if (get(cur.get()).isPresent()) {
				return cur;
			}

			cur = cur.get().getFallback();
		}

		return Optional.empty();
	}

	@Override
	public Optional<ProgramSource> flywheel$getClrwlProgramSource(EmbedProgram programId) {
		EmbedProgram cur = programId;

		while (cur != null) {
			var nullableSrc = flywheel$programSrcs.get(cur);

			if (nullableSrc != null) {
				return Optional.of(nullableSrc);
			}

			cur = cur.base();
		}

		return Optional.empty();
	}

	@Override
	public boolean flywheel$isFallbackMode() {
		return flywheel$isFallbackMode;
	}
}
