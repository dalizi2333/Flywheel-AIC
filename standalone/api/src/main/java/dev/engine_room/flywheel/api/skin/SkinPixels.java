package dev.engine_room.flywheel.api.skin;

/** Immutable row-major ARGB8. Color is sRGB, material channels are raw linear data. */
public final class SkinPixels {
	public static final int LIMIT = 256;
	private final int width;
	private final int height;
	private final int[] pixels;

	public SkinPixels(int width, int height, int[] argb) {
		if (pixelCount(width, height) != argb.length) throw new IllegalArgumentException("Mismatched skin size");
		this.width = width;
		this.height = height;
		pixels = argb.clone();
	}

	public static int pixelCount(int width, int height) {
		if (width <= 0 || height <= 0 || width > LIMIT || height > LIMIT) throw new IllegalArgumentException("Invalid skin dimensions");
		return width * height;
	}

	public int width() { return width; }
	public int height() { return height; }
	public int argb(int x, int y) { return pixels[width * y + x]; }
}
