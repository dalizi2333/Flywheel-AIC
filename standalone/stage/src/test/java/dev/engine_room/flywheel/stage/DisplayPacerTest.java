package dev.engine_room.flywheel.stage;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class DisplayPacerTest {
	@Test void defaultAndExplicitSync() {
		var d = DisplaySettings.DEFAULTS;
		assertEquals(1,DisplayPacer.interval(d));
		assertEquals(60,DisplayPacer.limit(d,165,true));
		assertEquals(15,DisplayPacer.limit(d,165,false));
		assertEquals(0,DisplayPacer.limit(new DisplaySettings("vsync",0,30),144,true));
		assertEquals(0,DisplayPacer.interval(new DisplaySettings("off",60,15)));
		assertEquals(0,DisplayPacer.limit(new DisplaySettings("off",0,60),165,true));
		assertEquals(30,DisplayPacer.limit(new DisplaySettings("off",30,60),60,false));
	}

	@Test void vrrMarginRespectsLowerUserCapAndMonitorChange() {
		var v = new DisplaySettings("vrr",0,15);
		assertEquals(1,DisplayPacer.interval(v));
		assertEquals(162,DisplayPacer.limit(v,165,true));
		assertEquals(57,DisplayPacer.limit(v,60,true));
		assertEquals(60,DisplayPacer.limit(v,0,true));
		assertEquals(15,DisplayPacer.limit(v,165,false));
		assertEquals(90,DisplayPacer.limit(new DisplaySettings("vrr",90,30),144,true));
	}

	@Test void signedMonitorCoordinatesAndNoOverlap() {
		assertEquals(400L*540,DisplayPacer.area(-400,0,960,540,-1920,0,1920,1080));
		assertEquals(560L*540,DisplayPacer.area(-400,0,960,540,0,0,2560,1600));
		assertEquals(0,DisplayPacer.area(-960,-10,960,540,0,0,1920,1080));
		assertEquals(0,DisplayPacer.area(0,0,960,540,2000,1800,1920,1080));
	}
}
