package dev.engine_room.flywheel.backend.compile.iris;

import java.util.Collection;
import java.util.List;
import java.util.Map;

import dev.engine_room.flywheel.backend.engine.iris.IrisOitAccumulateOverride;
import dev.engine_room.flywheel.backend.glsl.SourceComponent;

/**
 * OIT_EMBED_FIX_PLAN F3：嵌入点 OIT 评估/累积阶段后置钩子（对齐 Colorwheel
 * {@code OitEvaluateComponent}）。
 * <p>
 * {@code _FLW_EVALUATE} 变体不声明自有输出——**pack 的 out 即 accumulate 目标**
 * （patcher 保留为 out，位置 0..drawBuffers.length-1 对应 mainFbo 的 ATTACHMENT1+i）。
 * 生成的 {@code _clrwl_post_shader()} 对每个 pack 输出**原地读改写**：系数秩目标乘
 * {@code signal_corrected_transmittance}（先 rgb *= a 再整体乘透射率），frontmost 目标乘
 * {@code frontmost_transmittance_from_depth}（Bliss colortex11/14）。
 * <p>
 * 系数采样器 {@code _flw_coefficients{i}}（每秩一张 sampler2DArray）由本组件声明；
 * {@code linear_depth}/{@code tented_blue_noise}/{@code signal_corrected_transmittance}/
 * {@code frontmost_transmittance_from_depth} 与 {@code _flw_depthRange}/{@code _flw_blueNoise}
 * 由编译链注入的 {@code iris/wavelet.glsl} 提供。
 */
public class IrisOitEvaluateComponent implements SourceComponent {
	private final IrisOitInfo info;
	private final Map<Integer, String> packOutputs;

	/**
	 * @param info        pack 声明的 OIT 配置（ranks/drawBuffers/overrides）
	 * @param packOutputs pack fragment 输出表（location→变量名；Iris 约定 location==drawBuffers 下标）
	 */
	public IrisOitEvaluateComponent(IrisOitInfo info, Map<Integer, String> packOutputs) {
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

		// 系数采样器声明（每秩一张 2D_ARRAY）
		for (int i = 0; i < ranks.length; i++) {
			sb.append("uniform sampler2DArray _flw_coefficients").append(i).append(";\n");
		}
		sb.append("\n");

		sb.append("void _clrwl_post_shader() {\n");
		sb.append("    float linearDepth = linear_depth();\n");
		sb.append("    vec2 depthRange = texelFetch(_flw_depthRange, ivec2(gl_FragCoord.xy), 0).rg;\n");
		sb.append("    float delta = depthRange.x + depthRange.y;\n");
		sb.append("    float flw_depth = (linearDepth + depthRange.x) / delta;\n");
		sb.append("    float depth_adjustment = tented_blue_noise(flw_depth) * _flw_oitNoise;\n");
		sb.append("    float depth_transmittance = frontmost_transmittance_from_depth(linearDepth, depthRange);\n");

		int[] drawBuffers = info.drawBuffers();
		for (int i = 0; i < drawBuffers.length; i++) {
			int drawBuffer = drawBuffers[i];
			IrisOitAccumulateOverride override = info.overrideFor(drawBuffer);
			String outName = packOutputs.get(i);
			if (outName == null) {
				throw new IllegalArgumentException("pack fragment 缺少 location " + i + " 的输出（accumulate drawBuffer " + drawBuffer + " 需要）");
			}

			if (override.isFrontmost()) {
				// frontmost：颜色直接按深度透射率缩放（Bliss colortex11/14，RGBA16）。
				// 保持读 pack 输出原样（含其 alpha），不动 alpha——Bliss frontmost 语义未动。
				sb.append("    ").append(outName).append(" *= depth_transmittance;\n");
			} else {
				int coeffId = override.coefficientId();
				int rank = ranks[coeffId];

				// 系数秩目标：alpha 权威来源用 flw_vertexColor.a（OIT 材质语义 = 实例色 alpha），
				// 不读 pack 输出 alpha——mellow 的 clrwl_gbuffers 只乘 rgb 丢 vertexColor.a，
				// 读 pack alpha 会恒 1 导致全不透明（OIT_EMBED_FIX_PLAN 2026-08-12 验收，方案 A）。
				// 预乘因子必须与写入 .a 的 alpha 一致（composite 的 rgb/a 归一化依赖此）。
				sb.append("    {\n");
				sb.append("        float transmittance").append(drawBuffer).append(" = 1. - flw_vertexColor.a;\n");
				sb.append("        float depth").append(drawBuffer).append(" = flw_depth;\n");
				// Don't do the depth adjustment if this fragment is opaque.
				sb.append("        if (transmittance").append(drawBuffer).append(" > 1e-5) { depth").append(drawBuffer).append(" -= depth_adjustment; }\n");
				sb.append("        float corrected").append(drawBuffer).append(" = signal_corrected_transmittance(depth").append(drawBuffer).append(", transmittance").append(drawBuffer).append(", _flw_coefficients").append(coeffId).append(", ").append(rank).append(");\n");
				sb.append("        ").append(outName).append(".rgb *= flw_vertexColor.a;\n");
				sb.append("        ").append(outName).append(".a = flw_vertexColor.a;\n");
				sb.append("        ").append(outName).append(" *= corrected").append(drawBuffer).append(";\n");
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
