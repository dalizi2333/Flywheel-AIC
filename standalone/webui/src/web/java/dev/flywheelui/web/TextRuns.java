package dev.flywheelui.web;

import java.awt.Color;
import java.awt.Font;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.font.LineBreakMeasurer;
import java.awt.font.TextAttribute;
import java.awt.font.TextLayout;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.text.AttributedString;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

import dev.flywheelui.gl.GlUiRenderer;
import dev.flywheelui.gl.PageCanvas;
import dev.flywheelui.gl.PageTarget;

/** Layout in logical pixels, rasterize at the target device scale. */
final class TextRuns {
	private static final FontRenderContext METRICS = new FontRenderContext(null, true, true);
	private final LinkedHashMap<Style, Paragraph> cache = new LinkedHashMap<>(64, .75f, true);

	record Style(String text, String family, float size, int weight, float lineHeight, float width) {
		Style {
			if (text.length() > 65536 || !(size > 0 && size <= 512) || !Float.isFinite(lineHeight))
				throw new IllegalArgumentException("Invalid text run");
			if (!Float.isFinite(width) || width < 0) width = Float.MAX_VALUE;
		}
	}

	record Paragraph(List<TextLayout> lines, float width, float height) {}
	private record Mask(Style style, int line, float scale, int left, int top, int width, int height) {}

	Paragraph measure(Style style) {
		Paragraph found = cache.get(style);
		if (found != null) return found;
		var font = new Font(style.family, style.weight >= 600 ? Font.BOLD : Font.PLAIN, 1).deriveFont(style.size);
		if (font.canDisplayUpTo(style.text) >= 0)
			font = new Font(Font.DIALOG, font.getStyle(), 1).deriveFont(style.size);
		var lines = new ArrayList<TextLayout>();
		float width = 0;
		for (String paragraph : style.text.split("\\n", -1)) {
			var attributed = new AttributedString(paragraph.isEmpty() ? " " : paragraph);
			attributed.addAttribute(TextAttribute.FONT, font);
			var iterator = attributed.getIterator();
			var breaker = new LineBreakMeasurer(iterator, METRICS);
			while (breaker.getPosition() < iterator.getEndIndex()) {
				TextLayout line = breaker.nextLayout(Math.max(1, style.width));
				width = Math.max(width, line.getVisibleAdvance());
				lines.add(line);
			}
		}
		Paragraph result = new Paragraph(lines, width, lines.size() * style.lineHeight);
		if (cache.size() >= 512) cache.pollFirstEntry();
		cache.put(style, result);
		return result;
	}

	void paint(PageTarget canvas, Style style, float scale, float x, float y, float width,
			String align, int color, PageCanvas.Clip clip) {
		var paragraph = measure(style);
		boolean identity = clip.transform().equals(GlUiRenderer.Transform.IDENTITY);
		for (int i = 0; i < paragraph.lines.size(); i++) {
			var line = paragraph.lines.get(i);
			float free = width - line.getVisibleAdvance();
			float dx = switch (align) {
				case "center" -> free / 2;
				case "end", "right" -> free;
				default -> 0;
			};
			float baseline = y + (i + .5f) * style.lineHeight + (line.getAscent() - line.getDescent()) / 2;
			var bounds = line.getBounds();
			int originX = Math.round((x + dx) * scale);
			int originY = Math.round(baseline * scale);
			int left = (int) Math.floor(bounds.getX() * scale) - 1;
			int top = (int) Math.floor(bounds.getY() * scale) - 1;
			int right = (int) Math.ceil(bounds.getMaxX() * scale) + 1;
			int bottom = (int) Math.ceil(bounds.getMaxY() * scale) + 1;
			if (identity && (originY + bottom <= clip.top() * scale || originY + top >= clip.bottom() * scale)) continue;
			// Tile long, unwrapped lines without splitting a shaped cluster.
			for (int start = left; start < right; start += PageCanvas.SIZE) {
				if (identity && originX + start >= clip.right() * scale) break;
				int w = Math.min(PageCanvas.SIZE, right - start);
				if (identity && originX + start + w <= clip.left() * scale) continue;
				var mask = new Mask(style, i, scale, start, top, w, bottom - top);
				canvas.tile(mask, originX + start, originY + top, w, mask.height, color, clip,
						() -> raster(line, mask), false);
			}
		}
	}

	private static byte[] raster(TextLayout line, Mask mask) {
		var image = new BufferedImage(mask.width, mask.height, BufferedImage.TYPE_BYTE_GRAY);
		var g = image.createGraphics();
		try {
			g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
			g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
			g.setColor(Color.WHITE);
			g.translate(-mask.left, -mask.top);
			g.scale(mask.scale, mask.scale);
			line.draw(g, 0, 0);
		} finally {
			g.dispose();
		}
		return ((DataBufferByte) image.getRaster().getDataBuffer()).getData();
	}
}
