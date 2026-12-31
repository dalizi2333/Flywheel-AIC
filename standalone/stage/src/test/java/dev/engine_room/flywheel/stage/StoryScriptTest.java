package dev.engine_room.flywheel.stage;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.util.List;

import org.graalvm.polyglot.PolyglotException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import dev.engine_room.flywheel.scene.Scene;

/** End-to-end guest execution without a GL window or model files. */
@Timeout(45)
final class StoryScriptTest {
	private static StoryScript story(String source) {
		return new StoryScript(source, "test-story.js");
	}

	@Test
	void lightingIsSnapshottedAndPersistsAcrossPassages() {
		try (var js = story("""
				const dir = [3,4,0];
				lighting(dir,[.2,.3,.4],.5);
				dir[0] = 0;
				yield passage("row",1,3);
				yield say("A","end");
				""")) {
			var first = js.advance(-1).light();
			assertEquals(List.of(.6f,.8f,0f),first.direction());
			for (int i=0; i<3; ++i) assertEquals(first,js.advance(-1).light());
		}
		for (var direction : List.of("[0,0,0]", "[1,2]", "[Infinity,0,0]", "[null,0,1]")) {
			try (var js = story("lighting(" + direction + ",[1,1,1],.45); yield say('A','bad');")) {
				assertThrows(RuntimeException.class, () -> js.advance(-1));
			}
		}
	}

	@Test
	void branchResumesWithSelectedIndexAndEmitsOnlyThisTurnsCommands() {
		String source = """
				const mare = actor("mare");
				mare.place(260, 480, 390).play("wave").expression("smile");
				const answer = yield choose("马里奥", "下一步呢？", ["挥手", "训练"]);
				if (answer === 1) mare.equip("pistol").play("tac:aim:pistol");
				else mare.equip("none").play("wave");
				yield say("训练员", answer === 1 ? "开始训练。" : "再见！");
				mare.expression("neutral");
				""";
		for (int selection : List.of(0, 1)) {
			try (var js = story(source)) {
				var menu = js.advance(-1);
				assertFalse(menu.ended());
				assertEquals("马里奥", menu.speaker());
				assertEquals("下一步呢？", menu.text());
				assertEquals(List.of("挥手", "训练"), menu.choices());
				assertEquals(3, menu.changes().size());
				assertEquals(new Scene.Placement(260, 480, 390, 0), menu.changes().get(0).placement());
				assertEquals("wave", menu.changes().get(1).pose());
				assertEquals("smile", menu.changes().get(2).expression());
				assertTrue(menu.changes().stream().allMatch(c -> c.id().equals("mare")));
				assertThrows(IllegalArgumentException.class, () -> menu.checkInput(-1));
				assertThrows(IllegalArgumentException.class, () -> menu.checkInput(2));
				menu.checkInput(selection);
				var line = js.advance(selection);
				assertEquals(selection == 1 ? "开始训练。" : "再见！", line.text());
				assertTrue(line.choices().isEmpty());
				assertEquals(2, line.changes().size());
				assertEquals(selection == 1 ? "pistol" : "none", line.changes().get(0).equipment());
				assertEquals(selection == 1 ? "tac:aim:pistol" : "wave", line.changes().get(1).pose());
				assertThrows(IllegalArgumentException.class, () -> line.checkInput(0));
				line.checkInput(-1);
				var last = js.advance(-1);
				assertTrue(last.ended());
				assertEquals(1, last.changes().size());
				assertEquals("neutral", last.changes().getFirst().expression());
				assertThrows(IllegalStateException.class, () -> last.checkInput(-1));
			}
		}
	}

	@Test
	void reportsSyntaxAndRuntimeErrorsAtTheFailingTurn() {
		var syntax = assertThrows(PolyglotException.class, () -> {
			try (var ignored = story("const = ;")) { fail("Invalid JS accepted"); }
		});
		assertTrue(syntax.isSyntaxError());
		assertEquals("test-story.js", syntax.getSourceLocation().getSource().getName());
		try (var js = story("""
				yield say("A", "First line");
				throw new Error("missing cue");
				""")) {
			assertEquals("First line", js.advance(-1).text());
			var error = assertThrows(PolyglotException.class, () -> js.advance(-1));
			assertTrue(error.isGuestException());
			assertTrue(error.getMessage().contains("missing cue"));
		}
	}

	@Test
	void rejectsMalformedYieldsAndNonFinitePlacements() {
		for (String source : List.of("yield 'text';", "yield choose('A','B',[]);",
				"yield choose('A','B',[1]);", "actor('mare').place(NaN,0,100);")) {
			try (var js = story(source)) {
				assertThrows(PolyglotException.class, () -> js.advance(-1), source);
			}
		}
	}

	@Test
	void limitsDialogAndChoiceSize() {
		var max = "文".repeat(24);
		assertDoesNotThrow(() -> new StoryScript.Turn(max, "行".repeat(112), List.of(max, max, max, max), false, List.of()));
		for (String line : List.of(" ", "行".repeat(113)))
			assertThrows(IllegalArgumentException.class, () -> new StoryScript.Turn("A", line, List.of(), false, List.of()));
		assertThrows(IllegalArgumentException.class, () -> new StoryScript.Turn(max + "字", "B", List.of(), false, List.of()));
		for (var choices : List.of(List.of(" "), List.of(max + "字"), List.of("a", "b", "c", "d", "e")))
			assertThrows(IllegalArgumentException.class, () -> new StoryScript.Turn("A", "B", choices, false, List.of()));
		try (var js = story("yield say('A', 'x'.repeat(131073));")) {
			assertThrows(IllegalArgumentException.class, () -> js.advance(-1));
		}
	}

	@Test
	void limitsCommandsBetweenYields() {
		try (var js = story("""
				const a = actor("mare");
				for (let i = 0; i < 256; ++i) a.play("wave");
				yield say("A", "Ready");
				for (let i = 0; i < 257; ++i) a.play("nod");
				yield say("A", "Unreachable");
				""")) {
			assertEquals(256, js.advance(-1).changes().size());
			var error = assertThrows(PolyglotException.class, () -> js.advance(-1));
			assertTrue(error.getMessage().contains("Too many actor commands"));
		}
	}

	@Test
	void statementBudgetResetsPerTurnAndCancelsExcessWork() {
		try (var js = story("""
				let n = 0;
				for (let t = 0; t < 6; ++t) {
				  for (let i = 0; i < 50000; ++i) n++;
				  yield say("A", String(n));
				}
				for (let i = 0; i < 500000; ++i) n++;
				yield say("A", String(n));
				""")) {
			for (int turn = 1; turn <= 6; turn++) assertEquals(Integer.toString(50000 * turn), js.advance(-1).text());
			var error = assertThrows(PolyglotException.class, () -> js.advance(-1));
			assertTrue(error.isResourceExhausted());
		}
	}

	@Test
	void guestCannotLookUpJavaClasses() {
		try (var js = story("""
				const stringClass = Java.type("java.lang.String");
				yield say("A", String(stringClass));
				""")) {
			var denied = assertThrows(PolyglotException.class, () -> js.advance(-1));
			assertTrue(denied.isGuestException());
			assertTrue(denied.getMessage().contains("Java") || denied.getMessage().contains("java.lang.String"));
		}
	}
}
