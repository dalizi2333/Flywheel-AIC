package dev.engine_room.flywheel.backend.gl.array;

import java.util.List;

import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL32;

import com.mojang.blaze3d.opengl.GlStateManager;

import dev.engine_room.flywheel.backend.gl.GlObject;
import dev.engine_room.flywheel.backend.gl.GlStateTracker;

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
