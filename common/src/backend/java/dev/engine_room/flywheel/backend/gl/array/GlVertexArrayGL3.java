package dev.engine_room.flywheel.backend.gl.array;

import java.util.Arrays;
import java.util.BitSet;
import java.util.List;

import org.lwjgl.opengl.GL20C;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL32;

import dev.engine_room.flywheel.backend.gl.buffer.GlBufferType;
import net.minecraft.util.Util;

/**
 * C10 恢复：GL 3.3 兜底版裸 GL VAO（从 C5 删除的 26.1.2 已适配版恢复，仅 OIT 段使用）。
 */
public class GlVertexArrayGL3 extends GlVertexArray {
	private final BitSet attributeDirty = new BitSet(MAX_ATTRIBS);
	private final int[] attributeOffsets = new int[MAX_ATTRIBS];
	private final VertexAttribute[] attributes = new VertexAttribute[MAX_ATTRIBS];
	private final int[] attributeBindings = Util.make(new int[MAX_ATTRIBS], a -> Arrays.fill(a, -1));
	private final int[] bindingBuffers = new int[MAX_ATTRIB_BINDINGS];
	private final long[] bindingOffsets = new long[MAX_ATTRIB_BINDINGS];
	private final int[] bindingStrides = new int[MAX_ATTRIB_BINDINGS];
	private int requestedElementBuffer = 0;

	public GlVertexArrayGL3() {
		handle(GL30.glGenVertexArrays());
	}

	@Override
	public void bindForDraw() {
		super.bindForDraw();

		maybeUpdateAttributes();

		maybeUpdateEBOBinding();
	}

	@Override
	public void bindVertexBuffer(int bindingIndex, int vbo, long offset, int stride) {
		// 26.1.2 OIT zombie 修复：不做 handle 值相等短路——MeshPool 重建 GpuBuffer 时旧 handle
		// 被删除并被 GL 回收复用同名，短路会让 glVertexAttribPointer 永远指向已删除的旧
		// buffer（zombie），绘制陈旧顶点数据（见 OIT_FIRST_PLACE_BUG.md）。
		bindingBuffers[bindingIndex] = vbo;
		bindingOffsets[bindingIndex] = offset;
		bindingStrides[bindingIndex] = stride;

		for (int attribIndex = 0; attribIndex < attributeBindings.length; attribIndex++) {
			if (attributeBindings[attribIndex] == bindingIndex) {
				attributeDirty.set(attribIndex);
			}
		}
	}

	@Override
	public void bindAttributes(int bindingIndex, int startAttribIndex, List<VertexAttribute> vertexAttributes) {
		int attribIndex = startAttribIndex;
		int offset = 0;

		for (VertexAttribute attribute : vertexAttributes) {
			attributeBindings[attribIndex] = bindingIndex;
			attributes[attribIndex] = attribute;
			attributeOffsets[attribIndex] = offset;

			attributeDirty.set(attribIndex);

			attribIndex++;
			offset += attribute.byteWidth();
		}
	}

	@Override
	public void setElementBuffer(int ebo) {
		requestedElementBuffer = ebo;
	}

	private void maybeUpdateEBOBinding() {
		// 同 bindVertexBuffer：同名 handle 回收时不能短路
		// （GlStateTracker 对 ELEMENT_ARRAY_BUFFER 本就恒直发，这里直接去自己的缓存判断）
		GlBufferType.ELEMENT_ARRAY_BUFFER.bind(requestedElementBuffer);
	}

	private void maybeUpdateAttributes() {
		for (int attribIndex = attributeDirty.nextSetBit(0); attribIndex < MAX_ATTRIBS && attribIndex >= 0; attribIndex = attributeDirty.nextSetBit(attribIndex + 1)) {
			updateAttribute(attribIndex);
		}
		attributeDirty.clear();
	}

	private void updateAttribute(int attribIndex) {
		int bindingIndex = attributeBindings[attribIndex];
		var attribute = attributes[attribIndex];

		if (bindingIndex == -1 || attribute == null) {
			return;
		}

		GlBufferType.ARRAY_BUFFER.bind(bindingBuffers[bindingIndex]);
		GL20C.glEnableVertexAttribArray(attribIndex);

		long offset = bindingOffsets[bindingIndex] + attributeOffsets[attribIndex];
		int stride = bindingStrides[bindingIndex];

		if (attribute instanceof VertexAttribute.Float f) {
			GL32.glVertexAttribPointer(attribIndex, f.size(), f.type()
					.glEnum(), f.normalized(), stride, offset);
		} else if (attribute instanceof VertexAttribute.Int vi) {
			GL32.glVertexAttribIPointer(attribIndex, vi.size(), vi.type()
					.glEnum(), stride, offset);
		}
	}
}
