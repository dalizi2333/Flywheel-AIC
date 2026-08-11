package dev.engine_room.flywheel.backend.compile.iris;

import java.util.Collection;
import java.util.List;

import dev.engine_room.flywheel.backend.glsl.SourceComponent;

/**
 * OIT_EMBED_FIX_PLAN F3：嵌入点 OIT depth_range 阶段后置钩子（对齐 Colorwheel
 * {@code internal/oit/depth_range.frag}）。
 * <p>
 * 声明本阶段唯一输出 {@code _flw_depthRange_out}（显式 location 0——pack out 已由
 * patcher 降级为普通全局，本输出即 FBO 的 ATTACHMENT0=depthBounds）并生成
 * {@code _clrwl_post_shader()}：写入每片段 min/max 深度（blend MAX）。
 * <p>
 * {@code linear_depth()} 由编译链注入的 {@code iris/wavelet.glsl} 提供（OIT 变体才注入）。
 */
public class IrisOitDepthRangeComponent implements SourceComponent {
	@Override
	public Collection<? extends SourceComponent> included() {
		return List.of();
	}

	@Override
	public String source() {
		var sb = new StringBuilder();

		sb.append("layout(location = 0) out vec2 _flw_depthRange_out;\n");
		sb.append("\n");
		sb.append("void _clrwl_post_shader() {\n");
		sb.append("    float linearDepth = linear_depth();\n");
		// Pad the depth by some unbalanced epsilons because minecraft has a lot of
		// single-quad transparency. The unbalance means our fragment will be considered
		// closer to the screen in the normalization, which helps prevent unnecessary noise
		// as it'll be closer to the edge of our tent function.
		sb.append("    _flw_depthRange_out = vec2(-linearDepth + 1e-5, linearDepth + 1e-2);\n");
		sb.append("}\n");

		return sb.toString();
	}

	@Override
	public String name() {
		return "flywheel:iris_oit_depth_range";
	}
}
