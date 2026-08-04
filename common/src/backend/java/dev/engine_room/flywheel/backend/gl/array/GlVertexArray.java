package dev.engine_room.flywheel.backend.gl.array;

import java.util.List;

import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL32;

import dev.engine_room.flywheel.backend.gl.GlObject;
import dev.engine_room.flywheel.backend.gl.GlStateTracker;

/**
 * C10 恢复：裸 GL OIT 路径的 VAO 抽象（RenderPipeline 委托路径由 MC VertexArrayCache 管理，不经此类）。
 * 从 C5（f96bbbe7）删除的 26.1.2 已适配版恢复，仅 OIT 段使用。
 */
public abstract class GlVertexArray extends GlObject {
	protected static final int MAX_ATTRIBS = GL32.glGetInteger(GL32.GL_MAX_VERTEX_ATTRIBS);
	protected static final int MAX_ATTRIB_BINDINGS = 16;

	public static GlVertexArray create() {
		if (GlVertexArrayDSA.SUPPORTED) {
			return new GlVertexArrayDSA();
		} else if (GlVertexArraySeparateAttributes.SUPPORTED) {
			return new GlVertexArraySeparateAttributes();
		} else {
			return new GlVertexArrayGL3();
		}
	}

	public void bindForDraw() {
		GlStateTracker.bindVao(handle());
	}

	public abstract void bindVertexBuffer(int bindingIndex, int vbo, long offset, int stride);

	public abstract void bindAttributes(int bindingIndex, int startAttribIndex, List<VertexAttribute> vertexAttributes);

	public abstract void setElementBuffer(int ebo);

	@Override
	protected void deleteInternal(int handle) {
		GL30.glDeleteVertexArrays(handle);
	}
}
