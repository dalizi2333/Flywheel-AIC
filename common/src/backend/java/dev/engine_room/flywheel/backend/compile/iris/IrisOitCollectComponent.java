package dev.engine_room.flywheel.backend.compile.iris;

import java.util.Collection;
import java.util.List;

import dev.engine_room.flywheel.backend.glsl.SourceComponent;

/**
 * OIT_EMBED_FIX_PLAN F3：嵌入点 OIT 系数收集阶段后置钩子（对齐 Colorwheel
 * {@code OitCollectCoeffsComponent} + {@code OitCoefficientsOutputComponent}）。
 * <p>
 * 生成 {@code _FLW_COLLECT_COEFFS} 变体的 fragment 输出（每秩每层一个
 * {@code _flw_coeffs{i}{d}}，显式 {@code layout(location=N)}，对应 coeffsFbo 的
 * ATTACHMENT0..）与 {@code _clrwl_post_shader()}，按 rank 收集小波系数写入输出。
 * <p>
 * 透射率的 alpha 权威来源为 {@code flw_vertexColor.a}（OIT 材质语义 = 实例色 alpha，
 * 方案 A，2026-08-12 验收）：**不读 pack 输出 alpha**——mellow 的 clrwl_gbuffers 只乘
 * rgb 丢 vertexColor.a，读 pack alpha 会恒 1 导致全不透明。对 Bliss 等正确复现
 * vertexColor.a 的 pack（不透明纹理 OIT 内容），两者等效。
 * <p>
 * {@code linear_depth}/{@code tented_blue_noise}/{@code add_transmittance} 由编译链注入的
 * {@code iris/wavelet.glsl} 提供；{@code _flw_depthRange}/{@code _flw_blueNoise} 采样器
 * 亦由其声明。
 */
public class IrisOitCollectComponent implements SourceComponent {
	private final IrisOitInfo info;

	/**
	 * @param info pack 声明的 OIT 配置（ranks/drawBuffers/overrides）
	 */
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

		sb.append("void _clrwl_post_shader() {\n");
		sb.append("    float linearDepth = linear_depth();\n");
		sb.append("    vec2 depthRange = texelFetch(_flw_depthRange, ivec2(gl_FragCoord.xy), 0).rg;\n");
		sb.append("    float delta = depthRange.x + depthRange.y;\n");
		sb.append("    float flw_depth = (linearDepth + depthRange.x) / delta;\n");
		sb.append("    float depth_adjustment = tented_blue_noise(flw_depth) * _flw_oitNoise;\n");
		// 透射率/深度调整对所有秩统一（alpha 权威 = flw_vertexColor.a）
		sb.append("    float transmittance = 1.0 - flw_vertexColor.a;\n");
		sb.append("    float adjusted_depth = flw_depth;\n");
		// Don't do the depth adjustment if this fragment is opaque.
		sb.append("    if (transmittance > 1e-5) { adjusted_depth -= depth_adjustment; }\n");

		for (int i = 0; i < ranks.length; i++) {
			String result = "clrwl_coeffs" + i;
			int depth = (1 << (ranks[i] + 1)) / 4;

			sb.append("    vec4[4] ").append(result).append(";\n");
			for (int d = 0; d < 4; d++) {
				sb.append("    ").append(result).append("[").append(d).append("] = vec4(0.);\n");
			}
			sb.append("    add_transmittance(").append(result).append(", transmittance, adjusted_depth, ").append(ranks[i]).append(");\n");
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
