package dev.flywheelui.web;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.Paint;
import java.awt.RadialGradientPaint;
import java.awt.font.FontRenderContext;
import java.awt.font.TextLayout;
import java.awt.geom.Point2D;
import java.util.TreeMap;

import org.graalvm.polyglot.Value;
import org.graalvm.polyglot.proxy.ProxyArray;

final class CanvasPaint {
	private static final FontRenderContext FONT_CONTEXT = new FontRenderContext(null, true, true);
	private static final Color TRANSPARENT = new Color(0, true);

	private CanvasPaint() {}

	private static float number(Value array, int i) {
		return (float) array.getArrayElement(i).asDouble();
	}

	static BasicStroke stroke(Value style) {
		Value lengths = style.getArrayElement(4);
		int size = (int) lengths.getArraySize();
		float[] dash = size > 0 ? new float[size] : null;
		float cycle = 0;
		for (int i = 0; i < size; i++) cycle += dash[i] = number(lengths, i);
		float offset = cycle > 0 ? (number(style, 5) % cycle + cycle) % cycle : 0;
		return new BasicStroke(number(style, 0), style.getArrayElement(1).asInt(), style.getArrayElement(2).asInt(),
				Math.max(1, number(style, 3)), cycle > 0 ? dash : null, offset);
	}

	static Paint brush(Value style) {
		if (style.isNumber()) return new Color(style.asInt(), true);
		Value coords = style.getArrayElement(0), stops = style.getArrayElement(1);
		boolean radial = coords.getArraySize() == 6;
		float x = number(coords, 0), y = number(coords, 1);
		float x2 = number(coords, radial ? 3 : 2), y2 = number(coords, radial ? 4 : 3);
		float r = radial ? number(coords, 2) : 0, r2 = radial ? number(coords, 5) : 0;
		if (stops.getArraySize() == 0 || (x == x2 && y == y2 && r == r2)) return TRANSPARENT;

		// Keep adjacent samples at coincident stops so hard edges survive Java2D's
		// strictly increasing fraction requirement.
		var colors = new TreeMap<Float, Color>();
		for (int i = 0; i < stops.getArraySize(); i++) {
			Value stop = stops.getArrayElement(i);
			float fraction = number(stop, 0);
			if (radial && r != r2) fraction = (r + (r2 - r) * fraction) / Math.max(r, r2);
			var previous = colors.put(fraction, new Color(stop.getArrayElement(1).asInt(), true));
			if (previous != null && fraction > 0) colors.putIfAbsent(Math.nextDown(fraction), previous);
		}
		if (colors.size() == 1) return colors.firstEntry().getValue();
		float[] fractions = new float[colors.size()];
		int i = 0;
		for (float f : colors.keySet()) fractions[i++] = f;
		Color[] palette = colors.values().toArray(Color[]::new);
		if (!radial) return new LinearGradientPaint(x, y, x2, y2, fractions, palette);
		if (r == r2) return TRANSPARENT;
		var start = new Point2D.Float(x, y);
		var end = new Point2D.Float(x2, y2);
		return new RadialGradientPaint(r < r2 ? end : start, Math.max(r, r2), r < r2 ? start : end,
				fractions, palette, RadialGradientPaint.CycleMethod.NO_CYCLE);
	}

	private static TextLayout layout(Value style, String text) {
		var font = new Font(style.getArrayElement(0).asString(), style.getArrayElement(2).asInt(), 1)
				.deriveFont(number(style, 1));
		return new TextLayout(text, font, FONT_CONTEXT);
	}

	private static float left(Value style, TextLayout layout) {
		return switch (style.getArrayElement(3).asString()) {
			case "end", "right" -> -layout.getAdvance();
			case "center" -> -layout.getAdvance() / 2;
			default -> 0;
		};
	}

	private static float baseline(Value style, TextLayout layout) {
		return switch (style.getArrayElement(4).asString()) {
			case "top" -> layout.getAscent();
			case "hanging" -> layout.getAscent() * 0.8f;
			case "middle" -> (layout.getAscent() - layout.getDescent()) / 2;
			case "ideographic", "bottom" -> -layout.getDescent();
			default -> 0;
		};
	}

	static ProxyArray measure(Value style, String text) {
		var layout = layout(style, text.isEmpty() ? " " : text);
		var bounds = layout.getBounds();
		float x = left(style, layout), y = baseline(style, layout);
		return ProxyArray.fromArray(text.isEmpty() ? 0 : layout.getAdvance(),
				text.isEmpty() ? 0 : -x - bounds.getMinX(), text.isEmpty() ? 0 : x + bounds.getMaxX(),
				-y - bounds.getMinY(), y + bounds.getMaxY(), layout.getAscent() - y, layout.getDescent() + y);
	}

	static void text(Graphics2D g, Value style, String text, double x, double y, double maxWidth, boolean stroke) {
		if (text.isEmpty()) return;
		var layout = layout(style, text);
		g.translate(x, y);
		if (layout.getAdvance() > maxWidth) g.scale(maxWidth / layout.getAdvance(), 1);
		g.translate(left(style, layout), baseline(style, layout));
		if (stroke) g.draw(layout.getOutline(null));
		else layout.draw(g, 0, 0);
	}
}
