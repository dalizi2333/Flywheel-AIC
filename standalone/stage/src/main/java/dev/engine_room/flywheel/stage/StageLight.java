package dev.engine_room.flywheel.stage;

import java.util.List;
import com.google.gson.JsonObject;

/** Linear RGB. Light direction points toward the source, in screen right, up, viewer axes. */
record StageLight(List<Float> direction, List<Float> radiance, float ambient, boolean pbr) {
	static final StageLight SUN = new StageLight(List.of(.64f,.52f,.74f), List.of(2.4f,1.95f,1.45f),.45f,true);
	static final StageLight DUSK = new StageLight(List.of(-.8f,.32f,.60f), List.of(1.30f,1.94f,3.25f),.32f,true);

	StageLight {
		if (direction == null || direction.size() != 3 || radiance == null || radiance.size() != 3)
			throw new IllegalArgumentException("Expected three direction and radiance components");
		for (Float v : radiance)
			if (v == null || !Float.isFinite(v) || v < 0 || v > 64)
				throw new IllegalArgumentException("Expected linear radiance in [0,64]");
		if (!Float.isFinite(ambient) || ambient < 0 || ambient > 4)
			throw new IllegalArgumentException("Expected ambient in [0,4]");
		for (Float v : direction)
			if (v == null || !Float.isFinite(v)) throw new IllegalArgumentException("Expected a finite direction");
		double length = Math.hypot(Math.hypot(direction.get(0),direction.get(1)),direction.get(2));
		if (length < 1e-6) throw new IllegalArgumentException("Missing light direction");
		direction = List.of((float)(direction.get(0)/length), (float)(direction.get(1)/length), (float)(direction.get(2)/length));
		radiance = List.copyOf(radiance);
	}

	StageLight enabled(boolean value) {
		return value == pbr ? this : new StageLight(direction, radiance, ambient, value);
	}

	StageLight with(JsonObject args) {
		return new StageLight(vector(args,"direction",direction),vector(args,"radiance",radiance),
				args.has("ambient") ? args.get("ambient").getAsFloat() : ambient,
				args.has("pbr") ? args.get("pbr").getAsBoolean() : pbr);
	}

	private static List<Float> vector(JsonObject args, String key, List<Float> fallback) {
		if (!args.has(key)) return fallback;
		var vector = args.getAsJsonArray(key);
		if (vector.size() != 3) throw new IllegalArgumentException("Expected three components");
		return List.of(vector.get(0).getAsFloat(),vector.get(1).getAsFloat(),vector.get(2).getAsFloat());
	}
}
