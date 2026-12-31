package dev.engine_room.flywheel.stage;

import static dev.engine_room.flywheel.stage.StageProject.JSON;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.Source;
import org.graalvm.polyglot.Value;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/** Game projects have a page script independent of the chapter generator and the UI renderer. */
final class StageGame implements AutoCloseable {
	private record Manifest(String id, List<String> locales, Map<String, String> chapters, Map<String, String> dialogue) {}
	record Action(String name, String label, String detail) {}
	record Tool(String name, String description, Map<String, List<String>> params) {}
	record Filter(int mode, float strength) {
		Filter {
			if (mode < 0 || mode > 255 || !Float.isFinite(strength) || strength < 0 || strength > 1)
				throw new IllegalArgumentException("Expected UI mode 0..255 and strength 0..1");
		}
	}
	record Layout(String title, String subtitle, List<Action> actions, List<Tool> tools, Filter filter) {}
	record Page(String name, String mode, Layout layout, List<DebugMcp.Tool> tools, Value invoke) {}

	private static final String DRIVER = """
			build => raw => {
			    const {state, messages} = JSON.parse(raw);
			    const t = key => Object.hasOwn(messages, key) ? messages[key] : key;
			    const actions = [], tools = [], handlers = new Map();
			    function tool(name, description, params, handler) {
			        tools.push({name, description, params});
			        handlers.set(name, handler);
			    }
			    function button(name, label, command, detail = "") {
			        actions.push({name, label, detail});
			        tool(name, detail ? label + " · " + detail : label, {}, () => command);
			    }
			    const {title, subtitle = "", filter = {}} = build(state, t, button, tool);
			    const {mode = 1, strength = 1} = filter;
			    if (!Number.isInteger(mode) || !Number.isFinite(strength)) throw Error("Invalid UI filter");
			    return {
			        json: JSON.stringify({title, subtitle, actions, tools, filter:{mode, strength}}),
			        invoke: (name, data) => JSON.stringify(handlers.get(name)(JSON.parse(data)))
			    };
			}
			""";

	final Path root;
	final StageDatabase storage;
	final StageCatalog catalog;
	private final JsonObject dictionary;
	boolean voiceEnabled;
	int offset;
	JsonObject journal;
	StageStorage.Settings settings;
	DisplaySettings display;
	WindowSettings window;
	final String messages;
	final JsonObject uiStrings = new JsonObject();
	private final Manifest manifest;
	private final Context context;
	private final Value build;

	static String read(Path root, Path source) throws IOException {
		Path path = source.toRealPath();
		if (!path.startsWith(root) || !Files.isRegularFile(path) || Files.size(path) > 1_048_576)
			throw new IOException("Expected a project file of up to 1 MiB: " + source.getFileName());
		return Files.readString(path);
	}

	StageGame(Path input, StageStorage.Settings override) throws IOException {
		root = input.getParent();
		manifest = JSON.fromJson(read(root, input), Manifest.class);
		if (manifest.locales.isEmpty() || manifest.chapters.isEmpty()
				|| manifest.locales.stream().anyMatch(s -> !s.matches("[a-zA-Z0-9-]{1,35}"))
				|| manifest.chapters.keySet().stream().anyMatch(s -> !s.matches("[a-z][a-z0-9_]{0,47}")))
			throw new IllegalArgumentException("Invalid chapter IDs or languages");
		var content = manifest.dialogue == null ? Map.<String,String>of() : manifest.dialogue;
		if (!manifest.chapters.keySet().containsAll(content.keySet()))
			throw new IllegalArgumentException("Unknown chapter in dialogue mapping");
		storage = new StageDatabase(manifest.id);
		StageCatalog db = null;
		Context vm = null;
		try {
			voiceEnabled = storage.voiceEnabled();
			display = storage.display();
			window = storage.windowSettings();
			var requested = override == null ? storage.settings() : override;
			String fallback = manifest.locales.getFirst();
			if (override != null && !manifest.locales.contains(requested.locale()))
				throw new IllegalArgumentException("Unknown language");
			settings = manifest.locales.contains(requested.locale()) ? requested : new StageStorage.Settings(fallback, requested.scale());
			dictionary = translations(fallback);
			if (!fallback.equals(settings.locale())) translations(settings.locale()).entrySet().forEach(e -> dictionary.add(e.getKey(), e.getValue()));
			messages = JSON.toJson(dictionary);
			dictionary.entrySet().forEach(e -> {
				if (e.getKey().startsWith("ui")) uiStrings.add(e.getKey(), e.getValue());
			});
			String code = read(root, root.resolve("pages.js"));
			catalog = db = new StageCatalog(root, storage.directory(), content, manifest.locales);
			context = vm = StoryScript.newContext();
			var src = Source.newBuilder("js", "(function(state,t,button,tool){'use strict';\n" + code + "\n})", "pages.js").buildLiteral();
			build = context.eval("js", DRIVER).execute(context.eval(src));
		} catch (IOException | RuntimeException | Error failure) {
			if (vm != null) vm.close(true);
			if (db != null) db.close();
			storage.close();
			throw failure;
		}
	}

	String translate(String key) { return dictionary.has(key) ? dictionary.get(key).getAsString() : key; }

	String recording(String chapter, String key, String locale) {
		if (key == null || key.isEmpty()) return null;
		try { return catalog.line(chapter, key, locale).voice(); }
		catch (IllegalArgumentException missing) { return null; }
	}

	private JsonObject journal() {
		var result = new JsonObject();
		var lines = storage.history(4,offset);
		var items = new com.google.gson.JsonArray();
		for (var line : lines.stream().limit(3).toList()) {
			var item = JSON.toJsonTree(line).getAsJsonObject();
			item.addProperty("voiced", recording(line.chapter(), line.key(), line.locale()) != null);
			items.add(item);
		}
		result.add("history",items);
		result.addProperty("offset",offset);
		result.addProperty("more",lines.size()>3);
		result.add("achievements",JSON.toJsonTree(storage.achievements()));
		return result;
	}

	private JsonObject translations(String locale) throws IOException {
		var table = JsonParser.parseString(read(root, root.resolve("locales/" + locale + ".json"))).getAsJsonObject();
		for (var entry : table.entrySet()) {
			var value = entry.getValue();
			if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString())
				throw new IllegalArgumentException("Expected translation string for " + entry.getKey());
		}
		return table;
	}

	Path chapter(String id) {
		String path = manifest.chapters.get(id);
		if (path == null || !path.endsWith(".js")) throw new IllegalArgumentException("Unknown chapter: " + id);
		return root.resolve(path).normalize();
	}

	private static DebugMcp.Tool spec(Tool tool) {
		var schema = new JsonObject();
		schema.addProperty("type", "object");
		schema.addProperty("additionalProperties", false);
		var params = new JsonObject();
		for (var param : tool.params.entrySet()) {
			var options = param.getValue();
			if (!param.getKey().matches("[a-z][a-z0-9_]{0,47}") || options.isEmpty() || options.size() > 256
					|| options.stream().anyMatch(v -> v == null || v.length() > 128))
				throw new IllegalArgumentException("Expected string choices for " + param.getKey());
			var type = new JsonObject();
			type.addProperty("type", "string");
			type.add("enum", JSON.toJsonTree(options));
			params.add(param.getKey(), type);
		}
		schema.add("properties", params);
		schema.add("required", JSON.toJsonTree(params.keySet()));
		return new DebugMcp.Tool(tool.name, tool.description, schema);
	}

	Page scale(Page page, String chapter, double scale) throws IOException {
		var previous = settings;
		settings = new StageStorage.Settings(settings.locale(), scale);
		try {
			var layout = page(page.name, page.mode, chapter);
			storage.settings(settings);
			return layout;
		} catch (IOException | RuntimeException | Error error) {
			settings = previous;
			throw error;
		}
	}

	Page display(Page page, String chapter, DisplaySettings next) throws IOException {
		var layout = page(page.name, page.mode, chapter, next, window);
		storage.display(next);
		display = next;
		return layout;
	}

	Page window(Page page, String chapter, WindowSettings next) throws IOException {
		var layout = page(page.name, page.mode, chapter, display, next);
		storage.windowSettings(next);
		window = next;
		return layout;
	}

	Page page(String name, String mode, String chapter) {
		return page(name, mode, chapter, display, window);
	}

	private Page page(String name, String mode, String chapter, DisplaySettings preferences, WindowSettings windowSettings) {
		if (!name.matches("[a-z][a-z0-9_]{0,47}")) throw new IllegalArgumentException("Invalid page");
		if (name.equals("story") && chapter == null) throw new IllegalStateException("No chapter in progress");
		var state = new JsonObject();
		state.addProperty("page", name);
		state.addProperty("voiceEnabled", voiceEnabled);
		state.add("display", JSON.toJsonTree(preferences));
		state.add("window", JSON.toJsonTree(windowSettings));
		if (name.equals("journal")) {
			journal = journal();
			journal.entrySet().forEach(e -> state.add(e.getKey(),e.getValue()));
		}
		state.addProperty("mode", mode);
		state.addProperty("chapter", chapter);
		state.addProperty("locale", settings.locale());
		state.addProperty("scale", settings.scale());
		state.add("chapters", JSON.toJsonTree(manifest.chapters.keySet()));
		state.add("locales", JSON.toJsonTree(manifest.locales));
		state.add("slots",JSON.toJsonTree(storage.summaries()));
		context.resetLimits();
		Value result = build.execute("{\"state\":" + JSON.toJson(state) + ",\"messages\":" + messages + "}");
		var layout = JSON.fromJson(result.getMember("json").asString(), Layout.class);
		if (layout.title == null || layout.title.isBlank() || layout.actions.size() > (name.equals("story") ? 3 : 5)
				|| layout.tools.size() > 32)
			throw new IllegalArgumentException("Invalid page layout: " + name);
		var tools = new ArrayList<DebugMcp.Tool>();
		var names = new HashSet<>(List.of("help", "quit"));
		StageControl.LIBRARY.forEach(tool -> names.add(tool.name()));
		StageControl.TOOLS.forEach(tool -> names.add(tool.name()));
		for (var tool : layout.tools) {
			if (!tool.name.matches("[a-z][a-z0-9_]{0,47}") || !names.add(tool.name)
					|| tool.description.isBlank() || tool.description.length() > 512)
				throw new IllegalArgumentException("Invalid or duplicate page tool " + tool.name);
			tools.add(spec(tool));
		}
		return new Page(name, mode, layout, List.copyOf(tools), result.getMember("invoke"));
	}

	JsonObject command(Page page, String name, JsonObject arguments) {
		context.resetLimits();
		var data = page.invoke.execute(name, JSON.toJson(arguments)).asString();
		if (data.length() > 65536) throw new IllegalArgumentException("Oversized page command");
		var command = JsonParser.parseString(data).getAsJsonObject();
		if (command.size() != 1) throw new IllegalArgumentException("Expected a single page command");
		return command;
	}

	@Override public void close() {
		try { context.close(true); }
		finally { try { catalog.close(); } finally { storage.close(); } }
	}
}
