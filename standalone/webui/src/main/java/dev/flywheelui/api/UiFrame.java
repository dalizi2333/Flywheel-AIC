package dev.flywheelui.api;

import java.util.List;

/** A complete, immutable frame in painter order. Coordinates are logical pixels, top-left origin. */
public record UiFrame(int width, int height, float scale, List<Box> boxes) {
    public UiFrame {
        if (width <= 0 || height <= 0 || !(scale > 0) || !Float.isFinite(scale))
            throw new IllegalArgumentException("Invalid viewport");
        boxes = List.copyOf(boxes);
    }

    /** Straight 0xAARRGGBB input. The backend premultiplies once. exponent=4 for a squircle. */
    public record Box(float x, float y, float width, float height, float radius, float exponent, int argb) {
        public Box {
            if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(width)
                    || !Float.isFinite(height) || !Float.isFinite(radius) || !Float.isFinite(exponent)
                    || width < 0 || height < 0 || radius < 0 || exponent < 1)
                throw new IllegalArgumentException("Invalid box");
            radius = Math.min(radius, Math.min(width, height) / 2);
        }
    }
}
