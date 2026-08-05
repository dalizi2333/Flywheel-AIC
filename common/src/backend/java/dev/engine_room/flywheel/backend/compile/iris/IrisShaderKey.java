package dev.engine_room.flywheel.backend.compile.iris;

import dev.engine_room.flywheel.api.instance.InstanceType;
import dev.engine_room.flywheel.api.material.Material;
import dev.engine_room.flywheel.backend.compile.ContextShader;
import dev.engine_room.flywheel.backend.iris.EmbedProgram;

/**
 * PLAN_IRIS_EMBEDDING.md S4：嵌入点程序编译 key。
 * <p>
 * 与原生 PipelineProgramKey 的差异：program 维度由 {@link EmbedProgram} 表达
 * （pack 的 clrwl_* 目标），transparency 已折叠进 program（fromTransparency）；
 * 去掉 debug/OIT 维度避免组合膨胀（OIT 变体在 P3 再引入）。
 */
public record IrisShaderKey(EmbedProgram program, InstanceType<?> instanceType, Material material, ContextShader context, boolean isShadow) {
}
