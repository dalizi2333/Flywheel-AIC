package dev.flywheelui.web;

import dev.flywheelui.gl.PageCanvas;
import dev.flywheelui.gl.PageTarget;

/** Approximate a soft outer shadow using distance to the rounded outline.
 * Rasterize only on atlas miss. The original border box knocks out the center even for transparent fills. */
record ShadowTile(float x, float y, float w, float h, int tint, PageCanvas.Clip clip, float radius,
		float blur, float spread, float dx, float dy, float pad) implements WebPage.Command {
	@Override
	public void paint(PageTarget canvas, TextRuns fonts, float scale) {
		int width = Math.round(w * scale), height = Math.round(h * scale);
		if (width > 16384 || height > 16384) return;
		int size = PageCanvas.SIZE;
		for (int oy = 0; oy < height; oy += size) {
			for (int ox = 0; ox < width; ox += size) {
				int tw = Math.min(size, width - ox), th = Math.min(size, height - oy);
				int px = Math.round(x * scale) + ox, py = Math.round(y * scale) + oy;
				if (BitmapTile.outside(clip, px / scale, py / scale, tw / scale, th / scale)) continue;
				var mask = new Mask(width, height, radius * scale, blur * scale, spread * scale,
						dx * scale, dy * scale, pad * scale, ox, oy, tw, th);
				canvas.tile(mask, px, py, tw, th, tint, clip, mask::raster, false);
			}
		}
	}

	private record Mask(int width, int height, float radius, float blur, float spread, float dx, float dy,
			float pad, int ox, int oy, int w, int h) {
		byte[] raster() {
			byte[] data = new byte[w * h];
			float rx = width * 0.5f - pad, ry = height * 0.5f - pad;
			float r = radius == 0 ? 0 : Math.max(0, radius + spread);
			for (int j = 0; j < h; j++) {
				float y = j + oy + 0.5f - height * 0.5f;
				for (int i = 0; i < w; i++) {
					float x = i + ox + 0.5f - width * 0.5f;
					float outside = distance(Math.abs(x + dx) - rx + spread, Math.abs(y + dy) - ry + spread, radius);
					if (outside <= -0.5f) continue;
					float d = distance(Math.abs(x) - rx, Math.abs(y) - ry, r);
					double opacity = blur <= 1 ? clamp(0.5f - d) : 1 / (1 + Math.exp(3.4 * d / blur));
					data[j * w + i] = (byte) Math.round(255 * opacity * clamp(0.5f + outside));
				}
			}
			return data;
		}

		private static float clamp(float f) { return Math.min(1, Math.max(0, f)); }

		private static float distance(float x, float y, float radius) {
			x += radius;
			y += radius;
			return (x > 0 && y > 0 ? (float) Math.sqrt(x * x + y * y) : Math.max(x, y)) - radius;
		}
	}
}
