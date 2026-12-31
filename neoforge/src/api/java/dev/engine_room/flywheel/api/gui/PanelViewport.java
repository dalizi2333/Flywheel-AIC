package dev.engine_room.flywheel.api.gui;

/** The GUI projection and MouseHandler use different divisors at fractional window sizes. */
record PanelViewport(int width, int height, int guiWidth, int guiHeight, int guiScale,
		int left, int top, int pixelsWide, int pixelsHigh, float scale) {
	static PanelViewport fit(int width, int height, int guiWidth, int guiHeight, int guiScale, int cssWidth, int cssHeight) {
		int w = Math.max(1, width);
		int h = Math.max(1, height);
		float scale = Math.min((float) w / cssWidth, (float) h / cssHeight);
		int pw = Math.max(1, Math.round(cssWidth * scale));
		int ph = Math.max(1, Math.round(cssHeight * scale));
		return new PanelViewport(w, h, Math.max(1, guiWidth), Math.max(1, guiHeight), guiScale,
				(w - pw) / 2, (h - ph) / 2, pw, ph, scale);
	}

	int guiX(double x) {
		return (int) Math.round((left + x * scale) / guiScale);
	}

	int guiY(double y) {
		return (int) Math.round((top + y * scale) / guiScale);
	}

	float pageX(double x) {
		return (float) ((x * width / guiWidth - left) / scale);
	}

	float pageY(double y) {
		return (float) ((y * height / guiHeight - top) / scale);
	}
}
