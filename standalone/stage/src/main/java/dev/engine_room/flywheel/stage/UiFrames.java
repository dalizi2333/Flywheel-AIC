package dev.engine_room.flywheel.stage;

import static dev.engine_room.flywheel.stage.Stage.H;
import static dev.engine_room.flywheel.stage.Stage.W;

import java.nio.ByteBuffer;

import dev.engine_room.flywheel.cef.WebLayer;

/** Single-consumer mailbox. CEF owns the source only for the duration of offer(). */
final class UiFrames {
	record Patch(int x, int y, int width, int height, ByteBuffer pixels, int canvasWidth, int canvasHeight) {
		Patch(int x, int y, int width, int height, ByteBuffer pixels) {
			this(x, y, width, height, pixels, W, H);
		}
	}

	private int width = W, height = H;
	private final boolean fullUpload = Boolean.getBoolean("aic.fullUiUpload");
	private boolean first = true;
	private Patch pending;
	private ByteBuffer writable, leased;

	synchronized void resize(int width, int height) {
		if (width == this.width && height == this.height) return;
		if (width < 1 || height < 1 || (long) width * height > Integer.MAX_VALUE / 4)
			throw new IllegalArgumentException("Expected a positive, addressable BGRA surface");
		this.width = width;
		this.height = height;
		clear();
	}

	synchronized void offer(WebLayer.Frame frame) {
		if (frame.width() != width || frame.height() != height) return; // Old OSR callback during resize.
		var src = frame.bgra();
		int bytes = width * height * 4;
		if (src.remaining() < bytes)
			throw new IllegalArgumentException("Expected a complete Stage BGRA surface");
		if (first) {
			// CEF may paint a blank page before it has any content. Later transparent paints clear the UI.
			int i = 3;
			while (i < bytes && src.get(src.position() + i) == 0) i += 4;
			if (i >= bytes) return;
		}

		int x = 0, y = 0, right = width, bottom = height;
		var dirty = frame.dirtyRects();
		if (!first && !fullUpload && dirty != null && dirty.length != 0) {
			x = width;
			y = height;
			right = bottom = 0;
			for (var r : dirty) {
				if (r == null || r.x < 0 || r.y < 0 || r.width <= 0 || r.height <= 0
						|| r.width > width - r.x || r.height > height - r.y) {
					x = y = 0;
					right = width;
					bottom = height;
					break;
				}
				x = Math.min(x, r.x);
				y = Math.min(y, r.y);
				right = Math.max(right, r.x + r.width);
				bottom = Math.max(bottom, r.y + r.height);
			}
			// The GL thread may have skipped paints. Re-read the entire union from the newest complete image.
			if (pending != null) {
				x = Math.min(x, pending.x);
				y = Math.min(y, pending.y);
				right = Math.max(right, pending.x + pending.width);
				bottom = Math.max(bottom, pending.y + pending.height);
			}
		}
		int offset = src.position() + (y * width + x) * 4;
		int row = (right - x) * 4;
		int length = row * (bottom - y);
		// Keep at most two buffers. Geometric growth avoids allocating on every step of a window drag.
		if (writable == null) writable = ByteBuffer.allocateDirect(length);
		else if (writable.capacity() < length) {
			long grown = writable.capacity() * 5L / 4;
			writable = ByteBuffer.allocateDirect((int) Math.min(Integer.MAX_VALUE, Math.max(length, grown)));
		}
		writable.clear().limit(length);
		if (row == width * 4) writable.put(0, src, offset, length);
		else for (int j = 0; j < bottom - y; j++) writable.put(j * row, src, offset + j * width * 4, row);
		pending = new Patch(x, y, right - x, bottom - y, writable, width, height);
		first = false;
	}

	/** The GL thread must finish uploading the packed rows before the next successful poll. */
	synchronized Patch poll() {
		if (pending == null) return null;
		var patch = pending;
		pending = null;
		writable = leased;
		leased = patch.pixels;
		return patch;
	}

	synchronized void clear() {
		pending = null;
		first = true;
	}
}
