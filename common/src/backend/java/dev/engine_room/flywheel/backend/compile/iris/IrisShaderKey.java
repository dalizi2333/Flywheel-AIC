package dev.engine_room.flywheel.backend.compile.iris;

import org.jetbrains.annotations.Nullable;

import dev.engine_room.flywheel.api.instance.InstanceType;
import dev.engine_room.flywheel.api.material.Material;
import dev.engine_room.flywheel.backend.compile.ContextShader;
import dev.engine_room.flywheel.backend.compile.PipelineCompiler;
import dev.engine_room.flywheel.backend.iris.EmbedProgram;

/**
 * PLAN_IRIS_EMBEDDING.md S4：嵌入点程序编译 key。
 * <p>
 * 与原生 PipelineProgramKey 的差异：program 维度由 {@link EmbedProgram} 表达
 * （pack 的 clrwl_* 目标），transparency 已折叠进 program（fromTransparency）；
 * debug 维度去掉避免组合膨胀。OIT 维度（P3）复用 {@link PipelineCompiler.OitMode}
 * ——非 OFF 时走嵌入点 OIT 变体（_FLW_OIT define，见 IrisProgramCompiler），
 * {@code oitInfo} 携带 ranks/drawBuffers/overrides（Bliss 双秩等按 pack 配置展开）。
 */
public record IrisShaderKey(EmbedProgram program, InstanceType<?> instanceType, Material material, ContextShader context, boolean isShadow, PipelineCompiler.OitMode oit, @Nullable IrisOitInfo oitInfo) {

	public IrisShaderKey {
		if ((oit == PipelineCompiler.OitMode.OFF) != (oitInfo == null)) {
			throw new IllegalArgumentException("oitInfo must be non-null iff oit is not OFF");
		}
	}
}
