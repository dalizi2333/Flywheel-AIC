package dev.engine_room.flywheel.backend;

import java.util.List;

import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;

import dev.engine_room.flywheel.api.layout.FloatRepr;
import dev.engine_room.flywheel.api.layout.Layout;
import dev.engine_room.flywheel.api.layout.LayoutBuilder;
import dev.engine_room.flywheel.backend.gl.array.VertexAttribute;
import dev.engine_room.flywheel.lib.util.ResourceUtil;
import dev.engine_room.flywheel.lib.vertex.FullVertexView;
import dev.engine_room.flywheel.lib.vertex.VertexView;
import net.minecraft.resources.Identifier;

public final class InternalVertex {
	public static final Layout LAYOUT = LayoutBuilder.create()
			.vector("position", FloatRepr.FLOAT, 3)
			.vector("color", FloatRepr.NORMALIZED_UNSIGNED_BYTE, 4)
			.vector("tex", FloatRepr.FLOAT, 2)
			.vector("overlay", FloatRepr.SHORT, 2)
			.vector("light", FloatRepr.UNSIGNED_SHORT, 2)
			.vector("normal", FloatRepr.NORMALIZED_BYTE, 3)
			.build();

	public static final List<VertexAttribute> ATTRIBUTES = LayoutAttributes.attributes(LAYOUT);
	public static final int STRIDE = LAYOUT.byteSize();

	public static final Identifier LAYOUT_SHADER = ResourceUtil.rl("internal/vertex_input.vert");

	/**
	 * 26.1.2 C 组：与 {@link #LAYOUT} 字节布局一致的 MC VertexFormat，供 RenderPipeline 委托路径使用。
	 * attribute 名沿用 _flw_a*（GlProgram.link 按元素名绑 attrib location，元素顺序即位置 0-5）。
	 * 注意：UV1/UV2（overlay/light）非归一化整数，MC 的 VertexArrayCache 强制走
	 * glVertexAttribIPointer，shader 侧须声明 ivec2（见 {@link #INSTANCING_LAYOUT_SHADER}）。
	 * padding(1)：元素字节和 35 非 4 倍数（MC 26.1.2 校验拒绝），补齐到 36 与 LAYOUT.byteSize() 一致。
	 */
	public static final VertexFormat VERTEX_FORMAT = VertexFormat.builder()
			.add("_flw_aPos", VertexFormatElement.POSITION)
			.add("_flw_aColor", VertexFormatElement.COLOR)
			.add("_flw_aTexCoord", VertexFormatElement.UV0)
			.add("_flw_aOverlay", VertexFormatElement.UV1)
			.add("_flw_aLight", VertexFormatElement.UV2)
			.add("_flw_aNormal", VertexFormatElement.NORMAL)
			.padding(1)
			.build();

	/**
	 * 26.1.2 C 组：ivec2 版顶点输入（overlay/light 声明为 ivec2，配合 VERTEX_FORMAT 的整数指针绑定）。
	 */
	public static final Identifier INSTANCING_LAYOUT_SHADER = ResourceUtil.rl("internal/vertex_input_instancing.vert");

	private InternalVertex() {
	}

	public static VertexView createVertexView() {
		return new FullVertexView();
	}
}
