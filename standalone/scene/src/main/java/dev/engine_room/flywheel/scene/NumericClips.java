package dev.engine_room.flywheel.scene;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;

import com.elfmcys.ysm.model.PlayerAsset;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.engine_room.flywheel.api.render.ModelData;

/** A bounded subset of local Bedrock animation data. No controller, expression or event execution. */
final class NumericClips {
	private static final Set<String> FIELDS = Set.of("animation_length", "loop", "bones", "timeline");
	private static final Pattern KEY_TIME = Pattern.compile("[0-9]+(\\.[0-9]+)?");
	private static final Pattern BIND_FLAG = Pattern.compile("\\s*v\\.field_bind_pose\\s*=\\s*([01])\\s*;\\s*");
	private static final int MAX_KEYS = 65_536;

	private NumericClips() {}

	static Map<String, Clip> load(Path root, JsonObject manifest, Map<String, Integer> slots) throws IOException {
		var player = manifest.getAsJsonObject("files").getAsJsonObject("player");
		if (!player.has("animation")) return Map.of();
		if (!player.get("animation").isJsonObject()) {
			System.err.println("YSM: expected an animation file map, using presets only");
			return Map.of();
		}
		var files = player.getAsJsonObject("animation");
		var clips = new LinkedHashMap<String, Clip>();
		for (String group : new String[]{"main", "extra"}) {
			var file = files.get(group);
			if (file == null) continue;
			if (!file.isJsonPrimitive() || !file.getAsJsonPrimitive().isString())
				throw new IOException("Expected a relative YSM animation file for " + group);
			byte[] bytes = PlayerAsset.readLocal(root, file.getAsString(), 8 << 20);
			var document = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8));
			if (!document.isJsonObject() || !document.getAsJsonObject().has("animations")
					|| !document.getAsJsonObject().get("animations").isJsonObject())
				throw new IOException("Missing animation map in " + group);
			var animations = document.getAsJsonObject().getAsJsonObject("animations");
			if (animations.size() > 512) throw new IOException("Too many YSM animations in " + group);
			for (var entry : animations.entrySet()) {
				String name = entry.getKey();
				if (name.length() > 128 || !name.matches("[a-zA-Z0-9_.:/-]+")) {
					System.err.println("YSM: skipped invalid clip name in " + group);
					continue;
				}
				String id = "ysm:" + group + ":" + name;
				try {
					clips.put(id, compile(object(entry.getValue()), slots, group.equals("extra")));
				} catch (IllegalArgumentException e) {
					System.err.println("YSM: skipped " + id + " (" + e.getMessage() + ")");
				}
			}
		}
		return Collections.unmodifiableMap(clips);
	}

	record Clip(float length, boolean loop, boolean bindPose, Track[] tracks) {
		/** Add local transforms to a fresh rest pose. All arrays are shared read-only between instances. */
		void sample(ByteBuffer locals, float seconds) {
			if (!Float.isFinite(seconds) || seconds < 0) throw new IllegalArgumentException("Invalid clip time");
			float t = loop ? seconds % length : Math.min(seconds, length);
			for (var track : tracks) track.add(locals, t);
		}
	}

	private static Clip compile(JsonObject clip, Map<String, Integer> slots, boolean extra) {
		if (!FIELDS.containsAll(clip.keySet())) throw new IllegalArgumentException("unsupported clip fields");
		float length = number(clip.get("animation_length"));
		if (length <= 0 || length > 86400) throw new IllegalArgumentException("invalid animation length");
		var loop = clip.get("loop");
		if (loop != null && (!loop.isJsonPrimitive() || !loop.getAsJsonPrimitive().isBoolean()))
			throw new IllegalArgumentException("expected boolean loop");
		boolean bind = extra && clip.has("timeline") && bindPose(object(clip.get("timeline")));
		if (!extra && clip.has("timeline")) throw new IllegalArgumentException("unsupported main timeline");
		var tracks = new ArrayList<Track>();
		int budget = MAX_KEYS;
		for (var joint : object(clip.get("bones")).entrySet()) {
			var slot = slots.get(joint.getKey());
			if (slot == null) throw new IllegalArgumentException("unknown bone");
			for (var channel : object(joint.getValue()).entrySet()) {
				boolean rotation = channel.getKey().equals("rotation");
				if (!rotation && !channel.getKey().equals("position"))
					throw new IllegalArgumentException("unsupported bone channel");
				var data = channel.getValue();
				int count = data.isJsonArray() ? 1 : object(data).size();
				if (count < 1 || count > budget) throw new IllegalArgumentException("invalid key count");
				budget -= count;
				Track track = track(slot * ModelData.LOCAL_BYTES, rotation, data, length, count);
				if (track != null) tracks.add(track);
			}
		}
		return new Clip(length, loop != null && loop.getAsBoolean(), bind, tracks.toArray(Track[]::new));
	}

	// Recognize one static flag at t=0. Never execute the timeline as code.
	private static boolean bindPose(JsonObject timeline) {
		if (timeline.size() == 1) {
			var entry = timeline.entrySet().iterator().next();
			var value = entry.getValue();
			if (time(entry.getKey()) == 0 && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) {
				var flag = BIND_FLAG.matcher(value.getAsString());
				if (flag.matches()) return flag.group(1).equals("1");
			}
		}
		throw new IllegalArgumentException("unsupported timeline");
	}

	private static JsonObject object(JsonElement element) {
		if (element == null || !element.isJsonObject()) throw new IllegalArgumentException("expected object");
		return element.getAsJsonObject();
	}

	private static float number(JsonElement element) {
		if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber())
			throw new IllegalArgumentException("expected numeric value");
		float value = element.getAsFloat();
		if (!Float.isFinite(value) || Math.abs(value) > 1_000_000)
			throw new IllegalArgumentException("invalid numeric value");
		return value;
	}

	private static float time(String key) {
		if (key.length() > 32 || !KEY_TIME.matcher(key).matches()) throw new IllegalArgumentException("invalid key time");
		return Float.parseFloat(key);
	}

	private static Track track(int base, boolean rotation, JsonElement data, float length, int count) {
		var keys = new TreeMap<Float, JsonElement>();
		if (data.isJsonArray()) keys.put(0f, data);
		else for (var key : object(data).entrySet()) {
			float t = time(key.getKey());
			if (t > length || keys.put(t, key.getValue()) != null)
				throw new IllegalArgumentException("key outside clip or duplicate time");
		}
		float[] times = new float[count], values = new float[count * 3];
		float factor = rotation ? (float) (Math.PI / 180) : 1f / 16;
		boolean nonzero = false;
		int i = 0;
		for (var key : keys.entrySet()) {
			times[i] = key.getKey();
			var value = key.getValue();
			if (!value.isJsonArray() || value.getAsJsonArray().size() != 3)
				throw new IllegalArgumentException("expected vector of three numbers");
			for (int j = 0; j < 3; j++) {
				float v = number(value.getAsJsonArray().get(j));
				nonzero |= v != 0;
				values[3 * i + j] = v * (j == 0 || (rotation && j == 1) ? -factor : factor);
			}
			i++;
		}
		return nonzero ? new Track(base + (rotation ? 0 : 16), times, values) : null;
	}

	/** Hold the first and last keys outside their interval. Sampling allocates no per-frame objects. */
	private record Track(int offset, float[] times, float[] values) {
		void add(ByteBuffer locals, float t) {
			int index = Arrays.binarySearch(times, t);
			int lo = index >= 0 ? index : Math.max(0, -index - 2);
			int hi = index >= 0 ? index : Math.min(times.length - 1, -index - 1);
			float f = lo == hi ? 0 : (t - times[lo]) / (times[hi] - times[lo]);
			for (int i = 0; i < 3; i++) {
				float a = values[3 * lo + i], b = values[3 * hi + i];
				int pos = offset + i * Float.BYTES;
				locals.putFloat(pos, locals.getFloat(pos) + (a + f * (b - a)));
			}
		}
	}
}
