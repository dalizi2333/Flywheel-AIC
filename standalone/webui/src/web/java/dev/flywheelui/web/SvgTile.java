package dev.flywheelui.web;

import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import com.github.weisj.jsvg.parser.LoaderContext;
import com.github.weisj.jsvg.parser.SVGLoader;
import com.github.weisj.jsvg.parser.resources.ResourcePolicy;
import com.github.weisj.jsvg.view.ViewBox;

import dev.flywheelui.gl.PageCanvas;
import dev.flywheelui.gl.PageTarget;

/** Static, inline vector art only. The atlas reuses the raster until the SVG or its device size changes. */
record SvgTile(String svg, int width, int height) {
	static void paint(PageTarget canvas, String svg, float scale, float x, float y, float w, float h,
			int tint, PageCanvas.Clip clip) {
		int width = Math.round(w * scale), height = Math.round(h * scale);
		if (width <= 0 || height <= 0) return;
		var tile = new SvgTile(svg, width, height);
		canvas.tile(tile, Math.round(x * scale), Math.round(y * scale), width, height, tint, clip, tile::raster, true);
	}

	private byte[] raster() {
		var policy = LoaderContext.builder().externalResourcePolicy(ResourcePolicy.DENY_ALL).build();
		var document = new SVGLoader().load(new ByteArrayInputStream(svg.getBytes(StandardCharsets.UTF_8)), null, policy);
		if (document == null) throw new IllegalArgumentException("Invalid inline SVG");
		var image = new BufferedImage(width, height, BufferedImage.TYPE_4BYTE_ABGR_PRE);
		var g = image.createGraphics();
		try {
			g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			document.render(null, g, new ViewBox(width, height));
		} finally {
			g.dispose();
		}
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
