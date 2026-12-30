import static org.lwjgl.opengl.GL43C.GL_COLOR;
import static org.lwjgl.opengl.GL43C.GL_COLOR_ATTACHMENT0;
import static org.lwjgl.opengl.GL43C.GL_FRAMEBUFFER;
import static org.lwjgl.opengl.GL43C.GL_FRAMEBUFFER_COMPLETE;
import static org.lwjgl.opengl.GL43C.GL_NO_ERROR;
import static org.lwjgl.opengl.GL43C.GL_RENDERBUFFER;
import static org.lwjgl.opengl.GL43C.GL_RGBA;
import static org.lwjgl.opengl.GL43C.GL_RGBA8;
import static org.lwjgl.opengl.GL43C.GL_UNSIGNED_INT_8_8_8_8;
import static org.lwjgl.opengl.GL43C.glBindFramebuffer;
import static org.lwjgl.opengl.GL43C.glBindRenderbuffer;
import static org.lwjgl.opengl.GL43C.glCheckFramebufferStatus;
import static org.lwjgl.opengl.GL43C.glClearBufferfv;
import static org.lwjgl.opengl.GL43C.glDeleteFramebuffers;
import static org.lwjgl.opengl.GL43C.glDeleteRenderbuffers;
import static org.lwjgl.opengl.GL43C.glFramebufferRenderbuffer;
import static org.lwjgl.opengl.GL43C.glGenFramebuffers;
import static org.lwjgl.opengl.GL43C.glGenRenderbuffers;
import static org.lwjgl.opengl.GL43C.glGetError;
import static org.lwjgl.opengl.GL43C.glReadPixels;
import static org.lwjgl.opengl.GL43C.glRenderbufferStorage;
import static org.lwjgl.opengl.GL43C.glViewport;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import dev.flywheelui.api.UiFrame;
import dev.flywheelui.api.UiFrame.Box;
import dev.flywheelui.gl.GlUiRenderer;

/** Read back a single-sample target including the guard pixels around a nonzero viewport. */
final class PixelProbe {
	private static final int LEFT = 7;
	private static final int BOTTOM = 3;
	private static final int BATCH_SIZE = 4096;
	private static final int INSTANCE_BYTES = 28;
	private final GlUiRenderer renderer;
	private int width, height;
	private int[] pixels;

	private PixelProbe(GlUiRenderer renderer) {
		this.renderer = renderer;
	}

	static void run(GlUiRenderer renderer) {
		int framebuffer = glGenFramebuffers();
		int color = glGenRenderbuffers();
		try {
			glBindFramebuffer(GL_FRAMEBUFFER, framebuffer);
			glBindRenderbuffer(GL_RENDERBUFFER, color);
			glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_RENDERBUFFER, color);
			var probe = new PixelProbe(renderer);
			probe.corners();
			probe.compositing();
			probe.scaleAndResize();
			probe.batchBoundary();
			System.out.println("PASS RGBA8 corners, AA, painter order, empty frames, scale, resize and batching");
		} finally {
			glBindRenderbuffer(GL_RENDERBUFFER, 0);
			glBindFramebuffer(GL_FRAMEBUFFER, 0);
			glDeleteRenderbuffers(color);
			glDeleteFramebuffers(framebuffer);
		}
	}

	private void corners() {
		// Both radii clamp to 20. At (4.5, 4.5) the normalized offset is (0.775, 0.775).
		draw("corners", new UiFrame(144, 56, 1, List.of(
				new Box(8, 5, 60, 40, 30, 2, 0xffffffff),
				new Box(76, 5, 60, 40, 30, 4, 0xffffffff))), 2);
		for (int left : new int[]{8, 76}) {
			expect("center", left + 30, 25, 0xffffffff, 0);
			expect("outer corner", left, 5, 0, 0);
			for (int x = left + 20; x < left + 40; x++) {
				expect("straight edge", x, 5, 0xffffffff, 1);
				expect("above edge", x, 4, 0, 1);
			}
		}
		expect("circle outside", 12, 9, 0, 1);
		expect("squircle inside", 80, 9, 0xffffffff, 1);
		// Allow derivative approximation error but reject hard edges and unpremultiplied fringes.
		expect("circle AA", 13, 11, 0xa0a0a0a0, 50);
		expect("squircle AA", 78, 8, 0x50505050, 50);
	}

	private void compositing() {
		var red = new Box(2, 2, 14, 12, 0, 2, 0x80ff0000);
		var blue = new Box(9, 8, 16, 10, 0, 2, 0x800000ff);
		draw("red then blue", new UiFrame(28, 20, 1, List.of(red, blue)), 2);
		expect("red only", 2, 2, 0x80000080, 1);
		expect("blue only", 24, 17, 0x00008080, 1);
		expect("blue over red", 10, 10, 0x400080c0, 1);
		draw("blue then red", new UiFrame(28, 20, 1, List.of(blue, red)), 2);
		expect("red over blue", 10, 10, 0x800040c0, 1);

		int[] previous = pixels;
		submit("empty", new UiFrame(28, 20, 1, List.of()), 0);
		submit("zero area or alpha", new UiFrame(28, 20, 1, List.of(
				new Box(3.5f, 2, 0, 10, 5, 2, 0xffffffff),
				new Box(1, 4.5f, 12, 0, 5, 4, 0xffffffff),
				new Box(0, 0, 28, 20, 0, 2, 0x00ffffff))), 0);
		if (!Arrays.equals(pixels, previous)) {
			throw new AssertionError("Empty or degenerate draw changed host pixels");
		}
	}

	private void scaleAndResize() {
		// Rounded target is 74 x 47, but the logical box spans exactly [10.5,49.5] x [4.5,22.5].
		draw("fractional scale", new UiFrame(49, 31, 1.5f, List.of(
				new Box(7, 3, 26, 12, 0, 2, 0xffffffff))), 1);
		expect("left AA", 10, 9, 0x80808080, 5);
		expect("right AA", 49, 9, 0x80808080, 5);
		expect("top AA", 23, 4, 0x80808080, 5);
		expect("bottom AA", 23, 22, 0x80808080, 5);
		expect("square corner", 11, 5, 0xffffffff, 1);
		expect("outside", 50, 11, 0, 1);

		draw("resize", new UiFrame(52, 24, 2, List.of(
				new Box(-3, -3, 6, 6, 0, 2, 0xff1a528b),
				new Box(31, 2, 20, 20, 10, 4, 0xffabcdef))), 2);
		expect("clip inside", 0, 0, 0x1a528bff, 0);
		expect("left guard", -1, 0, 0, 0);
		expect("top guard", 0, -1, 0, 0);
		expect("scaled radius", 63, 5, 0, 1);
		expect("scaled squircle", 66, 8, 0xabcdefff, 1);
		expect("resized extent", 101, 24, 0xabcdefff, 1);
		expect("past right edge", 102, 24, 0, 1);
	}

	private void batchBoundary() {
		var marker = new Box(1, 1, 2, 2, 0, 2, 0xff00ff00);
		var boxes = new ArrayList<>(Collections.nCopies(BATCH_SIZE - 1, marker));
		boxes.add(new Box(5, 5, 4, 4, 0, 2, 0x80ff0000));
		boxes.add(new Box(5, 5, 4, 4, 0, 2, 0x800000ff));
		draw("batch boundary", new UiFrame(10, 10, 1, boxes), boxes.size());
		expect("first batch", 1, 1, 0x00ff00ff, 1);
		expect("cross-batch painter order", 7, 7, 0x400080c0, 1);
	}

	private void draw(String name, UiFrame frame, int instances) {
		width = Math.round(frame.width() * frame.scale());
		height = Math.round(frame.height() * frame.scale());
		glRenderbufferStorage(GL_RENDERBUFFER, GL_RGBA8, width + 2 * LEFT, height + 2 * BOTTOM);
		if (glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) {
			throw new AssertionError("Incomplete RGBA8 target");
		}
		glViewport(LEFT, BOTTOM, width, height);
		glClearBufferfv(GL_COLOR, 0, new float[4]);
		submit(name, frame, instances);
	}

	private void submit(String name, UiFrame frame, int instances) {
		renderer.draw(frame);
		int calls = renderer.lastDrawCalls();
		long bytes = renderer.lastUploadBytes();
		System.out.printf("%s %dx%d, draws=%d, instance bytes=%d%n", name, width, height, calls, bytes);
		if (calls != Math.ceilDiv(instances, BATCH_SIZE) || bytes != instances * INSTANCE_BYTES) {
			throw new AssertionError(name + " unexpected submission for " + instances + " instances");
		}
		int stride = width + 2 * LEFT;
		int rows = height + 2 * BOTTOM;
		pixels = new int[stride * rows];
		glReadPixels(0, 0, stride, rows, GL_RGBA, GL_UNSIGNED_INT_8_8_8_8, pixels);
		int error = glGetError();
		if (error != GL_NO_ERROR) {
			throw new AssertionError(name + " GL error 0x" + Integer.toHexString(error));
		}
	}

	// Input is top-left physical pixels relative to the viewport. Readback is bottom-up RGBA.
	private void expect(String name, int x, int y, int rgba, int tolerance) {
		int actual = pixels[(BOTTOM + height - 1 - y) * (width + 2 * LEFT) + LEFT + x];
		for (int shift = 0; shift < 32; shift += 8) {
			if (Math.abs(((actual >>> shift) & 255) - ((rgba >>> shift) & 255)) > tolerance) {
				throw new AssertionError("%s (%d,%d) expected RGBA %08x ±%d, got %08x"
						.formatted(name, x, y, rgba, tolerance, actual));
			}
		}
	}
}
