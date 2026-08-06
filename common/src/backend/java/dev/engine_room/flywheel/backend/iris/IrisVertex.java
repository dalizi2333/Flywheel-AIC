package dev.engine_room.flywheel.backend.iris;

import java.util.List;

import dev.engine_room.flywheel.api.layout.FloatRepr;
import dev.engine_room.flywheel.api.layout.Layout;
import dev.engine_room.flywheel.api.layout.LayoutBuilder;
import dev.engine_room.flywheel.backend.LayoutAttributes;
import dev.engine_room.flywheel.backend.gl.array.VertexAttribute;
import dev.engine_room.flywheel.lib.util.ResourceUtil;
import net.minecraft.resources.Identifier;

/**
 * PLAN_IRIS_EMBEDDING.md S3：嵌入点顶点布局（Iris terrain 扩展格式）。
 * <p>
 * 10 项布局 = Flywheel 基础 6 项 + 嵌入点扩展 4 项（entity/midTexCoord/tangent/
 * midBlock），overlay 尾置以与 IrisTerrainVertexView 单次 memcpy 兼容。声明顺序即
 * GL attribute location 顺序（0-9），必须与
 * {@code internal/iris/vertex_input.vert} 的 in 声明顺序一致（S4 编译管线绑定）。
 */
public final class IrisVertex {
	public static final Layout LAYOUT = LayoutBuilder.create()
			.vector("position", FloatRepr.FLOAT, 3)
			.vector("color", FloatRepr.NORMALIZED_UNSIGNED_BYTE, 4)
			.vector("tex", FloatRepr.FLOAT, 2)
			.vector("light", FloatRepr.UNSIGNED_SHORT, 2)
			.vector("normal", FloatRepr.NORMALIZED_BYTE, 4)
			.vector("entity", FloatRepr.SHORT, 2)
			.vector("midTexCoord", FloatRepr.FLOAT, 2)
			.vector("tangent", FloatRepr.NORMALIZED_BYTE, 4)
			.vector("midBlock", FloatRepr.BYTE, 4)
			.vector("overlay", FloatRepr.SHORT, 2)
			.build();

	public static final List<VertexAttribute> ATTRIBUTES = LayoutAttributes.attributes(LAYOUT);

	public static final int STRIDE = LAYOUT.byteSize();

	public static final Identifier LAYOUT_SHADER = ResourceUtil.rl("internal/iris/vertex_input.vert");

	private IrisVertex() {
	}

	public static IrisVertexView createVertexView() {
		return new IrisVertexView();
	}
}
