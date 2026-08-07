package dev.engine_room.flywheel.backend.compile.iris;

import java.util.Collection;
import java.util.List;

import dev.engine_room.flywheel.backend.glsl.SourceComponent;

/**
 * PLAN_IRIS_EMBEDDING.md P3：嵌入点 OIT 系数收集阶段生成器（Colorwheel 式按 ranks 参数化）。
 * <p>
 * 生成 {@code _FLW_COLLECT_COEFFS} 变体所需的 fragment 输出（每秩每层一个
 * {@code _flw_coeffs{i}{d}}）与收集函数 {@code _flw_oit_collect(vec4 color)}——
 * 由 {@code iris/common.frag} 的 main 调用。AIC 版固定 rank=3 单秩 4-out，
 * 本组件按 pack 声明动态展开（Bliss 双秩 → 8-out）。
 */
public class IrisOitCollectComponent implements SourceComponent {
	private final IrisOitInfo info;

	public IrisOitCollectComponent(IrisOitInfo info) {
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

		// 系数输出声明（每秩每层一个 vec4）
		for (int i = 0; i < ranks.length; i++) {
			int depth = (1 << (ranks[i] + 1)) / 4;
			for (int d = 0; d < depth; d++) {
				sb.append("out vec4 _flw_coeffs").append(i).append(d).append(";\n");
			}
		}
		sb.append("\n");

		sb.append("void _flw_oit_collect(vec4 color) {\n");
		sb.append("    float linearDepth = linear_depth();\n");
		sb.append("    vec2 depthRange = texelFetch(_flw_depthRange, ivec2(gl_FragCoord.xy), 0).rg;\n");
		sb.append("    float delta = depthRange.x + depthRange.y;\n");
		sb.append("    float our_depth = (linearDepth + depthRange.x) / delta;\n");
		sb.append("    float depth_adjustment = tented_blue_noise(our_depth) * _flw_oitNoise;\n");
		sb.append("    float our_transmittance = 1. - color.a;\n");
		sb.append("    // Don't do the depth adjustment if this fragment is opaque.\n");
		sb.append("    if (our_transmittance > 1e-5) {\n");
		sb.append("        our_depth -= depth_adjustment;\n");
		sb.append("    }\n");

		for (int i = 0; i < ranks.length; i++) {
			int rank = ranks[i];
			int depth = (1 << (rank + 1)) / 4;
			String result = "result" + i;

			sb.append("    vec4[4] ").append(result).append(";\n");
			for (int d = 0; d < 4; d++) {
				sb.append("    ").append(result).append("[").append(d).append("] = vec4(0.);\n");
			}
			sb.append("    add_transmittance(").append(result).append(", our_transmittance, our_depth, ").append(rank).append(");\n");
			for (int d = 0; d < depth; d++) {
				sb.append("    _flw_coeffs").append(i).append(d).append(" = ").append(result).append("[").append(d).append("];\n");
			}
		}
		sb.append("}\n");

		return sb.toString();
	}

	@Override
	public String name() {
		return "flywheel:iris_oit_collect";
	}
}
