package dev.engine_room.flywheel.impl.compat.iris.accessor;

import java.util.Optional;

import dev.engine_room.flywheel.backend.iris.EmbedProgram;
import net.irisshaders.iris.shaderpack.loading.ProgramId;
import net.irisshaders.iris.shaderpack.programs.ProgramSource;

/**
 * ProgramSetMixin 注入到 Iris {@code ProgramSet} 的嵌入点访问接口。
 */
public interface ProgramSetAccessor {
	Optional<EmbedProgram> flywheel$getRealClrwlProgram(EmbedProgram programId);

	Optional<ProgramId> flywheel$getRealFallbackProgram(EmbedProgram programId);

	Optional<ProgramSource> flywheel$getClrwlProgramSource(EmbedProgram programId);

	boolean flywheel$isFallbackMode();
}
