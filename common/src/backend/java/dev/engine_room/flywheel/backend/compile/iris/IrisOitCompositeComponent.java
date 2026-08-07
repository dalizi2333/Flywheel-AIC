package dev.engine_room.flywheel.backend.compile.iris;

import java.util.Collection;
import java.util.List;

import dev.engine_room.flywheel.backend.engine.iris.IrisOitAccumulateOverride;
import dev.engine_room.flywheel.backend.glsl.ShaderSources;
import dev.engine_room.flywheel.backend.glsl.SourceComponent;
import dev.engine_room.flywheel.lib.util.ResourceUtil;

/**
 * PLAN_IRIS_EMBEDDING.md P3：嵌入点 OIT composite 全屏程序生成器
 * （Colorwheel 式按 (drawBuffers, ranks, overrides) key 化）。
 * <p>
 * 生成 composite fragment：采样 accumulate（每 drawBuffer {@code _flw_accumulate{db}}）
 * 与系数（每秩 {@code _flw_coefficients{i}} sampler2DArray），按 override 分支——
 * coefficientId 目标归一化输出 {@code vec4(rgb/a, 1 - total_transmittance)}，
 * frontmost 目标直接透传。写入最近深度（gl_FragDepth），防深度缓冲腐蚀。
 * <p>
 * 依赖经 {@link #included()} 注入：嵌入点 wavelet（iris/wavelet.glsl，sampler2DArray
 * 版 + frontmost）、AIC depth.glsl（delinearize_depth——composite 独立编译，无
 * pack 冲突）、frame block（_flw_cullData）。
 */
public class IrisOitCompositeComponent implements SourceComponent {
	private static final net.minecraft.resources.Identifier IRIS_WAVELET = ResourceUtil.rl("internal/iris/wavelet.glsl");
	private static final net.minecraft.resources.Identifier DEPTH_GLSL = ResourceUtil.rl("internal/depth.glsl");
	private static final net.minecraft.resources.Identifier FRAME_GLSL = ResourceUtil.rl("internal/uniforms/frame.glsl");

	private final ShaderSources sources;
	private final IrisOitInfo info;

	public IrisOitCompositeComponent(ShaderSources sources, IrisOitInfo info) {
		this.sources = sources;
		this.info = info;
	}

	@Override
	public Collection<? extends SourceComponent> included() {
		// frame block 必须先于 wavelet（其 linear_depth 引用 _flw_cullData）展开——
		// ShaderCache.expand 为深度优先（included 先于组件自身），列表顺序即拼接顺序
		return List.of(sources.get(FRAME_GLSL), sources.get(IRIS_WAVELET), sources.get(DEPTH_GLSL));
	}

	@Override
	public String source() {
		var sb = new StringBuilder();
		int[] ranks = info.ranks();

		// _flw_depthRange 由 wavelet.glsl 声明（uniform 重复声明在此编译器冲突）
		for (int i = 0; i < ranks.length; i++) {
			sb.append("uniform sampler2DArray _flw_coefficients").append(i).append(";\n");
		}
		for (int drawBuffer : info.drawBuffers()) {
			sb.append("uniform sampler2D _flw_accumulate").append(drawBuffer).append(";\n");
		}
		for (int i = 0; i < info.drawBuffers().length; i++) {
			sb.append("out vec4 frag").append(i).append(";\n");
		}
		sb.append("\n");

		sb.append("void main() {\n");
		sb.append("    float minDepth = -texelFetch(_flw_depthRange, ivec2(gl_FragCoord.xy), 0).r;\n");
		sb.append("    // Required otherwise depth buffer is corrupted\n");
		sb.append("    if (minDepth == _flw_cullData.zfar) {\n");
		sb.append("        discard;\n");
		sb.append("    }\n");
		sb.append("    gl_FragDepth = delinearize_depth(minDepth, _flw_cullData.znear, _flw_cullData.zfar);\n");

		for (int i = 0; i < ranks.length; i++) {
			sb.append("    float total_transmittance").append(i).append(" = total_transmittance(_flw_coefficients").append(i).append(", ").append(ranks[i]).append(");\n");
		}

		int fragIdx = 0;
		for (int drawBuffer : info.drawBuffers()) {
			IrisOitAccumulateOverride override = info.overrideFor(drawBuffer);
			String texel = "texelTranslucent" + drawBuffer;
			String accumulate = "_flw_accumulate" + drawBuffer;
			String out = "frag" + fragIdx++;

			if (override.isFrontmost()) {
				sb.append("    ").append(out).append(" = texelFetch(").append(accumulate).append(", ivec2(gl_FragCoord.xy), 0);\n");
			} else {
				sb.append("    {\n");
				sb.append("        vec4 ").append(texel).append(" = texelFetch(").append(accumulate).append(", ivec2(gl_FragCoord.xy), 0);\n");
				sb.append("        if (").append(texel).append(".a >= 1e-5) {\n");
				sb.append("            ").append(out).append(" = vec4(").append(texel).append(".rgb / ").append(texel).append(".a, 1. - total_transmittance").append(override.coefficientId()).append(");\n");
				sb.append("        } else {\n");
				sb.append("            ").append(out).append(" = vec4(0.0);\n");
				sb.append("        }\n");
				sb.append("    }\n");
			}
		}
		sb.append("}\n");

		return sb.toString();
	}

	@Override
	public String name() {
		return "flywheel:iris_oit_composite";
	}
}
