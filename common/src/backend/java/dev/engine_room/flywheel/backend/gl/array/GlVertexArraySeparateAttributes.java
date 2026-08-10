package dev.engine_room.flywheel.backend.gl.array;

import java.util.Arrays;
import java.util.BitSet;
import java.util.List;

import org.lwjgl.opengl.GL43C;
import org.lwjgl.system.Checks;

import dev.engine_room.flywheel.backend.gl.GlCompat;
import dev.engine_room.flywheel.backend.gl.GlStateTracker;
import dev.engine_room.flywheel.backend.gl.buffer.GlBufferType;
import net.minecraft.util.Util;

/**
 * C10 恢复：GL 4.3 separate attributes 版裸 GL VAO（从 C5 删除的 26.1.2 已适配版恢复，仅 OIT 段使用）。
 */
public class GlVertexArraySeparateAttributes extends GlVertexArray {
	public static final boolean SUPPORTED = isSupported();
	private final BitSet attributeEnabled = new BitSet(MAX_ATTRIBS);
	private final VertexAttribute[] attributes = new VertexAttribute[MAX_ATTRIBS];
	private final int[] attributeBindings = Util.make(new int[MAX_ATTRIBS], a -> Arrays.fill(a, -1));

	public GlVertexArraySeparateAttributes() {
		handle(GL43C.glGenVertexArrays());
	}

	@Override
	public void bindVertexBuffer(final int bindingIndex, final int vbo, final long offset, final int stride) {
		// 26.1.2 OIT zombie 修复：必须无条件重绑——MeshPool 重建 GpuBuffer 时旧 handle 被删除
		// 并被 GL 回收复用同名，按 handle 值缓存跳过会让 VAO 永远引用已删除的旧 buffer
		// （zombie），绘制陈旧顶点数据（OIT 方块不可见/"齿化"根因，见 OIT_FIRST_PLACE_BUG.md）。
		GlStateTracker.bindVao(handle());
		GL43C.glBindVertexBuffer(bindingIndex, vbo, offset, stride);
	}

	@Override
	public void bindAttributes(final int bindingIndex, final int startAttribIndex, List<VertexAttribute> vertexAttributes) {
		GlStateTracker.bindVao(handle());
		int attribIndex = startAttribIndex;
		int offset = 0;

		for (var attribute : vertexAttributes) {
			if (!attributeEnabled.get(attribIndex)) {
				GL43C.glEnableVertexAttribArray(attribIndex);
				attributeEnabled.set(attribIndex);
			}

			if (!attribute.equals(attributes[attribIndex])) {
				if (attribute instanceof VertexAttribute.Float f) {
					GL43C.glVertexAttribFormat(attribIndex, f.size(), f.type().glEnum, f.normalized(), offset);
				} else if (attribute instanceof VertexAttribute.Int vi) {
					GL43C.glVertexAttribIFormat(attribIndex, vi.size(), vi.type().glEnum, offset);
				}
				attributes[attribIndex] = attribute;
			}

			if (attributeBindings[attribIndex] != bindingIndex) {
				GL43C.glVertexAttribBinding(attribIndex, bindingIndex);
				attributeBindings[attribIndex] = bindingIndex;
			}

			attribIndex++;
			offset += attribute.byteWidth();
		}
	}

	@Override
	public void setElementBuffer(int ebo) {
		// 同 bindVertexBuffer：同名 handle 回收时缓存短路会残留 zombie EBO 绑定
		GlStateTracker.bindVao(handle());
		GlBufferType.ELEMENT_ARRAY_BUFFER.bind(ebo);
	}

	private static boolean isSupported() {
		var c = GlCompat.CAPABILITIES;
		return GlCompat.ALLOW_DSA && Checks.checkFunctions(c.glBindVertexBuffer, c.glEnableVertexAttribArray, c.glVertexAttribFormat, c.glVertexAttribIFormat, c.glVertexAttribBinding);
	}
}
