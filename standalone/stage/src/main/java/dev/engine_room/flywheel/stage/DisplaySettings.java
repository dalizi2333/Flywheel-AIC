package dev.engine_room.flywheel.stage;

import java.util.Set;

import com.google.gson.JsonElement;

/** Player preferences, independent of the current monitor and any temporary frame limits. */
record DisplaySettings(String sync, int fps, int backgroundFps) {
	private static final Set<String> MODES = Set.of("vsync", "vrr", "off");
	private static final Set<Integer> FOREGROUND = Set.of(0, 30, 60, 90, 120, 144, 165, 240);
	private static final Set<Integer> BACKGROUND = Set.of(15, 30, 60);
	static final DisplaySettings DEFAULTS = new DisplaySettings("vsync", 60, 15);

	DisplaySettings {
		if (sync == null || !MODES.contains(sync)) throw new IllegalArgumentException("Invalid display sync mode");
		if (!FOREGROUND.contains(fps)) throw new IllegalArgumentException("Invalid frame limit");
		if (!BACKGROUND.contains(backgroundFps)) throw new IllegalArgumentException("Invalid background frame limit");
	}

	static DisplaySettings parse(JsonElement value) {
		if (!value.isJsonObject()) throw new IllegalArgumentException("Expected display settings");
		var data = value.getAsJsonObject();
		if (!data.keySet().equals(Set.of("sync", "fps", "backgroundFps"))
				|| !data.get("sync").isJsonPrimitive() || !data.getAsJsonPrimitive("sync").isString())
			throw new IllegalArgumentException("Expected sync, fps and backgroundFps");
		return new DisplaySettings(data.get("sync").getAsString(), limit(data.get("fps")), limit(data.get("backgroundFps")));
	}

	private static int limit(JsonElement value) {
		if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber())
			throw new IllegalArgumentException("Expected a numeric frame limit");
		try {
			return value.getAsBigDecimal().intValueExact();
		} catch (ArithmeticException e) {
			throw new IllegalArgumentException("Expected an integer frame limit", e);
		}
	}
}
