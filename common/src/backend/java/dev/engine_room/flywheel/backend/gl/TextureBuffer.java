package dev.engine_room.flywheel.backend.gl;

import org.lwjgl.opengl.GL32;

/**
 * C10 恢复：glTexBuffer 封装（从 C5 删除的 26.1.2 已适配版恢复，仅 OIT 段使用）。
 * 默认 GL_R8I——与 instancing 管线 RED8I texel buffer（isamplerBuffer）一致。
 */
public class TextureBuffer extends GlObject {
	public static final int MAX_TEXELS = GL32.glGetInteger(GL32.GL_MAX_TEXTURE_BUFFER_SIZE);
	public static final int MAX_BYTES = MAX_TEXELS; // 26.1.2 C 组: 实例数据 texel buffer 统一 R8I（1 字节/texel）
	private final int format;

	public TextureBuffer() {
		this(GL32.GL_R8I);
	}

	public TextureBuffer(int format) {
		handle(GL32.glGenTextures());
		this.format = format;
	}

	public void bind(int buffer) {
		GL32.glBindTexture(GL32.GL_TEXTURE_BUFFER, handle());
		GL32.glTexBuffer(GL32.GL_TEXTURE_BUFFER, format, buffer);
	}

	@Override
	protected void deleteInternal(int handle) {
		GL32.glDeleteTextures(handle);
	}
}
