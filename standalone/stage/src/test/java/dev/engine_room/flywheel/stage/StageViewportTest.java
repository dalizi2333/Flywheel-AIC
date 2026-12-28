package dev.engine_room.flywheel.stage;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class StageViewportTest {
	@Test void nativePanelWithBars() {
		var p = StageViewport.fit(2560,1600,2560,1600);
		assertEquals(80,p.top());
		assertEquals(1440,p.height());
		assertFalse(p.map(100,79.99,2560,1440).inside());
		assertEquals(new StageViewport.Point(0,0),p.map(0,80,2560,1440));
		assertEquals(new StageViewport.Point(959,539),p.map(2559.99,1519.99,960,540));
		assertFalse(p.map(100,1520,2560,1440).inside());
	}

	@Test void highDpiAndWideWindowUseTheirOwnScales() {
		var p = StageViewport.fit(1280,800,2560,1600);
		assertEquals(new StageViewport.Point(1280,720),p.map(640,400,2560,1440));
		assertEquals(new StageViewport.Point(480,270),p.map(640,400,960,540));
		assertFalse(p.map(100,39.99,960,540).inside());
		var wide = StageViewport.fit(1680,720,2520,1080);
		assertEquals(300,wide.left());
		assertEquals(new StageViewport.Point(0,0),wide.map(200,0,1920,1080));
		assertFalse(wide.map(199.99,0,1920,1080).inside());
		assertFalse(wide.map(1480,0,1920,1080).inside());
	}

	@Test void fractionalDpiAsymmetricAndEmptySurfaces() {
		var p = StageViewport.fit(1000,801,1250,1001);
		assertEquals(149,p.top());
		assertEquals(703,p.height());
		assertFalse(p.map(-.00001,190,960,540).inside());
		assertFalse(p.map(Double.NaN,0,960,540).inside());
		assertFalse(StageViewport.fit(0,0,0,0).map(0,0,960,540).inside());
		assertFalse(StageViewport.fit(96,54,0,54).valid());
	}
}
