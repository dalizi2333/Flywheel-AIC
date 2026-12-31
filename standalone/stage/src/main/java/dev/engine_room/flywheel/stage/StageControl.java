package dev.engine_room.flywheel.stage;

import static dev.engine_room.flywheel.stage.StageProject.JSON;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

/** One bounded mailbox for both debug transports. Neither runs JS or touches GL directly. */
final class StageControl implements AutoCloseable {
	private static DebugMcp.Tool tool(String name, String description, String properties, String required) {
		var schema = JsonParser.parseString("""
				{"type":"object","additionalProperties":false,"properties":{%s},"required":[%s]}
				""".formatted(properties, required)).getAsJsonObject();
		return new DebugMcp.Tool(name, description, schema);
	}

	static final List<DebugMcp.Tool> TOOLS = List.of(
			tool("state", "Inspect source paths, current dialogue, canvas, actors and their poses, expressions and items.", "", ""),
			tool("actor", "Inspect an actor by ID or preview a listed pose, physics, expression, equipment or foot placement. Does not write files.",
					"""
					"id":{"type":"string"},"pose":{"type":"string"},"expression":{"type":"string"},"equipment":{"type":"string"},
					"physics":{"type":"boolean"},
					"placement":{"type":"object","additionalProperties":false,"required":["x","y","height","yaw"],"properties":{
					"x":{"type":"number"},"y":{"type":"number"},"height":{"type":"number","exclusiveMinimum":0},"yaw":{"type":"number"}}}
					""", "\"id\""),
			tool("next", "Advance a line without choices.", "", ""),
			tool("choose", "Select a zero-based dialogue option.", "\"index\":{\"type\":\"integer\",\"minimum\":0}", "\"index\""),
			tool("back", "Replay to the previous dialogue using local files.", "", ""),
			tool("pause", "Set the animation clock to paused or running.", "\"paused\":{\"type\":\"boolean\"}", "\"paused\""),
			tool("reload", "Re-read the local project after editing and replay prior choices.", "", ""),
			tool("restart", "Re-read the local project and start at the first line.", "", ""));

	private static final String PAGE = "\"limit\":{\"type\":\"integer\",\"minimum\":1,\"maximum\":200},\"offset\":{\"type\":\"integer\",\"minimum\":0}";
	static final List<DebugMcp.Tool> LIBRARY = List.of(
			tool("lighting", "Preview a shared directional light (right, up, toward viewer) and linear RGB. Reset follows the story.",
					"""
					"direction":{"type":"array","minItems":3,"maxItems":3,"items":{"type":"number"}},
					"radiance":{"type":"array","minItems":3,"maxItems":3,"items":{"type":"number","minimum":0,"maximum":64}},
					"ambient":{"type":"number","minimum":0,"maximum":4},"pbr":{"type":"boolean"},"reset":{"type":"boolean"}
					""", ""),
			tool("ui_filter", "Inspect or preview the Flywheel UI filter. Mode 0 bypasses it. Reset restores page settings.",
					"""
					"mode":{"type":"integer","minimum":0,"maximum":255},"strength":{"type":"number","minimum":0,"maximum":1},
					"reset":{"type":"boolean"}
					""", ""),
			tool("reload_shaders", "Recompile actor, scene and UI shaders without restarting the story. Check diagnostic.", "", ""),
			tool("search_text", "Search localised dialogue by substring. Returns chapter, line ID, speaker and optional WAV path.",
					"\"query\":{\"type\":\"string\"}," + PAGE, "\"query\""),
			tool("history", "Read recent lines and unlocked achievements, newest first.", PAGE, ""),
			tool("replay_voice", "Replay this line's recording when available in the window.", "", ""));

	static List<DebugMcp.Tool> available(StageProject project) {
		if (!project.game()) return TOOLS;
		var all = new java.util.ArrayList<DebugMcp.Tool>();
		for (var t : TOOLS) if (!project.menu() || t.name().equals("state") || t.name().equals("reload")) all.add(t);
		for (var t : LIBRARY) {
			if (t.name().equals("replay_voice") && project.menu()) continue;
			if ((t.name().equals("reload_shaders") || t.name().equals("ui_filter")) && !project.graphical()) continue;
			all.add(t);
		}
		all.addAll(project.tools());
		return List.copyOf(all);
	}

	private volatile List<DebugMcp.Tool> current;
	private int revision = -1;
	private final StageProject project;
	private final ArrayBlockingQueue<FutureTask<JsonElement>> queue = new ArrayBlockingQueue<>(32);
	private final DebugMcp mcp;
	private volatile boolean closed;

	StageControl(StageProject project, boolean console, int port) throws IOException {
		this.project = project;
		current = available(project);
		mcp = port < 0 ? null : new DebugMcp(port, current, this::call);
		if (mcp != null) System.out.println("STAGE_MCP " + mcp.url());
		if (console) {
			System.out.println("STAGE_CONSOLE  help | state | reload | quit    (help lists current page tools)");
			Thread.ofPlatform().daemon().name("Stage console").start(this::readConsole);
		}
	}

	private void readConsole() {
		var in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
		try {
			for (String line; !closed && (line = in.readLine()) != null;) {
				if (line.isBlank()) continue;
				try {
					var parts = line.strip().split("\\s+", 2);
					String name = parts[0];
					if ("help".equals(name)) {
						System.out.println(JSON.toJson(current));
						continue;
					}
					var args = new JsonObject();
					if (parts.length == 2) {
						var value = JsonParser.parseString(parts[1]);
						if (value.isJsonObject()) args = value.getAsJsonObject();
						else if (name.equals("choose")) args.add("index", value);
						else if (name.equals("pause")) args.add("paused", value);
						else throw new IllegalArgumentException("Expected a JSON object");
					}
					System.out.println(call(name, args));
					if (name.equals("quit")) return;
				} catch (RuntimeException e) {
					System.out.println(JSON.toJson(java.util.Map.of("error", String.valueOf(e.getMessage()))));
				}
			}
		} catch (IOException e) { System.err.println(e.getMessage()); }
	}

	private JsonElement call(String name, JsonObject args) {
		var request = current;
		var task = new FutureTask<>(() -> {
			if (request != current && !name.equals("quit") && !name.equals("state"))
				throw new IllegalStateException("Page changed. Refresh tools/list.");
			try { return execute(project, name, args); }
			finally { sync(); }
		});
		if (closed || !queue.offer(task)) throw new IllegalStateException("Stage closed or busy");
		try {
			return task.get(15, TimeUnit.SECONDS);
		} catch (ExecutionException ex) {
			throw new IllegalArgumentException(ex.getCause().getMessage(), ex.getCause());
		} catch (TimeoutException | InterruptedException ex) {
			task.cancel(false);
			if (ex instanceof InterruptedException) Thread.currentThread().interrupt();
			throw new IllegalStateException("Stage request interrupted or timed out");
		}
	}

	void sync() {
		if (revision == project.revision()) return;
		revision = project.revision();
		var next = available(project);
		if (!next.equals(current)) {
			current = next;
			if (mcp != null) mcp.updateTools(next);
		}
	}

	void drain() {
		sync();
		for (int i = 0; i < 4; i++) {
			var task = queue.poll();
			if (task == null) break;
			task.run();
		}
	}

	private static void validate(JsonObject value, JsonObject schema) {
		var props = schema.getAsJsonObject("properties");
		for (var key : schema.getAsJsonArray("required"))
			if (!value.has(key.getAsString())) throw new IllegalArgumentException("Missing " + key.getAsString());
		for (var entry : value.entrySet()) {
			String key = entry.getKey();
			if (!props.has(key)) throw new IllegalArgumentException("Unknown argument " + key);
			var type = props.getAsJsonObject(key);
			var item = entry.getValue();
			if (type.has("enum") && !type.getAsJsonArray("enum").contains(item))
				throw new IllegalArgumentException("Unknown option for " + key);
			if (type.has("properties") && item.isJsonObject()) validate(item.getAsJsonObject(), type);
			else if (type.get("type").getAsString().equals("array") && item.isJsonArray()) {
				var array = item.getAsJsonArray();
				if (array.size() != 3) throw new IllegalArgumentException("Expected three components for " + key);
				for (var component : array)
					if (!component.isJsonPrimitive() || !component.getAsJsonPrimitive().isNumber()
							|| !Float.isFinite(component.getAsFloat())) throw new IllegalArgumentException("Invalid " + key);
			} else if (!(item instanceof JsonPrimitive p) || !switch (type.get("type").getAsString()) {
				case "integer" -> p.isNumber() && p.getAsDouble() == p.getAsInt() && p.getAsInt() >= 0;
				case "boolean" -> p.isBoolean();
				case "string" -> p.isString();
				case "number" -> p.isNumber() && Float.isFinite(p.getAsFloat());
				default -> false;
			}) throw new IllegalArgumentException("Invalid " + key);
		}
	}

	static JsonElement execute(StageProject project, String name, JsonObject args) throws IOException {
		if ("quit".equals(name)) { // Only stdin can request this. It is absent from the MCP tool list.
			project.quitting = true;
			return new JsonPrimitive("bye");
		}
		var spec = available(project).stream().filter(t -> t.name().equals(name)).findFirst()
				.orElseThrow(() -> new IllegalArgumentException("Unknown command " + name));
		validate(args, spec.inputSchema());
		switch (name) {
			case "state" -> { }
			case "next" -> project.advance(-1);
			case "choose" -> project.advance(args.get("index").getAsInt());
			case "back" -> project.back();
			case "pause" -> project.pause(args.get("paused").getAsBoolean());
			case "replay_voice" -> project.replayVoice();
			case "history", "search_text" -> {
				int limit = args.has("limit") ? args.get("limit").getAsInt() : 20;
				int offset = args.has("offset") ? args.get("offset").getAsInt() : 0;
				if (limit < 1 || limit > 200) throw new IllegalArgumentException("Expected limit from 1 to 200");
				return name.equals("history") ? project.history(limit, offset) : project.search(args.get("query").getAsString(),limit,offset);
			}
			case "reload" -> project.reload();
			case "lighting" -> { return project.previewLight(args); }
			case "ui_filter" -> { return project.previewFilter(args); }
			case "reload_shaders" -> { return project.reloadShaders(); }
			case "restart" -> project.restart();
			case "actor" -> {
				var change = JSON.fromJson(args, StoryScript.Change.class);
				if (args.size() > 1) {
					change.validate(project.scene());
					change.apply(project.scene());
				}
				return JSON.toJsonTree(project.scene().state(change.id()));
			}
			default -> { return project.invoke(name,args); }
		}
		return project.state();
	}

	@Override public void close() {
		closed = true;
		for (var task : queue) task.cancel(false);
		if (mcp != null) mcp.close();
	}
}
