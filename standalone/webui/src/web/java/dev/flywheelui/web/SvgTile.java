package dev.flywheelui.web;

import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import com.github.weisj.jsvg.parser.LoaderContext;
import com.github.weisj.jsvg.parser.SVGLoader;
import com.github.weisj.jsvg.parser.resources.ResourcePolicy;
import com.github.weisj.jsvg.view.ViewBox;

import dev.flywheelui.gl.PageCanvas;
import dev.flywheelui.gl.PageTarget;

/** Static, inline vector art only. The atlas reuses the raster until the SVG or its device size changes. */
record SvgTile(String svg, int width, int height, int x, int y, int w, int h) {
	static void paint(PageTarget canvas, String svg, float scale, float x, float y, float w, float h,
			int tint, PageCanvas.Clip clip) {
		int width = Math.round(w * scale), height = Math.round(h * scale);
		if (width <= 0 || height <= 0) return;
		int left = Math.round(x * scale), top = Math.round(y * scale);
		int size = PageCanvas.SIZE;
		if (width > 16384 || height > 16384) return;
		for (int dy = 0; dy < height; dy += size) {
			for (int dx = 0; dx < width; dx += size) {
				int tw = Math.min(size, width - dx), th = Math.min(size, height - dy);
				int px = left + dx, py = top + dy;
				if ((width > size || height > size) && BitmapTile.outside(clip, px / scale, py / scale, tw / scale, th / scale)) continue;
				var tile = new SvgTile(svg, width, height, dx, dy, tw, th);
				canvas.tile(tile, px, py, tw, th, tint, clip, tile::raster, true);
			}
		}
	}

	private byte[] raster() {
		var policy = LoaderContext.builder().externalResourcePolicy(ResourcePolicy.DENY_ALL).build();
		var document = new SVGLoader().load(new ByteArrayInputStream(svg.getBytes(StandardCharsets.UTF_8)), null, policy);
		if (document == null) throw new IllegalArgumentException("Invalid inline SVG");
		var image = new BufferedImage(w, h, BufferedImage.TYPE_4BYTE_ABGR_PRE);
		var g = image.createGraphics();
		try {
			g.translate(-x, -y);
			g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			document.render(null, g, new ViewBox(width, height));
		} finally {
			g.dispose();
		}
		return BitmapTile.rgba(image);
	}
}
