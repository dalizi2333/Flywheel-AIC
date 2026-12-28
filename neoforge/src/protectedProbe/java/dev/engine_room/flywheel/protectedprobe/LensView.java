package dev.engine_room.flywheel.protectedprobe;

/** Observer positions relative to the stationary holder. The last view restores the original framing. */
enum LensView {
	FRONT(0, -6, 0, 7), RIGHT(2.5, 0, 90, 16), NEAR(0, -2.5, 0, 16),
	LEFT(-2.5, 0, -90, 16), RETURN(0, -6, 0, 7);

	final double x, z;
	final int yaw, pitch;

	LensView(double x, double z, int yaw, int pitch) {
		this.x = x;
		this.z = z;
		this.yaw = yaw;
		this.pitch = pitch;
	}

	String request() {
		return "bench.view." + name();
	}
}
