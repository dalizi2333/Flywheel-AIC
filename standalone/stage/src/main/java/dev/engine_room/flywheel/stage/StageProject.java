package dev.engine_room.flywheel.stage;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonElement;
import dev.engine_room.flywheel.api.render.Renderer;
import dev.engine_room.flywheel.scene.Scene;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/** All mutations happen on the host thread, including console and MCP requests. */
final class StageProject implements AutoCloseable {
	static final Gson JSON = new Gson();
	record Dialogue(String speaker, String text, List<String> choices, int step, boolean ended) {}
	private final Path input;
	private final Renderer renderer;
	private final List<Integer> answers = new ArrayList<>();
	private final Path cast;
	private final Path ui;
	private final StageUi.Backend backend;
	private StoryScript script;
	private StoryScript.Turn turn;
	private Scene scene;
	private String page;
	private boolean broken;
	private int revision;
	double time = Double.parseDouble(System.getProperty("aic.time","0"));
	boolean paused;
	boolean quitting;
	String view = "starting";
	JsonObject displayStatus;
	JsonObject windowStatus;
	private WindowSettings localWindow = WindowSettings.DEFAULTS;

	private StageGame game;
	private StageGame.Page menu;
	private String chapter;
	private String notice;
	private StageVoice voice;
	private String clip;
	private StageShaders shaders;
	private StageGame.Filter uiOverride;
	private StageLight lightPreview, cachedSource, cachedLight;
	private final boolean enablePbr = Boolean.parseBoolean(System.getProperty("aic.pbr", "true"));
	private final boolean webPbr = Boolean.parseBoolean(System.getProperty("aic.webPbr", "true"));

	DisplaySettings display() { return game == null ? DisplaySettings.DEFAULTS : game.display; }
	WindowSettings windowSettings() { return game == null ? localWindow : game.window; }

	void toggleFullscreen() throws IOException {
		var current = windowSettings();
		setWindow(new WindowSettings(!current.fullscreen(), current.resolution()));
	}

	private void setWindow(WindowSettings next) throws IOException {
		if (game == null) localWindow = next;
		else menu = game.window(menu, chapter, next);
		// Updating the current layout must not stop voice playback or replay the chapter.
		notice = null;
		revision++;
	}

	StageLight light() {
		if (lightPreview != null) return lightPreview;
		var scripted = turn == null || turn.light() == null ? StageLight.SUN : turn.light();
		if (scripted != cachedSource) {
			cachedSource = scripted;
			cachedLight = scripted.enabled(enablePbr);
		}
		return cachedLight;
	}

	StageLight webLight() { return webLight(light()); }
	StageLight webLight(StageLight value) { return webPbr ? value : value.enabled(false); }

	void previewLight(StageLight value) { lightPreview = value; }
	JsonObject previewLight(JsonObject args) {
		if (args.has("reset") && args.get("reset").getAsBoolean()) {
			if (args.size() != 1) throw new IllegalArgumentException("Use reset on its own");
			lightPreview = null;
		} else if (!args.isEmpty()) lightPreview = light().with(args);
		return JSON.toJsonTree(light()).getAsJsonObject();
	}

	void cycleLight(boolean reset) {
		lightPreview = reset ? null : light().direction().get(0) > 0 ? StageLight.DUSK : StageLight.SUN;
	}

	void window(StageShaders effects, boolean sound) {
		shaders = effects;
		voice = new StageVoice(input.getParent(), sound);
		if (effects != null) {
			effects.reload();
			String light = System.getProperty("aic.light", "story");
			lightPreview = switch (light) {
				case "story" -> null;
				case "sun" -> StageLight.SUN.enabled(enablePbr);
				case "dusk" -> StageLight.DUSK.enabled(enablePbr);
				case "mirror" -> new StageLight(List.of(-.64f,-.52f,.74f),StageLight.SUN.radiance(),StageLight.SUN.ambient(),enablePbr);
				default -> throw new IllegalArgumentException("Expected aic.light=story, sun, mirror or dusk");
			};
			String mode = System.getProperty("aic.uiMode");
			if (mode != null) uiOverride = new StageGame.Filter(Integer.parseInt(mode),1);
		}
	}

	boolean graphical() { return shaders != null; }

	JsonObject reloadShaders() {
		if (shaders == null) throw new IllegalStateException("Shaders require a window");
		shaders.reload();
		return shaderState();
	}

	StageGame.Filter filter() { return uiOverride == null ? menu.layout().filter() : uiOverride; }

	private JsonObject shaderState() {
		var data = shaders.state();
		data.add("filter", JSON.toJsonTree(filter()));
		data.addProperty("preview",uiOverride != null);
		return data;
	}

	void cycleFilter(boolean reset) {
		uiOverride = reset ? null : new StageGame.Filter((filter().mode() + 1) % 4,1);
	}

	JsonObject previewFilter(JsonObject args) {
		if (args.has("reset") && args.get("reset").getAsBoolean()) {
			if (args.size() != 1) throw new IllegalArgumentException("Use reset on its own");
			uiOverride = null;
		} else if (args.has("mode") || args.has("strength")) {
			uiOverride = new StageGame.Filter(args.has("mode") ? args.get("mode").getAsInt() : filter().mode(),
					args.has("strength") ? args.get("strength").getAsFloat() : filter().strength());
		}
		return shaderState();
	}

	void pause(boolean value) {
		paused = value;
		if (voice != null) voice.pause(value);
	}

	private void presentLine(boolean record) {
		if (game == null || chapter == null || turn == null) return;
		clip = turn.ended() ? null : game.recording(chapter, turn.key(), game.settings.locale());
		if (record) {
			if (!turn.ended()) game.storage.recordLine(chapter, answers.size()+1, turn.key(), turn.speaker(),
					turn.text(), game.settings.locale());
			for (var award : turn.awards()) game.storage.unlock(award);
		}
		if (voice != null && !menu()) voice.play(game.voiceEnabled ? clip : null);
	}

	void replayVoice() {
		if (!game.voiceEnabled || clip == null) throw new IllegalStateException("No enabled voice for this line");
		if (voice != null) voice.play(clip);
	}

	JsonElement history(int limit, int offset) {
		var result = new JsonObject();
		result.add("history",JSON.toJsonTree(game.storage.history(limit,offset)));
		result.add("achievements",JSON.toJsonTree(game.storage.achievements()));
		return result;
	}

	JsonElement search(String query, int limit, int offset) {
		var result = new JsonObject();
		result.add("lines",JSON.toJsonTree(game.catalog.search(game.settings.locale(),query,limit,offset)));
		return result;
	}

	static boolean isGame(Path path) { return path.getFileName().toString().equals("game.json"); }

	StageProject(Path file, Renderer renderer) throws IOException {
		this(file, renderer, StageUi.Backend.CEF);
	}

	StageProject(Path file, Renderer renderer, StageUi.Backend backend) throws IOException {
		input = file.toRealPath();
		this.renderer = renderer;
		this.backend = backend;
		boolean scripted = input.getFileName().toString().endsWith(".js") || isGame(input);
		cast = scripted ? input.resolveSibling("cast.json") : input;
		ui = scripted ? input.resolveSibling(backend.filename) : null;
		reload();
	}

	boolean story() { return ui != null && !menu(); }
	boolean menu() { return menu != null && !"story".equals(menu.name()); }
	boolean game() { return game != null; }
	boolean drawing() { return scene != null && !menu(); }
	Scene scene() { return scene; }
	String page() { return page; }
	int revision() { return revision; }
	List<StageGame.Action> actions() { return menu == null ? List.of() : menu.layout().actions(); }
	List<DebugMcp.Tool> tools() { return menu == null ? List.of() : menu.tools(); }

	static String html(Path file) throws IOException {
		String html;
		Path ui = file.resolveSibling("ui.html");
		if (isGame(file) || file.getFileName().toString().endsWith(".js") && Files.exists(ui))
			html = StageGame.read(file.getParent(), ui);
		else try (var stream = StageProject.class.getResourceAsStream("/stage/ui.html")) {
			if (stream == null) throw new IOException("Missing default Stage page");
			html = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
		}
		return "data:text/html;base64," + Base64.getEncoder().encodeToString(html.getBytes(StandardCharsets.UTF_8));
	}

	// Validate the whole turn before changing a single actor.
	private static StoryScript.Turn step(Scene scene, StoryScript script, int input, StageGame game, String chapter, boolean resolve) {
		var next = script.advance(input);
		if (!next.key().isEmpty() && resolve) {
			if (game == null) throw new IllegalArgumentException("line() requires game.json");
			var row = game.catalog.line(chapter, next.key(), game.settings.locale());
			next = new StoryScript.Turn(game.translate(row.speaker()), row.text(), next.choices(), next.ended(),
					next.changes(), next.key(), next.awards(), next.series(), next.light());
		}
		for (var change : next.changes()) change.validate(scene);
		for (var change : next.changes()) change.apply(scene);
		return next;
	}

	/** Validate a replacement including its full route before releasing the running scene. */
	private void load(StageGame next, String id, List<Integer> history, StageStorage.Settings settings) throws IOException {
		List<Integer> replay = List.copyOf(history);
		boolean active = next == null || id != null;
		if (active && !cast.toRealPath().startsWith(input.getParent())) throw new IOException("Invalid cast path");
		Scene replacement = active ? Scene.open(renderer, cast) : null;
		StoryScript vm = null;
		StoryScript.Turn cursor = null;
		try {
			if (active && ui != null) {
				Path file = next == null ? input : next.chapter(id);
				vm = new StoryScript(StageGame.read(input.getParent(), file), file.getFileName().toString(),
						next == null ? "{}" : next.messages);
				cursor = step(replacement, vm, -1, next, id, replay.isEmpty());
				for (int i = 0; i < replay.size(); ) {
					i = vm.skipPlain(replay,i);
					int answer = replay.get(i++);
					cursor.checkInput(answer);
					cursor = step(replacement, vm, answer, next, id, i == replay.size());
				}
			}
			if (next != null && next != game) next.catalog.commit();
			if (settings != null) next.storage.settings(settings);
		} catch (IOException | RuntimeException | Error e) {
			if (replacement != null) replacement.close();
			if (vm != null) vm.close();
			throw e;
		}
		if (scene != null) time = 0;
		closeScene();
		scene = replacement;
		script = vm;
		turn = cursor;
		chapter = id;
		broken = false;
		answers.addAll(replay);
	}

	void reload() throws IOException {
		refresh(null, answers);
		if (shaders != null) shaders.reload();
	}
	void restart() throws IOException { refresh(null, List.of()); }
	void back() throws IOException { refresh(null, answers.subList(0, Math.max(0, answers.size() - 1))); }

	private void refresh(StageStorage.Settings settings, List<Integer> history) throws IOException {
		String html = backend.document(input);
		var replacement = isGame(input) ? new StageGame(input, settings) : null;
		StageGame.Page layout;
		try {
			layout = replacement == null ? null : replacement.page(menu == null ? "title" : menu.name(),
					menu == null ? "load" : menu.mode(), chapter);
			load(replacement, chapter, history, settings);
		} catch (IOException | RuntimeException | Error e) {
			if (replacement != null) replacement.close();
			throw e;
		}
		if (game != null) game.close();
		game = replacement;
		page = html;
		show(layout);
		presentLine(false);
	}

	private void show(StageGame.Page layout) {
		menu = layout;
		if (voice != null) {
			voice.stop();
			voice.pause(!menu() && paused);
		}
		notice = null;
		revision++;
	}

	private void navigate(String target, String mode) {
		if ("journal".equals(target) && !menu.name().equals("journal")) game.offset = 0;
		boolean title = target.equals("title");
		var layout = game.page(target, mode, title ? null : chapter);
		if (title) {
			closeScene();
			paused = broken = false;
			time = 0;
		}
		show(layout);
	}

	void previousPage() {
		if (game == null || menu.name().equals("title")) quitting = true;
		else if (menu.name().equals("video")) navigate("display", menu.mode());
		else if (menu.name().equals("display")) navigate("settings", menu.mode());
		else navigate(story() || chapter == null ? "title" : "story", "load");
	}

	void button(String name) throws IOException {
		if (actions().stream().noneMatch(a -> a.name().equals(name))) throw new IllegalArgumentException("Inactive button");
		invoke(name, new JsonObject());
	}

	private void enter(String id, List<Integer> history, boolean start) throws IOException {
		var layout = game.page("story", "save", id);
		load(game, id, history, null);
		time = 0;
		paused = false;
		show(layout);
		presentLine(start);
	}

	JsonElement invoke(String name, JsonObject args) throws IOException {
		var command = game.command(menu, name, args).entrySet().iterator().next();
		var value = command.getValue();
		switch (command.getKey()) {
			case "result" -> { return value; }
			case "page" -> navigate(value.getAsString(), story() ? "save" : menu.mode());
			case "start" -> enter(value.getAsString(), List.of(), true);
			case "mode" -> {
				String mode = value.getAsString();
				if (!List.of("save","load").contains(mode) || mode.equals("save") && chapter == null)
					throw new IllegalStateException("Unavailable slot mode");
				navigate("saves", mode);
			}
			case "save" -> {
				if (chapter == null || broken) throw new IllegalStateException("No valid story progress");
				game.storage.save(value.getAsInt(), chapter, answers);
				navigate("saves", "save");
			}
			case "load" -> {
				var slot = game.storage.load(value.getAsInt());
				enter(slot.chapter(), slot.answers(), false);
			}
			case "locale" -> refresh(new StageStorage.Settings(value.getAsString(),game.settings.scale()),answers);
			case "scale" -> show(game.scale(menu, chapter, value.getAsDouble()));
			case "window" -> setWindow(WindowSettings.parse(value));
			case "display" -> {
				menu = game.display(menu, chapter, DisplaySettings.parse(value));
				notice = null;
				revision++;
			}
			case "journal" -> {
				game.offset = Math.max(0, value.getAsInt());
				navigate("journal", "load");
			}
			case "replay" -> {
				if (!game.voiceEnabled || !menu.name().equals("journal")) throw new IllegalStateException("Replay unavailable");
				var row = game.storage.history(3,game.offset).stream().filter(it -> it.id()==value.getAsLong())
						.findFirst().orElseThrow(() -> new IllegalArgumentException("Unknown history entry"));
				String path = game.recording(row.chapter(), row.key(), row.locale());
				if (path == null) throw new IllegalArgumentException("No recording for this line");
				if (voice != null) voice.play(path);
			}
			case "voice" -> {
				boolean enabled = value.getAsBoolean();
				game.storage.voiceEnabled(enabled);
				game.voiceEnabled = enabled;
				navigate(menu.name(), menu.mode());
			}
			case "message" -> report(value.getAsString());
			default -> throw new IllegalArgumentException("Unknown page command " + command.getKey());
		}
		return state();
	}

	void report(String message) { notice = message; revision++; }

	JsonObject presentation() {
		var data = JSON.toJsonTree(dialogue()).getAsJsonObject();
		data.add("display", JSON.toJsonTree(display()));
		data.add("window", JSON.toJsonTree(windowSettings()));
		if (windowStatus != null) data.add("windowStatus", windowStatus.deepCopy());
		if (displayStatus != null) data.add("displayStatus", displayStatus.deepCopy());
		if (game != null) {
			data.add("lighting", JSON.toJsonTree(webLight()));
			data.addProperty("page", menu.name());
			data.add("strings", game.uiStrings);
			if ("journal".equals(menu.name())) data.add("journal", game.journal);
			data.addProperty("voiceEnabled", game.voiceEnabled);
			data.addProperty("title", menu.layout().title());
			data.addProperty("subtitle", menu.layout().subtitle());
			data.addProperty("locale", game.settings.locale());
			data.addProperty("scale", game.settings.scale());
			data.add("actions", JSON.toJsonTree(actions()));
			if (notice != null) data.addProperty("error", notice);
		}
		return data;
	}

	void advance(int answer) {
		if (!story()) throw new IllegalStateException("A .js story is required");
		if (broken) throw new IllegalStateException("Correct the script and reload");
		turn.checkInput(answer);
		if (game != null && answers.size() >= StageStorage.MAX_ANSWERS)
			throw new IllegalStateException("Chapter exceeds the save limit of " + StageStorage.MAX_ANSWERS + " advances");
		notice = null;
		try {
			turn = step(scene, script, answer, game, chapter, true);
			answers.add(answer);
			revision++;
			presentLine(true);
		} catch (RuntimeException e) {
			broken = true;
			throw e;
		}
	}

	Dialogue dialogue() {
		if (menu()) return new Dialogue("", "", List.of(), 0, false);
		if (turn == null) return new Dialogue("Mare-io", "训练员，看好了！这是今天的出场动作。", List.of(), 0, false);
		return new Dialogue(turn.speaker(), turn.text(), turn.choices(), answers.size()+1, turn.ended());
	}

	JsonObject state() {
		var state = new JsonObject();
		state.addProperty("project", input.toString());
		state.add("display", JSON.toJsonTree(display()));
		state.add("window", JSON.toJsonTree(windowSettings()));
		if (windowStatus != null) state.add("windowStatus", windowStatus.deepCopy());
		if (displayStatus != null) state.add("displayStatus", displayStatus.deepCopy());
		state.addProperty("cast", cast.toString());
		if (ui != null) state.addProperty("ui", ui.toString());
		if (game != null) {
			state.add("lighting", JSON.toJsonTree(light()));
			state.addProperty("lightPreview", lightPreview != null);
			state.addProperty("page", menu.name());
			state.addProperty("pages", game.root.resolve("pages.js").toString());
			state.addProperty("translations", game.root.resolve("locales/" + game.settings.locale() + ".json").toString());
			state.addProperty("saveDirectory", game.storage.directory().toString());
			state.addProperty("database", game.storage.file().toString());
			state.addProperty("catalogLines", game.catalog.count());
			state.addProperty("voiceEnabled", game.voiceEnabled);
			state.addProperty("voiceStatus", voice == null ? "headless" : voice.status());
			if (turn != null) state.addProperty("lineId",turn.key());
			if (clip != null) state.addProperty("recording",clip);
			if (shaders != null) state.add("shaders",shaderState());
			state.addProperty("mode", menu.mode());
			state.addProperty("chapter", chapter);
			if (chapter != null) state.addProperty("script", game.chapter(chapter).toString());
			state.add("screen", presentation());
			state.add("tools", JSON.toJsonTree(StageControl.available(this).stream().map(DebugMcp.Tool::name).toList()));
		}
		state.addProperty("view", view);
		state.addProperty("width", Stage.W);
		state.addProperty("height", Stage.H);
		state.addProperty("anchor", "feet, pixels from top left, yaw in degrees");
		state.addProperty("seconds", time);
		state.addProperty("paused", paused);
		state.addProperty("revision", revision);
		state.addProperty("needsReload", broken);
		state.add("dialogue", JSON.toJsonTree(dialogue()));
		state.add("actors", JSON.toJsonTree(drawing() ? scene.actors() : List.of()));
		return state;
	}

	private void closeScene() {
		clip = null;
		if (script != null) script.close();
		if (scene != null) scene.close();
		script = null;
		turn = null;
		scene = null;
		chapter = null;
		answers.clear();
	}

	@Override public void close() {
		if (voice != null) voice.close();
		closeScene();
		if (game != null) game.close();
	}
}
