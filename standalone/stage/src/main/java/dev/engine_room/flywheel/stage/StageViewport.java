package dev.engine_room.flywheel.stage;

import static org.lwjgl.opengl.GL43C.*;

/** A 16:9 picture in framebuffer pixels. All rectangles here have a top-left origin. */
record StageViewport(int windowWidth, int windowHeight, int framebufferWidth, int framebufferHeight,
		int left, int top, int width, int height) {
	record Point(int x, int y) {
		static final Point OUT = new Point(-1,-1);
		boolean inside() { return x >= 0 && y >= 0; }
	}

	static StageViewport fit(int winW, int winH, int fbW, int fbH) {
		int w = Math.min(fbW, (int)Math.round(fbH * 16.0 / 9));
		int h = Math.min(fbH, (int)Math.round(fbW * 9.0 / 16));
		return new StageViewport(winW,winH,fbW,fbH,(fbW-w)/2,(fbH-h)/2,w,h);
	}

	boolean valid() { return windowWidth > 0 && windowHeight > 0 && width > 0 && height > 0; }

	Point map(double x, double y, int targetWidth, int targetHeight) {
		if (!valid() || !Double.isFinite(x) || !Double.isFinite(y)) return Point.OUT;
		double px = x * framebufferWidth/windowWidth - left;
		double py = y * framebufferHeight/windowHeight - top;
		if (px < 0 || py < 0 || px >= width || py >= height) return Point.OUT;
		return new Point(Math.min(targetWidth-1, (int)(px*targetWidth/width)),
				Math.min(targetHeight-1, (int)(py*targetHeight/height)));
	}

	void apply() {
		if (width != framebufferWidth || height != framebufferHeight) {
			glClearColor(0,0,0,1);
			glClear(GL_COLOR_BUFFER_BIT);
		}
		glViewport(left, framebufferHeight - top - height, width, height);
	}
}
