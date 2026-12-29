package dev.engine_room.flywheel.protectedprobe;

import static org.lwjgl.opengl.GL33C.*;

import org.lwjgl.system.MemoryUtil;

/** Probe only. Retain two aggregate values and clear temporary storage before releasing it. */
record SurfacePixels(boolean cleared, int visible) {
	static SurfacePixels inspect(int id, int width, int height) {
		int texture = glGetInteger(GL_TEXTURE_BINDING_2D), pack = glGetInteger(GL_PIXEL_PACK_BUFFER_BINDING);
		int row = glGetInteger(GL_PACK_ROW_LENGTH), alignment = glGetInteger(GL_PACK_ALIGNMENT);
		int skipRows = glGetInteger(GL_PACK_SKIP_ROWS), skipPixels = glGetInteger(GL_PACK_SKIP_PIXELS);
		if (!glIsTexture(id) || width < 1 || height < 1) throw new AssertionError("Invalid preview surface");
		var pixels = MemoryUtil.memAlloc(width * height * 4);
		try {
			MemoryUtil.memSet(pixels, 1);
			glBindBuffer(GL_PIXEL_PACK_BUFFER, 0);
			glPixelStorei(GL_PACK_ROW_LENGTH, 0);
			glPixelStorei(GL_PACK_SKIP_ROWS, 0);
			glPixelStorei(GL_PACK_SKIP_PIXELS, 0);
			glPixelStorei(GL_PACK_ALIGNMENT, 1);
			glBindTexture(GL_TEXTURE_2D, id);
			glGetTexImage(GL_TEXTURE_2D, 0, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
			int visible = 0;
			boolean cleared = true;
			for (int i = 0; i < pixels.capacity(); i += 4) {
				if (pixels.getInt(i) != 0) cleared = false;
				if ((pixels.get(i + 3) & 255) >= 64) visible++;
			}
			return new SurfacePixels(cleared, visible);
		} finally {
			MemoryUtil.memSet(pixels, 0);
			MemoryUtil.memFree(pixels);
			glBindTexture(GL_TEXTURE_2D, texture);
			glBindBuffer(GL_PIXEL_PACK_BUFFER, pack);
			glPixelStorei(GL_PACK_ROW_LENGTH, row);
			glPixelStorei(GL_PACK_SKIP_ROWS, skipRows);
			glPixelStorei(GL_PACK_SKIP_PIXELS, skipPixels);
			glPixelStorei(GL_PACK_ALIGNMENT, alignment);
		}
	}
}
