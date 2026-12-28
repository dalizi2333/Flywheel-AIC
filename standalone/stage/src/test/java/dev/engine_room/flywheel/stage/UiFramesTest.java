package dev.engine_room.flywheel.stage;

import static dev.engine_room.flywheel.stage.Stage.H;
import static dev.engine_room.flywheel.stage.Stage.W;
import static org.junit.jupiter.api.Assertions.*;

import java.awt.Rectangle;
import java.nio.ByteBuffer;

import org.junit.jupiter.api.Test;

import dev.engine_room.flywheel.cef.WebLayer.Frame;

final class UiFramesTest {
	// Include a prefix to exercise callback buffer positions distinct from the surface origin.
	private final ByteBuffer surface = ByteBuffer.allocate(W * H * 4 + 7).position(7);

	private void pixel(int x, int y, int bgra) {
		surface.putInt(surface.position() + (y * W + x) * 4, bgra);
	}

	private Frame frame(Rectangle... bounds) {
		return new Frame(W, H, surface.asReadOnlyBuffer(), bounds);
	}

	private static void bounds(UiFrames.Patch p, int x, int y, int w, int h) {
		assertNotNull(p);
		assertEquals(x, p.x());
		assertEquals(y, p.y());
		assertEquals(w, p.width());
		assertEquals(h, p.height());
		assertTrue(p.pixels().isDirect());
		assertEquals(0, p.pixels().position());
		assertEquals(w * h * 4, p.pixels().remaining());
	}

	private UiFrames initialized() {
		var box = new UiFrames();
		pixel(0, 0, 0xff);
		box.offer(frame());
		bounds(box.poll(), 0, 0, W, H);
		return box;
	}

	@Test void startupSkipsTransparentFramesButLaterClearsAreVisible() {
		var box = new UiFrames();
		var corner = new Rectangle(W - 1, H - 1, 1, 1);
		pixel(0, 0, 0xffffff00);
		box.offer(frame(corner));
		assertNull(box.poll());
		pixel(W - 1, H - 1, 0x102030ff);
		box.offer(frame(corner));
		pixel(W - 1, H - 1, 0);
		var first = box.poll();
		bounds(first, 0, 0, W, H);
		assertEquals(0x102030ff, first.pixels().getInt(W * H * 4 - 4));
		assertNull(box.poll());
		box.offer(frame(corner));
		var clear = box.poll();
		bounds(clear, W - 1, H - 1, 1, 1);
		assertEquals(0, clear.pixels().getInt(0));
		box.offer(frame(corner));
		box.clear();
		assertNull(box.poll());
		box.offer(frame(corner));
		assertNull(box.poll());
		pixel(0, 0, 0x01020304);
		box.offer(frame(corner));
		bounds(box.poll(), 0, 0, W, H);
	}

	@Test void combinesSkippedPaintsAndPacksRowsFromMostRecentCallback() {
		var box = initialized();
		pixel(12, 20, 0x102030ff);
		box.offer(frame(new Rectangle(12,20,1,1), new Rectangle(10,21,1,1)));
		pixel(12, 20, 0x203040ff);
		pixel(10, 21, 0x304050ff);
		pixel(13, 22, 0x405060ff);
		box.offer(frame(new Rectangle(13,22,1,1)));
		pixel(13, 22, 0);
		var update = box.poll();
		bounds(update, 10, 20, 4, 3);
		assertEquals(0x203040ff, update.pixels().getInt(2 * 4));
		assertEquals(0x304050ff, update.pixels().getInt(4 * 4));
		assertEquals(0x405060ff, update.pixels().getInt(11 * 4));
		box.offer(frame());
		box.offer(frame(new Rectangle(0, 0, 1, 1)));
		assertEquals(0x405060ff, update.pixels().getInt(11 * 4), "Producer overwrote the GL consumer's data");
		bounds(box.poll(), 0, 0, W, H);
		assertNull(box.poll());
	}

	@Test void missingOrMalformedDamageFallsBackToTheCompleteSurface() {
		var box = initialized();
		box.offer(new Frame(W, H, surface.asReadOnlyBuffer()));
		bounds(box.poll(), 0, 0, W, H);
		for (var invalid : new Rectangle[]{null, new Rectangle(), new Rectangle(-1, 0, 2, 1),
				new Rectangle(W-1, 0, 2, 2), new Rectangle(1, Integer.MAX_VALUE, 1, 5)}) {
			box.offer(frame(new Rectangle(2, 2, 2, 2), invalid));
			bounds(box.poll(), 0, 0, W, H);
		}
		assertThrows(IllegalArgumentException.class, () -> box.offer(new Frame(W, H, ByteBuffer.allocate(8))));
		assertNull(box.poll());
	}

	@Test void resizeDropsObsoletePaintsAndRecomputesStrideAndBounds() {
		var box = initialized();
		box.offer(frame(new Rectangle(1, 1, 3, 3)));
		box.resize(7, 4);
		assertNull(box.poll());
		box.offer(frame()); // In-flight old CEF surface
		assertNull(box.poll());
		var pixels = ByteBuffer.allocate(7 * 4 * 4);
		var corner = new Rectangle[]{new Rectangle(6, 2, 1, 2)};
		box.offer(new Frame(7, 4, pixels, corner));
		assertNull(box.poll(), "First transparent paint of resized page");
		pixels.putInt(0, 0x030405ff);
		box.offer(new Frame(7, 4, pixels, corner));
		var first = box.poll();
		bounds(first, 0, 0, 7, 4);
		assertEquals(7, first.canvasWidth());
		assertEquals(4, first.canvasHeight());
		pixels.putInt((7 * 2 + 6) * 4, 0x302010ff);
		pixels.putInt((7 * 3 + 6) * 4, 0x908070ff);
		box.offer(new Frame(7, 4, pixels, corner));
		box.resize(7, 4); // Repeated host notification must preserve pending damage.
		box.offer(frame()); // A late old paint must not overwrite new content.
		var update = box.poll();
		bounds(update, 6, 2, 1, 2);
		assertEquals(7, update.canvasWidth());
		assertEquals(4, update.canvasHeight());
		assertEquals(0x302010ff, update.pixels().getInt(0));
		assertEquals(0x908070ff, update.pixels().getInt(4));
		box.resize(W, H);
		box.offer(frame(new Rectangle(4, 3, 1, 1)));
		assertEquals(0x908070ff, update.pixels().getInt(4), "Consumer still owns the previous frame");
		bounds(box.poll(), 0, 0, W, H);
	}

	@Test void invalidSizeCannotDiscardAValidPaint() {
		var box = initialized();
		box.offer(frame());
		assertThrows(IllegalArgumentException.class, () -> box.resize(0, 1));
		assertThrows(IllegalArgumentException.class, () -> box.resize(1, -1));
		assertThrows(IllegalArgumentException.class, () -> box.resize(Integer.MAX_VALUE, 3));
		bounds(box.poll(), 0, 0, W, H);
	}

	@Test void fullUploadOverrideIgnoresValidDamage() {
		String old = System.setProperty("aic.fullUiUpload", "true");
		try {
			var box = initialized();
			box.offer(frame(new Rectangle(4, 4, 2, 2)));
			bounds(box.poll(), 0, 0, W, H);
		} finally {
			if (old == null) System.clearProperty("aic.fullUiUpload");
			else System.setProperty("aic.fullUiUpload",old);
		}
	}
}
