package dev.engine_room.flywheel.stage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.google.gson.JsonParser;

final class StageProjectTest {
	@TempDir Path root;
	private String saves;

	@org.junit.jupiter.api.BeforeEach void isolatePlayer() {
		saves = System.getProperty("aic.saves");
		System.setProperty("aic.saves",root.resolve("user").toString());
	}

	@org.junit.jupiter.api.AfterEach void restorePlayer() {
		if (saves == null) System.clearProperty("aic.saves");
		else System.setProperty("aic.saves", saves);
	}

	private Path create(String js) throws IOException {
		var png = new BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB);
		ImageIO.write(png, "png", root.resolve("test.png").toFile());
		Files.writeString(root.resolve("ysm.json"), """
				{"files":{"player":{"model":{"main":"body.json"},"texture":["test.png"]}}}
				""");
		Files.writeString(root.resolve("body.json"), """
				{"minecraft:geometry":[{"description":{"texture_width":16,"texture_height":16},
				"bones":[{"name":"Head","pivot":[0,0,0],"cubes":[{"origin":[0,0,0],"size":[2,2,2],"uv":[0,0]}]}]}]}
				""");
		Files.writeString(root.resolve("cast.json"), """
				{"duration":10,"actors":[{"id":"lead","model":".","x":150,"y":410,"height":300,"actions":[{"pose":"idle"}]}]}
				""");
		return Files.writeString(root.resolve("story.js"), js);
	}

	@Test void reloadReplaysDecisionsAndPreservesWorkingProjectOnErrors() throws Exception {
		var text = """
				const lead = actor("lead");
				lead.place(220,435,333,7).play("nod");
				const i = yield choose("A","决定",["左","右"]);
				lead.play(i ? "wave" : "idle");
				yield say("B", i ? "右边" : "左边");
				yield say("A", "到了");
				""";
		var input = create(text);
		try (var project = new StageProject(input, data -> new Stage.VirtualModel())) {
			assertEquals(220, project.scene().state("lead").placement().x());
			assertThrows(IllegalArgumentException.class, () -> project.advance(-1));
			project.advance(1);
			assertEquals("wave", project.scene().state("lead").pose());
			var live = project.scene();
			Files.writeString(input, "const = ;");
			assertThrows(RuntimeException.class, project::reload);
			assertSame(live, project.scene());
			assertEquals("右边", project.dialogue().text());
			Files.writeString(input, text.replace("右边", "新台词"));
			Files.writeString(root.resolve("flywheel.html"), "<body>test</body>");
			var oldPage = project.page();
			project.reload();
			assertNotEquals(oldPage, project.page());
			assertEquals("新台词", project.dialogue().text());
			project.back();
			project.advance(0);
			assertEquals("左边", project.dialogue().text());
			project.advance(-1);
			project.advance(-1);
			assertTrue(project.dialogue().ended());
			project.restart();
			assertEquals(1, project.dialogue().step());
		}
	}

	@Test void commandsValidateBeforeMutatingAndNeverWriteProjectFiles() throws Exception {
		var text = "yield say('A','好'); actor('lead').play('wave').expression('unknown'); yield say('B','坏');";
		try (var project = new StageProject(create(text), data -> new Stage.VirtualModel())) {
			for (var invalid : new String[]{"{\"id\":\"lead\",\"pose\":\"wave\",\"equipment\":\"missing\"}",
					"{\"id\":\"lead\",\"typo\":1}", "{\"id\":\"lead\",\"placement\":{\"height\":125}}"}) {
				assertThrows(IllegalArgumentException.class, () ->
						StageControl.execute(project, "actor", JsonParser.parseString(invalid).getAsJsonObject()));
			}
			assertEquals("idle", project.scene().state("lead").pose());
			var args = JsonParser.parseString("{\"id\":\"lead\",\"pose\":\"nod\"}").getAsJsonObject();
			assertEquals("nod", StageControl.execute(project,"actor",args).getAsJsonObject().get("pose").getAsString());
			assertThrows(IllegalArgumentException.class, () -> project.advance(-1));
			assertEquals("nod", project.scene().state("lead").pose());
			assertTrue(project.state().get("needsReload").getAsBoolean());
			assertEquals(text, Files.readString(root.resolve("story.js")));
			project.reload();
			assertEquals("idle", project.scene().state("lead").pose());
		}
	}

	private Path game(String pages) throws IOException {
		Files.createDirectories(root.resolve("locales"));
		Files.writeString(root.resolve("locales/zh-CN.json"), """
				{"hello":"欢迎","title":"主页","next":"继续"}
				""");
		Files.writeString(root.resolve("locales/en-US.json"), """
				{"title":"Home"}
				""");
		Files.writeString(root.resolve("pages.js"), pages);
		return Files.writeString(root.resolve("game.json"), """
				{"id":"test_pages","locales":["zh-CN","en-US"],"chapters":{"one":"story.js"}}
				""");
	}

	@Test void flywheelReloadKeepsTheStoryAndUsesOnlyItsOwnPage() throws Exception {
		create("yield say('A','line 1'); yield say('B','line 2');");
		var input = game("button('begin_story','Start',{start:'one'}); return {title:'Demo'};");
		try (var project = new StageProject(input, data -> new Stage.VirtualModel())) {
			assertNull(project.page());
			project.button("begin_story");
			project.advance(-1);
			var expected = project.dialogue();
			Files.writeString(root.resolve("flywheel.html"), "<body>custom</body>");
			Files.write(root.resolve("ui.html"), new byte[]{(byte) 0xff}); // Invalid UTF-8 must never be read.
			project.reload();
			assertEquals("<body>custom</body>", project.page());
			assertEquals(expected, project.dialogue());
			assertTrue(project.state().get("ui").getAsString().endsWith("flywheel.html"));
			assertFalse(project.state().has("uiMigration"));
			assertEquals(StagePage.BUNDLED, StagePage.read(root.resolve("cast.json")));
			Files.delete(root.resolve("flywheel.html"));
			project.reload();
			assertNull(project.page());
			assertEquals("builtin", project.state().get("ui").getAsString());
			assertTrue(project.state().get("uiMigration").getAsString().contains("flywheel.html"));
			assertEquals(expected, project.dialogue());
		}
	}

	@Test void legacyStoryPageIsIgnoredWithoutMutatingTheProject() throws Exception {
		var path = create("yield say('A','one');");
		var legacy = Files.writeString(root.resolve("ui.html"), "<script>throw Error('legacy')</script>");
		try (var project = new StageProject(path, data -> new Stage.VirtualModel())) {
			assertNull(project.page());
			assertEquals("one", project.dialogue().text());
			assertTrue(project.state().get("uiMigration").getAsString().contains("ui.html"));
			assertEquals("<script>throw Error('legacy')</script>", Files.readString(legacy));
			assertFalse(Files.exists(root.resolve("flywheel.html")));
			Files.delete(legacy);
			project.reload();
			assertFalse(project.state().has("uiMigration"));
		}
	}

	@Test void invalidCustomPageDoesNotDisplaceTheCurrentStory() throws Exception {
		var path = create("yield say('A','one');");
		try (var project = new StageProject(path, data -> new Stage.VirtualModel())) {
			var ui = Files.createDirectory(root.resolve("flywheel.html"));
			var scene = project.scene();
			assertThrows(IOException.class, project::reload);
			assertSame(scene, project.scene());
			Files.delete(ui);
			Files.write(ui, new byte[1_048_577]);
			assertThrows(IOException.class, project::reload);
			assertSame(scene, project.scene());
			assertNull(project.page());
		}
	}

	@Test void standaloneModelsAndScenesCannotLoadAdjacentScripts() throws IOException {
		Files.writeString(root.resolve("flywheel.html"), "<script>throw Error('unexpected')</script>");
		for (String name : new String[]{"scene.json", "cast.json", "body.json", "model"})
			assertSame(StagePage.BUNDLED, StagePage.read(root.resolve(name)));
	}

	@Test void videoPageAndFullscreenShortcutPreserveTheCurrentStoryAndResolution() throws Exception {
		create("yield say('A','line 1'); yield say('B','line 2');");
		var path = game("""
				if (state.window.resolution === '960x540') throw Error("bad layout");
				if (state.page === "video") {
				    button("resize_ok","Size",{window:{...state.window,resolution:'1600x900'}});
				    button("resize_fail","Error",{window:{...state.window,resolution:'960x540'}});
				} else {
				    button("begin_story","Start",{start:"one"});
				    button("show_video","Video",{page:"video"});
				}
				return {title:state.page+"-"+state.window.resolution+"-"+state.window.fullscreen};
				""");
		var expected = new WindowSettings(true,"1600x900");
		try (var project = new StageProject(path, data -> new Stage.VirtualModel())) {
			assertEquals(WindowSettings.DEFAULTS, project.windowSettings());
			project.button("begin_story");
			project.advance(-1);
			var active = project.scene();
			var dialogue = project.dialogue();
			project.time = 6;
			project.toggleFullscreen();
			assertEquals(new WindowSettings(true,"auto"), project.windowSettings());
			assertEquals(dialogue, project.dialogue());
			project.button("show_video");
			project.button("resize_ok");
			project.toggleFullscreen();
			assertEquals("video-1600x900-false", project.presentation().get("title").getAsString());
			project.toggleFullscreen();
			assertThrows(RuntimeException.class, () -> project.button("resize_fail"));
			assertEquals(expected, project.windowSettings());
			project.windowStatus = JsonParser.parseString("{\"width\":1440}").getAsJsonObject();
			var state = project.state();
			assertEquals(project.windowStatus, state.get("windowStatus"));
			assertEquals(project.windowStatus, project.presentation().get("windowStatus"));
			assertEquals(StageProject.JSON.toJsonTree(expected), state.get("window"));
			assertEquals(state.get("window"), project.presentation().get("window"));
			project.previousPage();
			assertEquals("display", project.presentation().get("page").getAsString());
			project.previousPage();
			assertEquals("settings", project.presentation().get("page").getAsString());
			project.previousPage();
			assertSame(active, project.scene());
			assertEquals(dialogue, project.dialogue());
			assertEquals(6, project.time);
		}
		try (var project = new StageProject(path, data -> new Stage.VirtualModel())) {
			assertEquals(expected, project.windowSettings());
		}
	}

	@Test void standaloneStoryKeepsFullscreenOnlyInMemory() throws Exception {
		var path = create("yield say('A','One');");
		try (var project = new StageProject(path, data -> new Stage.VirtualModel())) {
			project.toggleFullscreen();
			assertTrue(project.windowSettings().fullscreen());
			assertEquals("One",project.dialogue().text());
		}
		try (var project = new StageProject(path, data -> new Stage.VirtualModel())) {
			assertEquals(WindowSettings.DEFAULTS, project.windowSettings());
		}
	}

	@Test void windowCommandsRequireAnExactSizeAndBoolean() {
		for (var size : new String[]{"auto","960x540","1280x720","1600x900","1920x1080","2560x1440","3840x2160"}) {
			var requested = new WindowSettings(true, size);
			assertEquals(requested, WindowSettings.parse(StageProject.JSON.toJsonTree(requested)));
		}
		for (var bad : new String[]{
				"null", "{}", "{\"resolution\":\"auto\"}",
				"{\"fullscreen\":\"false\",\"resolution\":\"auto\"}",
				"{\"fullscreen\":true,\"resolution\":\"1920X1080\"}",
				"{\"fullscreen\":false,\"resolution\":\"auto\",\"extra\":true}"}) {
			assertThrows(IllegalArgumentException.class, () -> WindowSettings.parse(JsonParser.parseString(bad)));
		}
	}

	@Test void displayPageUpdatesWithoutReplayingTheChapterAndKeepsTheLastValidSettings() throws Exception {
		create("yield say('A','line 1'); yield say('B','line 2');");
		var path = game("""
				if (state.display.fps === 120) throw Error("page failed");
				if (state.page === "display") {
				    button("set_valid","Set",{display:{sync:"vrr",fps:144,backgroundFps:30}});
				    button("set_invalid","Invalid",{display:{...state.display,fps:60.5}});
				    button("set_error","Error",{display:{...state.display,fps:120}});
				} else {
				    button("begin_story","Start",{start:"one"});
				    button("show_display","Display",{page:"display"});
				}
				return {title:state.page+"-"+state.display.fps};
				""");
		var expected = new DisplaySettings("vrr",144,30);
		try (var project = new StageProject(path, data -> new Stage.VirtualModel())) {
			assertEquals(DisplaySettings.DEFAULTS, project.display());
			project.button("begin_story");
			project.advance(-1);
			var active = project.scene();
			var dialogue = project.dialogue();
			project.button("show_display");
			project.button("set_valid");
			assertEquals(expected, project.display());
			assertEquals("display-144", project.presentation().get("title").getAsString());
			project.displayStatus = JsonParser.parseString("{\"hz\":165}").getAsJsonObject();
			var state = project.state();
			assertEquals(project.displayStatus, state.get("displayStatus"));
			assertEquals(project.displayStatus, project.presentation().get("displayStatus"));
			assertEquals(StageProject.JSON.toJsonTree(expected), state.get("display"));
			assertEquals(state.get("display"), project.presentation().get("display"));
			assertThrows(IllegalArgumentException.class, () -> project.button("set_invalid"));
			assertThrows(RuntimeException.class, () -> project.button("set_error"));
			assertEquals(expected, project.display());
			project.previousPage();
			assertEquals("settings", project.presentation().get("page").getAsString());
			project.previousPage();
			assertSame(active, project.scene());
			assertEquals(dialogue, project.dialogue());
		}
		try (var project = new StageProject(path, data -> new Stage.VirtualModel())) {
			assertEquals(expected, project.display());
		}
	}

	@Test void malformedDisplayCommandsCannotDisableTheLimiter() {
		for (var bad : new String[]{
				"null", "{}", "{\"sync\":\"vsync\",\"backgroundFps\":15}",
				"{\"sync\":\"off\",\"fps\":\"0\",\"backgroundFps\":15}",
				"{\"sync\":\"off\",\"fps\":0,\"backgroundFps\":0}",
				"{\"sync\":\"off\",\"fps\":241,\"backgroundFps\":30}",
				"{\"sync\":\"off\",\"fps\":0,\"backgroundFps\":60,\"extra\":true}"}) {
			assertThrows(IllegalArgumentException.class, () -> DisplaySettings.parse(JsonParser.parseString(bad)));
		}
	}

	@Test void pageFilterSurvivesInvalidEditsAndPreviewCanBeCleared() throws Exception {
		var path = game("return {title:'Intro', filter:{mode:3, strength:.75}};");
		try (var project = new StageProject(path, data -> { throw new AssertionError("No GL on title"); })) {
			var ink = new StageGame.Filter(3,.75f);
			assertEquals(ink, project.filter());
			project.cycleFilter(false);
			assertEquals(new StageGame.Filter(0,1), project.filter());
			project.cycleFilter(true);
			assertEquals(ink, project.filter());
			for (var invalid : new String[]{"mode:256", "mode:1.5", "strength:NaN", "strength:-1"}) {
				Files.writeString(root.resolve("pages.js"), "return {title:'Bad', filter:{" + invalid + "}};");
				assertThrows(RuntimeException.class, project::reload);
				assertEquals(ink, project.filter());
				assertEquals("Intro", project.presentation().get("title").getAsString());
			}
			Files.writeString(root.resolve("pages.js"), "return {title:'Default'};");
			project.reload();
			assertEquals(new StageGame.Filter(1,1), project.filter());
		}
	}

	@Test void titleDoesNotTouchActorsAndOnlyExposesCurrentPage() throws Exception {
		var path = game("""
				if(state.page==="title"){
				    button("select",t("next"),{page:"chapters"});
				} else {
				    tool("inspect","Read", {id:state.chapters}, ({id})=>({result:{id}}));
				    button("start","Start",{start:"one"});
				}
				return {title:t("title")};
				""");
		try (var project = new StageProject(path, data -> { throw new AssertionError("No GL on title"); })) {
			assertNull(project.scene());
			assertEquals("主页", project.presentation().get("title").getAsString());
			assertThrows(IllegalArgumentException.class, () -> StageControl.execute(project, "next", new com.google.gson.JsonObject()));
			project.button("select");
			assertThrows(IllegalArgumentException.class, () -> project.button("select"));
			assertThrows(IllegalArgumentException.class, () -> project.button("inspect"));
			var bad = JsonParser.parseString("{\"id\":\"bad\"}").getAsJsonObject();
			assertThrows(IllegalArgumentException.class, () -> StageControl.execute(project,"inspect",bad));
			var good = JsonParser.parseString("{\"id\":\"one\"}").getAsJsonObject();
			assertEquals(good, StageControl.execute(project,"inspect",good));
			assertThrows(IOException.class, () -> project.button("start"));
			assertEquals("chapters", project.presentation().get("page").getAsString());
		}
	}

	@Test void badPageReloadKeepsHandlersAndDuplicateBuiltinsAreRejected() throws Exception {
		var file = game("button('open','Open',{page:'options'}); return {title:state.page};");
		try (var project = new StageProject(file, data -> new Stage.VirtualModel())) {
			Files.writeString(root.resolve("pages.js"), "button('state','Busy',{page:'x'}); return {title:'x'};");
			assertThrows(IllegalArgumentException.class, project::reload);
			project.button("open");
			assertEquals("options", project.presentation().get("page").getAsString());
		}
	}

	@Test void partialTranslationFallsBackAndCurrentBranchSurvivesLanguageSwitch() throws Exception {
		var prior = System.getProperty("aic.saves");
		System.setProperty("aic.saves", root.resolve("player").toString());
		try {
			create("yield say('A','intro'); yield say('B',t('hello'));");
			var file = game("""
					button("start","Start",{start:"one"});
					button("english","English",{locale:"en-US"});
					return {title:t("title")};
					""");
			try (var project = new StageProject(file, data -> new Stage.VirtualModel())) {
				project.button("start");
				project.advance(-1);
				project.button("english");
				assertEquals("Home", project.presentation().get("title").getAsString());
				assertEquals("欢迎", project.dialogue().text());
				assertEquals(2, project.dialogue().step());
			}
		} finally {
			if (prior == null) System.clearProperty("aic.saves");
			else System.setProperty("aic.saves",prior);
		}
	}

	@Test void tenThousandLineChapterRestoresBranchAndPositionWithoutReplayingSideEffects() throws Exception {
		create("""
				actor("lead").play("nod");
				const a = yield choose("A", "Go?", ["Left", "Right"]);
				if (a !== 1) throw Error("Wrong route");
				yield passage("cut.", 1, 10000);
				unlock("done");
				yield line("after");
				""");
		var file = game("""
				button("resume", "Resume", {load:1});
				return {title:"Story"};
				""");
		Files.writeString(file, """
				{"id":"test_pages","locales":["zh-CN","en-US"],"chapters":{"one":"story.js"},"dialogue":{"one":"one.jsonl"}}
				""");
		try (var out = Files.newBufferedWriter(root.resolve("one.jsonl"))) {
			for (int i = 1; i <= 10000; i++) {
				out.write("{\"id\":\"cut." + i + "\",\"speaker\":\"B\",\"text\":{\"zh-CN\":\"对白" + i + "\"}}\n");
			}
			out.write("{\"id\":\"after\",\"speaker\":\"B\",\"text\":{\"zh-CN\":\"尾声\"}}\n");
		}
		var answers = new java.util.ArrayList<>(java.util.Collections.nCopies(9999,-1));
		answers.set(0,1);
		try (var db = new StageDatabase("test_pages")) {
			db.save(1,"one",answers);
		}
		try (var project = new StageProject(file, data -> new Stage.VirtualModel())) {
			long start = System.nanoTime();
			project.button("resume");
			System.out.printf("V5_LOAD chapter=10001 step=10000 virtualRendererMs=%.2f%n",(System.nanoTime()-start)/1e6);
			assertEquals("对白9999",project.dialogue().text());
			assertEquals("nod",project.scene().state("lead").pose());
			assertEquals(0,project.history(20,0).getAsJsonObject().getAsJsonArray("history").size());
			project.back();
			assertEquals("对白9998",project.dialogue().text());
			project.advance(-1);
			project.advance(-1);
			assertEquals("对白10000",project.dialogue().text());
			project.advance(-1);
			assertEquals("尾声",project.dialogue().text());
			var history = project.history(20,0).getAsJsonObject();
			assertEquals(3,history.getAsJsonArray("history").size());
			assertEquals("done",history.getAsJsonArray("achievements").get(0).getAsString());
		}
	}
}
