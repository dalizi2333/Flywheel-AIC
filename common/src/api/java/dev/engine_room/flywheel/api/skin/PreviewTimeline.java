package dev.engine_room.flywheel.api.skin;

/** A card owns its timeline. Sample with monotonic nanoseconds only while the card is visible. */
public final class PreviewTimeline {
	public record Sample(long step, double seconds, float entrance, float hover, float focus) {}
	private long step;
	private long last;
	private double seconds;
	private float hover;
	private float focus;

	/** Null means reuse the cached target. Focus and hover fade independently on both edges. */
	public Sample advance(long now, boolean hovered, boolean focused) {
		long delta = step == 0 ? 0 : Math.max(0, now - last);
		float h = hovered ? 1 : 0;
		float f = focused ? 1 : 0;
		boolean active = seconds < 0.55 || hovered || focused || h != hover || f != focus;
		if (step != 0 && delta < 1_000_000_000L / (active ? 30 : 12)) return null;
		last = now;
		float dt = Math.min(0.1f, delta / 1_000_000_000f);
		seconds += dt;
		hover = approach(hover, h, dt * 6);
		focus = approach(focus, f, dt * 5);
		float t = (float) Math.min(1, seconds / 0.55);
		return new Sample(++step, seconds, t * t * (3 - 2 * t), hover, focus);
	}

	private static float approach(float from, float to, float amount) {
		return from < to ? Math.min(from + amount, to) : Math.max(from - amount, to);
	}
}
