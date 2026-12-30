package dev.flywheelui.web;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import dev.flywheelui.api.UiFrame;
import dev.flywheelui.gl.PageCanvas;
import dev.flywheelui.gl.PageTarget;

/** CPU-side rasterization. The render thread receives value objects and read-only tile bytes. */
final class PreparedFrame implements PageTarget {
	private static final int MAX_BYTES = PageCanvas.SIZE * PageCanvas.SIZE * 4;
	private final List<WebPage.Command> logical;
	private final float scale;
	private final Map<Object, byte[]> pixels = new HashMap<>();
	private final List<WebPage.Command> ready = new ArrayList<>();
	private Map<Object, byte[]> previous;
	private int bytes;
	private PageTrace trace;

	PreparedFrame(List<WebPage.Command> source, TextRuns fonts, float scale, PreparedFrame last, PageTrace trace) {
		this.trace = trace;
		this.logical = List.copyOf(source);
		this.scale = scale;
		previous = last == null ? Map.of() : last.pixels;
		for (var command : logical) {
			command.paint(this, fonts, scale);
			if (bytes > MAX_BYTES) {
				// Large pages still use the normal tiled atlas path with mid-frame flushes.
				pixels.clear();
				ready.clear();
				break;
			}
		}
		previous = null;
		this.trace = null;
	}

	@Override
	public void box(UiFrame.Box box, PageCanvas.Clip clip) {
		ready.add((target, fonts, density) -> target.box(box, clip));
	}

	@Override
	public void tile(Object key, int x, int y, int w, int h, int argb, PageCanvas.Clip clip,
			Supplier<byte[]> raster, boolean rgba) {
		if (w < 1 || h < 1 || w > PageCanvas.SIZE || h > PageCanvas.SIZE)
			throw new IllegalArgumentException("Oversized atlas tile");
		if (bytes > MAX_BYTES) return;
		if (!pixels.containsKey(key)) {
			bytes += w * h * (rgba ? 4 : 1);
			if (bytes > MAX_BYTES) return;
			var prior = previous.get(key);
			if (prior == null) {
				long start = trace == null ? 0 : System.nanoTime();
				prior = raster.get();
				if (trace != null) trace.rasterized(start, rgba);
			}
			pixels.put(key, prior);
		}
		byte[] data = pixels.get(key);
		ready.add((target, fonts, density) -> target.tile(key, x, y, w, h, argb, clip, () -> data, rgba));
	}

	void paint(PageCanvas target, TextRuns fonts, float density) {
		// A resize can reach the host while the JS worker still owns the previous size.
		var commands = scale == density && bytes <= MAX_BYTES ? ready : logical;
		for (var command : commands) command.paint(target, fonts, density);
	}
}
