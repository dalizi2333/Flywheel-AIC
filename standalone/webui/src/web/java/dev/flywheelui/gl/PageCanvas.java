package dev.flywheelui.gl;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL43C;
import org.lwjgl.system.MemoryUtil;

import dev.flywheelui.api.UiFrame;

/** Atlas of shaped text masks and premultiplied inline vector images. All UI layers retain their DOM paint order. */
public final class PageCanvas implements AutoCloseable {
	public static final int SIZE = 2048;
	private final GlUiRenderer renderer = new GlUiRenderer(true);
	private final ArrayList<UiFrame.Box> boxes = new ArrayList<>();
	private final ArrayList<GlUiRenderer.Detail> details = new ArrayList<>();
	private final Map<Object, Slot> cache = new HashMap<>();
	private final int texture = GL43C.glGenTextures();
	private boolean allocated, closed;
	private int column, row, rowHeight;
	private int width, height;
	private float scale;
	private long upload;
	private int draws;

	private record Slot(int x, int y) {}

	public record Clip(float left, float top, float right, float bottom) {}

	public void draw(int width, int height, float scale, Runnable paint) {
		if (closed) throw new IllegalStateException("Canvas is closed");
		this.width = width;
		this.height = height;
		this.scale = scale;
		upload = draws = 0;
		try (var bindings = new TextureBindings()) {
			GL43C.glBindTexture(GL43C.GL_TEXTURE_2D, texture);
			if (!allocated) {
				if (GL.getCapabilities().OpenGL42) {
					GL43C.glTexStorage2D(GL43C.GL_TEXTURE_2D, 1, GL43C.GL_RGBA8, SIZE, SIZE);
				} else {
					GL43C.glTexImage2D(GL43C.GL_TEXTURE_2D, 0, GL43C.GL_RGBA8, SIZE, SIZE, 0,
							GL43C.GL_RED, GL43C.GL_UNSIGNED_BYTE, 0L);
				}
				GL43C.glTexParameteri(GL43C.GL_TEXTURE_2D, GL43C.GL_TEXTURE_MIN_FILTER, GL43C.GL_NEAREST);
				GL43C.glTexParameteri(GL43C.GL_TEXTURE_2D, GL43C.GL_TEXTURE_MAG_FILTER, GL43C.GL_NEAREST);
				allocated = true;
			}
			paint.run();
			flush();
		} finally {
			boxes.clear();
			details.clear();
		}
	}

	public void box(UiFrame.Box box, Clip clip) {
		append(box, clip, -1, -1);
	}

	private void append(UiFrame.Box box, Clip clip, int u, int v) {
		boxes.add(box);
		details.add(new GlUiRenderer.Detail(clip.left, clip.top, clip.right, clip.bottom, u, v));
	}

	/** The cache key includes raster scale and all properties affecting mask geometry, excluding tint. */
	public void mask(Object key, int x, int y, int w, int h, int argb, Clip clip, Supplier<byte[]> raster) {
		tile(key, x, y, w, h, argb, clip, raster, false);
	}

	public void image(Object key, int x, int y, int w, int h, int tint, Clip clip, Supplier<byte[]> raster) {
		tile(key, x, y, w, h, tint, clip, raster, true);
	}

	private void tile(Object key, int x, int y, int w, int h, int argb, Clip clip, Supplier<byte[]> raster, boolean rgba) {
		if (w < 1 || h < 1 || w > SIZE || h > SIZE) throw new IllegalArgumentException("Oversized atlas tile");
		Slot slot = cache.get(key);
		if (slot == null) {
			if (column + w > SIZE) {
				column = 0;
				row += rowHeight;
				rowHeight = 0;
			}
			if (row + h > SIZE) {
				// Previously queued draws must sample the old atlas before we reuse it.
				flush();
				cache.clear();
				row = column = rowHeight = 0;
			}
			byte[] pixels = raster.get();
			if (pixels.length != w * h * (rgba ? 4 : 1)) throw new IllegalArgumentException("Mask byte count");
			ByteBuffer buffer = MemoryUtil.memAlloc(pixels.length);
			try {
				buffer.put(pixels).flip();
				GL43C.glTexSubImage2D(GL43C.GL_TEXTURE_2D, 0, column, row, w, h,
						rgba ? GL43C.GL_RGBA : GL43C.GL_RED, GL43C.GL_UNSIGNED_BYTE, buffer);
			} finally {
				MemoryUtil.memFree(buffer);
			}
			upload += pixels.length;
			slot = new Slot(column, row);
			cache.put(key, slot);
			column += w;
			rowHeight = Math.max(rowHeight, h);
		}
		append(new UiFrame.Box(x / scale, y / scale, w / scale, h / scale, 0, 2, argb), clip, rgba ? -2 - slot.x : slot.x, slot.y);
	}

	private void flush() {
		if (boxes.isEmpty()) return;
		renderer.draw(new UiFrame(width, height, scale, boxes), details);
		upload += renderer.lastUploadBytes();
		draws += renderer.lastDrawCalls();
		boxes.clear();
		details.clear();
	}

	public int lastDrawCalls() { return draws; }
	public long lastUploadBytes() { return upload; }

	@Override
	public void close() {
		if (closed) return;
		renderer.close();
		GL43C.glDeleteTextures(texture);
		cache.clear();
		closed = true;
	}

	private static final class TextureBindings implements AutoCloseable {
		private final int active = GL43C.glGetInteger(GL43C.GL_ACTIVE_TEXTURE);
		private final int unpack = GL43C.glGetInteger(GL43C.GL_PIXEL_UNPACK_BUFFER_BINDING);
		private final int row = GL43C.glGetInteger(GL43C.GL_UNPACK_ROW_LENGTH);
		private final int pixels = GL43C.glGetInteger(GL43C.GL_UNPACK_SKIP_PIXELS);
		private final int rows = GL43C.glGetInteger(GL43C.GL_UNPACK_SKIP_ROWS);
		private final int alignment = GL43C.glGetInteger(GL43C.GL_UNPACK_ALIGNMENT);
		private final int texture;
		private final int sampler;

		TextureBindings() {
			GL43C.glActiveTexture(GL43C.GL_TEXTURE0);
			texture = GL43C.glGetInteger(GL43C.GL_TEXTURE_BINDING_2D);
			sampler = GL43C.glGetInteger(GL43C.GL_SAMPLER_BINDING);
			GL43C.glBindSampler(0, 0);
			GL43C.glBindBuffer(GL43C.GL_PIXEL_UNPACK_BUFFER, 0);
			GL43C.glPixelStorei(GL43C.GL_UNPACK_ROW_LENGTH, 0);
			GL43C.glPixelStorei(GL43C.GL_UNPACK_SKIP_PIXELS, 0);
			GL43C.glPixelStorei(GL43C.GL_UNPACK_SKIP_ROWS, 0);
			GL43C.glPixelStorei(GL43C.GL_UNPACK_ALIGNMENT, 1);
		}

		@Override
		public void close() {
			GL43C.glPixelStorei(GL43C.GL_UNPACK_ALIGNMENT, alignment);
			GL43C.glPixelStorei(GL43C.GL_UNPACK_SKIP_ROWS, rows);
			GL43C.glPixelStorei(GL43C.GL_UNPACK_SKIP_PIXELS, pixels);
			GL43C.glPixelStorei(GL43C.GL_UNPACK_ROW_LENGTH, row);
			GL43C.glBindBuffer(GL43C.GL_PIXEL_UNPACK_BUFFER, unpack);
			GL43C.glBindTexture(GL43C.GL_TEXTURE_2D, texture);
			GL43C.glBindSampler(0, sampler);
			GL43C.glActiveTexture(active);
		}
	}
}
