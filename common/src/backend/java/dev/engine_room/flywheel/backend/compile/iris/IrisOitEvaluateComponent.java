package dev.engine_room.flywheel.backend.compile.iris;

import java.util.Collection;
import java.util.List;

import dev.engine_room.flywheel.backend.engine.iris.IrisOitAccumulateOverride;
import dev.engine_room.flywheel.backend.glsl.SourceComponent;

/**
 * PLAN_IRIS_EMBEDDING.md P3：嵌入点 OIT 评估/累积阶段生成器（Colorwheel 式按
 * drawBuffers × overrides 参数化）。
 * <p>
 * 生成 {@code _FLW_EVALUATE} 变体所需的系数采样器（每秩 {@code _flw_coefficients{i}}
 * sampler2DArray）、accumulate 输出（每 drawBuffer {@code _flw_accumulate{db}}）
 * 与评估函数 {@code _flw_oit_evaluate(vec4 color)}。带 coefficientId 的 drawBuffer
 * 走系数评估（signal_corrected_transmittance），frontmost 走
 * frontmost_transmittance_from_depth（Bliss 的 colortex11/14）。
 */
public class IrisOitEvaluateComponent implements SourceComponent {
	private final IrisOitInfo info;

	public IrisOitEvaluateComponent(IrisOitInfo info) {
		this.info = info;
	}

	@Override
	public Collection<? extends SourceComponent> included() {
		return List.of();
	}

	@Override
	public String source() {
		var sb = new StringBuilder();
		int[] ranks = info.ranks();

		// 系数采样器声明（每秩一张 2D_ARRAY）
		for (int i = 0; i < ranks.length; i++) {
			sb.append("uniform sampler2DArray _flw_coefficients").append(i).append(";\n");
		}

		// accumulate 输出声明（每 drawBuffer 一个）
		for (int drawBuffer : info.drawBuffers()) {
			sb.append("out vec4 _flw_accumulate").append(drawBuffer).append(";\n");
		}
		sb.append("\n");

		sb.append("void _flw_oit_evaluate(vec4 color) {\n");
		sb.append("    float linearDepth = linear_depth();\n");
		sb.append("    vec2 depthRange = texelFetch(_flw_depthRange, ivec2(gl_FragCoord.xy), 0).rg;\n");
		sb.append("    float delta = depthRange.x + depthRange.y;\n");
		sb.append("    float flw_depth = (linearDepth + depthRange.x) / delta;\n");
		sb.append("    float depth_adjustment = tented_blue_noise(flw_depth) * _flw_oitNoise;\n");
		sb.append("    float depth_transmittance = frontmost_transmittance_from_depth(linearDepth, depthRange);\n");

		for (int drawBuffer : info.drawBuffers()) {
			IrisOitAccumulateOverride override = info.overrideFor(drawBuffer);
			String out = "_flw_accumulate" + drawBuffer;

			if (override.isFrontmost()) {
				// frontmost：颜色直接按深度透射率缩放（Bliss colortex11/14，RGBA16）
				sb.append("    ").append(out).append(" = color * depth_transmittance;\n");
			} else {
				int coeffId = override.coefficientId();
				int rank = ranks[coeffId];

				sb.append("    {\n");
				sb.append("        float transmittance = 1. - color.a;\n");
				sb.append("        float depth = flw_depth;\n");
				sb.append("        // Don't do the depth adjustment if this fragment is opaque.\n");
				sb.append("        if (transmittance > 1e-5) {\n");
				sb.append("            depth -= depth_adjustment;\n");
				sb.append("        }\n");
				sb.append("        float corrected = signal_corrected_transmittance(depth, transmittance, _flw_coefficients").append(coeffId).append(", ").append(rank).append(");\n");
				sb.append("        ").append(out).append(" = vec4(color.rgb * color.a, color.a) * corrected;\n");
				sb.append("    }\n");
			}
		}
		sb.append("}\n");

		return sb.toString();
	}

	@Override
	public String name() {
		return "flywheel:iris_oit_evaluate";
	}
}
