package dev.flywheelui.web;

import java.awt.AlphaComposite;
import java.awt.RenderingHints;
import java.awt.TexturePaint;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;

import org.graalvm.polyglot.Value;

import dev.flywheelui.gl.PageCanvas;
import dev.flywheelui.gl.PageTarget;

/** Replaced content. Crop in the element's own coordinates before the scene applies its transform. */
record BitmapTile(Bitmap source, float x, float y, float width, float height, Fit fit, int tint,
		PageCanvas.Clip clip) implements WebPage.Command {
	record Fit(double x, double y, double width, double height, double radius, double exponent, boolean nearest, int repeat) {
		static Fit read(Value v, float width, float height, double radius, double exponent, boolean nearest) {
			return new Fit(v.getArrayElement(0).asDouble() / width, v.getArrayElement(1).asDouble() / height,
					v.getArrayElement(2).asDouble() / width, v.getArrayElement(3).asDouble() / height,
					radius / Math.min(width, height), exponent, nearest, v.getArraySize() > 4 ? v.getArrayElement(4).asInt() : 0);
		}
	}

	// Position, clip, tint and the CSS transform do not change the content of a tile.
	private record Tile(Object image, Fit fit, int width, int height, int x, int y, int w, int h) {}

	@Override
	public void paint(PageTarget canvas, TextRuns ignored, float scale) {
		int w = Math.round(width * scale), h = Math.round(height * scale);
		if (w <= 0 || h <= 0 || w > 16384 || h > 16384) return;
		int left = Math.round(x * scale), top = Math.round(y * scale);
		int size = PageCanvas.SIZE;
		// A 4K canvas or photograph can exceed a single atlas dimension. Retain
		// the same sampling transform across pieces, including fractional crops.
		for (int dy = 0; dy < h; dy += size) {
			for (int dx = 0; dx < w; dx += size) {
				int tw = Math.min(size, w - dx), th = Math.min(size, h - dy);
				int px = left + dx, py = top + dy;
				if ((w > size || h > size) && outside(clip, px / scale, py / scale, tw / scale, th / scale)) continue;
				var tile = new Tile(source.identity, fit, w, h, dx, dy, tw, th);
				canvas.tile(tile, px, py, tw, th, tint, clip, () -> raster(tile), true);
			}
		}
	}

	static boolean outside(PageCanvas.Clip clip, float x, float y, float w, float h) {
		var m = clip.transform();
		float ax = m.a() * w, cx = m.c() * h, by = m.b() * w, dy = m.d() * h;
		float u = m.a() * x + m.c() * y + m.e(), v = m.b() * x + m.d() * y + m.f();
		return u + Math.min(0, ax) + Math.min(0, cx) >= clip.right()
				|| u + Math.max(0, ax) + Math.max(0, cx) <= clip.left()
				|| v + Math.min(0, by) + Math.min(0, dy) >= clip.bottom()
				|| v + Math.max(0, by) + Math.max(0, dy) <= clip.top();
	}

	private byte[] raster(Tile tile) {
		var result = new BufferedImage(tile.w, tile.h, BufferedImage.TYPE_4BYTE_ABGR_PRE);
		var g = result.createGraphics();
		try {
			g.translate(-tile.x, -tile.y);
			g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, fit.nearest
					? RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR : RenderingHints.VALUE_INTERPOLATION_BILINEAR);
			double left = fit.x * tile.width, top = fit.y * tile.height;
			double w = fit.width * tile.width, h = fit.height * tile.height;
			if (fit.repeat == 0) {
				var place = AffineTransform.getTranslateInstance(left, top);
				place.scale(w / source.pixels.getWidth(), h / source.pixels.getHeight());
				g.drawImage(source.pixels, place, null);
			} else {
				boolean rx = (fit.repeat & 1) != 0, ry = (fit.repeat & 2) != 0;
				g.setPaint(new TexturePaint(source.pixels, new Rectangle2D.Double(left, top, w, h)));
				g.fill(new Rectangle2D.Double(rx ? 0 : left, ry ? 0 : top, rx ? tile.width : w, ry ? tile.height : h));
			}
			if (fit.radius > 0) {
				var corners = new Path2D.Double(Path2D.WIND_EVEN_ODD);
				corners.append(new Rectangle2D.Double(0, 0, tile.width, tile.height), false);
				rounded(corners, tile.width, tile.height, fit.radius * Math.min(tile.width, tile.height), fit.exponent);
				g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
				g.setComposite(AlphaComposite.Clear);
				g.fill(corners);
			}
		} finally {
			g.dispose();
		}
		return rgba(result);
	}

	private static void rounded(Path2D path, double w, double h, double r, double power) {
		if (power == 2) {
			path.append(new RoundRectangle2D.Double(0, 0, w, h, r * 2, r * 2), false);
			return;
		}
		path.moveTo(w, h - r);
		for (int corner = 0; corner < 4; corner++) {
			double cx = corner == 0 || corner == 3 ? w - r : r;
			double cy = corner < 2 ? h - r : r;
			for (int i = 0; i <= 32; i++) {
				double t = (32 * corner + i) * Math.PI / 64;
				path.lineTo(cx + r * signedPow(Math.cos(t), 2 / power), cy + r * signedPow(Math.sin(t), 2 / power));
			}
		}
		path.closePath();
	}

	private static double signedPow(double v, double power) {
		return Math.abs(v) < 1e-12 ? 0 : Math.copySign(Math.pow(Math.abs(v), power), v);
	}

	static byte[] rgba(BufferedImage image) {
		byte[] pixels = ((DataBufferByte) image.getRaster().getDataBuffer()).getData();
		for (int i = 0; i < pixels.length; i += 4) {
			byte a = pixels[i], b = pixels[i + 1];
			pixels[i] = pixels[i + 3];
			pixels[i + 1] = pixels[i + 2];
			pixels[i + 2] = b;
			pixels[i + 3] = a;
		}
		return pixels;
	}
}
