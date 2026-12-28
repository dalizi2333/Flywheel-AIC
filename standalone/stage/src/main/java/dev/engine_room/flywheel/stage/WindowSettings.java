package dev.engine_room.flywheel.stage;

import java.util.Set;

import com.google.gson.JsonElement;

/** Requested window mode. The host chooses an actual size for the available screen. */
record WindowSettings(boolean fullscreen, String resolution) {
	private static final Set<String> RESOLUTIONS = Set.of("auto", "960x540", "1280x720", "1600x900",
			"1920x1080", "2560x1440", "3840x2160");
	static final WindowSettings DEFAULTS = new WindowSettings(false, "auto");

	WindowSettings {
		if (resolution == null || !RESOLUTIONS.contains(resolution))
			throw new IllegalArgumentException("Unsupported window resolution");
	}

	static WindowSettings parse(JsonElement value) {
		if (!value.isJsonObject()) throw new IllegalArgumentException("Expected window settings");
		var data = value.getAsJsonObject();
		if (!data.keySet().equals(Set.of("fullscreen", "resolution"))
				|| !data.get("fullscreen").isJsonPrimitive() || !data.getAsJsonPrimitive("fullscreen").isBoolean()
				|| !data.get("resolution").isJsonPrimitive() || !data.getAsJsonPrimitive("resolution").isString())
			throw new IllegalArgumentException("Expected fullscreen and resolution");
		return new WindowSettings(data.get("fullscreen").getAsBoolean(), data.get("resolution").getAsString());
	}
}
