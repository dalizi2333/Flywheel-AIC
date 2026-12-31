package dev.flywheelui.gl;

import java.util.function.Supplier;

import dev.flywheelui.api.UiFrame;

/** A draw sink for the GL canvas or the CPU-only preparation of an immutable frame. */
public interface PageTarget {
	void box(UiFrame.Box box, PageCanvas.Clip clip);

	void tile(Object key, int x, int y, int w, int h, int argb, PageCanvas.Clip clip,
			Supplier<byte[]> raster, boolean rgba);
}
