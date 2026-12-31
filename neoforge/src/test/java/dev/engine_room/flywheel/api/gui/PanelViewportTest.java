package dev.engine_room.flywheel.api.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PanelViewportTest {
	@Test
	void pillarboxAndLetterboxHaveNoInteractiveMargins() {
		var wide = PanelViewport.fit(2560, 1080, 1280, 540, 2, 960, 540);
		assertEquals(320, wide.left());
		assertEquals(0, wide.top());
		assertEquals(0, wide.pageX(160));
		assertTrue(wide.pageX(159) < 0);
		assertEquals(960, wide.pageX(1120));
		var tall = PanelViewport.fit(960, 1440, 480, 720, 2, 960, 540);
		assertEquals(450, tall.top());
		assertEquals(0, tall.pageY(225));
		assertTrue(tall.pageY(224) < 0);
		assertEquals(540, tall.pageY(495));
	}

	@Test
	void cursorUsesRoundedGuiExtentButPreviewUsesProjectionScale() {
		for (int w : new int[]{641, 853, 960, 1366, 1921, 2560}) {
			for (int h : new int[]{479, 540, 769, 1081}) {
				for (int scale = 1; scale <= 4; ++scale) {
					int gw = Math.ceilDiv(w, scale), gh = Math.ceilDiv(h, scale);
					var v = PanelViewport.fit(w, h, gw, gh, scale, 960, 540);
					for (double x : new double[]{0, 29.75, 480, 891.25, 960}) {
						double y = x * 9 / 16;
						double px = v.left() + x * v.scale(), py = v.top() + y * v.scale();
						assertEquals(x, v.pageX(px * gw / w), 0.001);
						assertEquals(y, v.pageY(py * gh / h), 0.001);
						assertEquals(px, v.guiX(x) * scale, scale / 2.0);
						assertEquals(py, v.guiY(y) * scale, scale / 2.0);
					}
				}
			}
		}
	}

	@Test
	void minimizeDoesNotCreateAnEmptyTarget() {
		var v = PanelViewport.fit(0, 0, 0, 0, 1, 960, 540);
		assertTrue(v.scale() > 0);
		assertEquals(1, v.pixelsWide());
		assertEquals(1, v.pixelsHigh());
		assertTrue(Float.isFinite(v.pageX(0)) && Float.isFinite(v.pageY(0)));
	}
}
