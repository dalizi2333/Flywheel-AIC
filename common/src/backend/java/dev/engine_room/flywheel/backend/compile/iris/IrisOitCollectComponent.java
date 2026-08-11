package dev.engine_room.flywheel.backend.compile.iris;

import java.util.Collection;
import java.util.List;
import java.util.Map;

import dev.engine_room.flywheel.backend.glsl.SourceComponent;

/**
 * OIT_EMBED_FIX_PLAN F3：嵌入点 OIT 系数收集阶段后置钩子（对齐 Colorwheel
 * {@code OitCollectCoeffsComponent} + {@code OitCoefficientsOutputComponent}）。
 * <p>
 * 生成 {@code _FLW_COLLECT_COEFFS} 变体的 fragment 输出（每秩每层一个
 * {@code _flw_coeffs{i}{d}}，显式 {@code layout(location=N)}，对应 coeffsFbo 的
 * ATTACHMENT0..）与 {@code _clrwl_post_shader()}——读取 pack 输出的 alpha 作为
 * 透射率（pack out 已由 patcher 降级为普通全局），按 rank 收集小波系数写入输出。
 * <p>
 * {@code linear_depth}/{@code tented_blue_noise}/{@code add_transmittance} 由编译链注入的
 * {@code iris/wavelet.glsl} 提供；{@code _flw_depthRange}/{@code _flw_blueNoise} 采样器
 * 亦由其声明。
 */
public class IrisOitCollectComponent implements SourceComponent {
	private final IrisOitInfo info;
	private final Map<Integer, String> packOutputs;

	/**
	 * @param info        pack 声明的 OIT 配置（ranks/drawBuffers/overrides）
	 * @param packOutputs pack fragment 输出表（location→变量名；Iris 约定 location==drawBuffers 下标）
	 */
	public IrisOitCollectComponent(IrisOitInfo info, Map<Integer, String> packOutputs) {
		this.info = info;
		this.packOutputs = packOutputs;
	}

	@Override
	public Collection<? extends SourceComponent> included() {
		return List.of();
	}

	@Override
	public String source() {
		var sb = new StringBuilder();
		int[] ranks = info.ranks();

		// 系数输出声明（每秩每层一个 vec4，显式 location 对应 coeffsFbo ATTACHMENT0..）
		int coeffLocation = 0;
		for (int i = 0; i < ranks.length; i++) {
			int depth = (1 << (ranks[i] + 1)) / 4;
			for (int d = 0; d < depth; d++) {
				sb.append("layout(location = ")
						.append(coeffLocation++)
						.append(") out vec4 _flw_coeffs")
						.append(i)
						.append(d)
						.append(";\n");
			}
		}
		sb.append("\n");

		// 每秩读取的 pack 输出：coefficientId → 首个带该系数的 drawBuffer 下标 → pack 输出变量名
		sb.append("void _clrwl_post_shader() {\n");
		sb.append("    float linearDepth = linear_depth();\n");
		sb.append("    vec2 depthRange = texelFetch(_flw_depthRange, ivec2(gl_FragCoord.xy), 0).rg;\n");
		sb.append("    float delta = depthRange.x + depthRange.y;\n");
		sb.append("    float flw_depth = (linearDepth + depthRange.x) / delta;\n");
		sb.append("    float depth_adjustment = tented_blue_noise(flw_depth) * _flw_oitNoise;\n");

		int[] drawBuffers = info.drawBuffers();
		for (int i = 0; i < ranks.length; i++) {
			String outName = packOutputForCoefficient(i, drawBuffers);
			String transmittance = "transmittance" + i;
			String adjustedDepth = "adjusted_depth" + i;
			String result = "clrwl_coeffs" + i;
			int depth = (1 << (ranks[i] + 1)) / 4;

			sb.append("    float ").append(transmittance).append(" = 1.0 - ").append(outName).append(".a;\n");
			sb.append("    float ").append(adjustedDepth).append(" = flw_depth;\n");
			// Don't do the depth adjustment if this fragment is opaque.
			sb.append("    if (").append(transmittance).append(" > 1e-5) { ").append(adjustedDepth).append(" -= depth_adjustment; }\n");
			sb.append("    vec4[4] ").append(result).append(";\n");
			for (int d = 0; d < 4; d++) {
				sb.append("    ").append(result).append("[").append(d).append("] = vec4(0.);\n");
			}
			sb.append("    add_transmittance(").append(result).append(", ").append(transmittance).append(", ").append(adjustedDepth).append(", ").append(ranks[i]).append(");\n");
			for (int d = 0; d < depth; d++) {
				sb.append("    _flw_coeffs").append(i).append(d).append(" = ").append(result).append("[").append(d).append("];\n");
			}
		}
		sb.append("}\n");

		return sb.toString();
	}

	/**
	 * 取系数 {@code coefficientId} 应读取的 pack 输出变量名：找 drawBuffers 中首个
	 * override 指向该系数的下标，再映射到 pack 输出表（location==下标）。
	 */
	private String packOutputForCoefficient(int coefficientId, int[] drawBuffers) {
		for (int i = 0; i < drawBuffers.length; i++) {
			var override = info.overrideFor(drawBuffers[i]);
			if (!override.isFrontmost() && override.coefficientId() == coefficientId) {
				String name = packOutputs.get(i);
				if (name == null) {
					throw new IllegalArgumentException("pack fragment 缺少 location " + i + " 的输出（OIT 系数 " + coefficientId + " 需要）");
				}
				return name;
			}
		}
		// 无 override 显式指向该系数：回退 drawBuffers 下标 0 的输出（单 drawBuffer pack 的
		// 常规情形，mellow [0] 即此——其唯一输出同时是系数来源）
		String name = packOutputs.get(0);
		if (name == null) {
			throw new IllegalArgumentException("pack fragment 缺少 location 0 的输出（OIT 系数 " + coefficientId + " 需要）");
		}
		return name;
	}

	@Override
	public String name() {
		return "flywheel:iris_oit_collect";
	}
}
