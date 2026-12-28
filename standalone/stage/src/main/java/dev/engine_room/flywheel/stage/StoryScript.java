package dev.engine_room.flywheel.stage;

import java.io.OutputStream;
import java.util.List;

import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.EnvironmentAccess;
import org.graalvm.polyglot.HostAccess;
import org.graalvm.polyglot.ResourceLimits;
import org.graalvm.polyglot.Source;
import org.graalvm.polyglot.Value;
import org.graalvm.polyglot.io.IOAccess;

import com.google.gson.Gson;
import dev.engine_room.flywheel.scene.Scene;

/** One JS generator per playthrough. Only a JSON description of a turn leaves the guest context. */
final class StoryScript implements AutoCloseable {
	private static final Gson JSON = new Gson();
	private static final String DRIVER = """
			(run, messages) => {
			  const changes = [];
			  function actor(id) {
			    const send = change => {
			      if (changes.length >= 256) throw Error("Too many actor commands before yield");
			      changes.push({id, ...change});
			      return self;
			    };
			    const self = Object.freeze({
			      place(x,y,height,yaw=0) {
			        if (![x,y,height,yaw].every(Number.isFinite)) throw Error("Invalid placement");
			        return send({placement:{x,y,height,yaw}});
			      },
			      play(pose) { return send({pose}); },
			      physics(enabled) {
			        if (typeof enabled !== "boolean") throw Error("Expected a boolean physics switch");
			        return send({physics:enabled});
			      },
			      expression(expression) { return send({expression}); },
			      equip(equipment) { return send({equipment}); }
			    });
			    return self;
			  }
			  const say = (speaker,text) => ({speaker,text,choices:[]});
			  const choose = (speaker,text,choices) => {
			    if (!Array.isArray(choices) || !choices.length) throw Error("Missing choices");
			    return {speaker,text,choices};
			  };
			  const entries = JSON.parse(messages);
			  const line = (id,choices=[]) => {
			    if (typeof id !== "string" || !/^[A-Za-z0-9_.-]{1,128}$/.test(id)) throw Error("Invalid line ID");
			    return {key:id, speaker:"", text:"…", choices};
			  };
			  const passage = (prefix, first, last) => {
			    if (typeof prefix !== "string" || !Number.isInteger(first) || !Number.isInteger(last)
			            || first < 0 || last < first || last > 100000) throw Error("Invalid passage");
			    line(prefix + last);
			    return {...line(prefix + first), series:{prefix,first,last}};
			  };
			  const awards = [];
			  const unlock = id => {
			    if (typeof id !== "string" || !/^[A-Za-z0-9_.-]{1,128}$/.test(id) || awards.length >= 32)
			      throw Error("Invalid achievement");
			    awards.push(id);
			  };
			  let light;
			  const lighting = (direction, radiance, ambient) => {
			    const valid = v => Array.isArray(v) && v.length === 3 && [...v].every(Number.isFinite);
			    if (!valid(direction) || !valid(radiance) || !Number.isFinite(ambient)) throw Error("Invalid light");
			    light = {direction:[...direction],radiance:[...radiance],ambient,pbr:true};
			  };
			  const iterator = run(actor, say, choose, key => Object.hasOwn(entries, key) ? entries[key] : key, line, unlock, passage, lighting);
			  return answer => {
			    const {value,done} = iterator.next(answer);
			    const line = done ? say("", "") : value;
			    if (typeof line?.speaker !== "string" || typeof line?.text !== "string"
			        || !Array.isArray(line.choices) || line.choices.some(x => typeof x !== "string"))
			      throw Error("Expected yield say(...) or yield choose(...)");
			    return JSON.stringify({speaker:line.speaker,text:line.text,choices:line.choices,
			      ended:done,light,changes:changes.splice(0),key:line.key || "", series:line.series, awards:awards.splice(0)});
			  };
			}
			""";

	record Change(String id, String pose, String expression, String equipment, Scene.Placement placement, Boolean physics) {
		void validate(Scene scene) {
			var state = scene.state(id);
			if (pose == null && expression == null && equipment == null && placement == null && physics == null)
				throw new IllegalArgumentException("Missing actor change for " + id);
			check(pose, state.poses(), "pose");
			check(expression, state.expressions(), "expression");
			check(equipment, state.items(), "equipment");
		}
		private void check(String value, List<String> allowed, String type) {
			if (value != null && !allowed.contains(value))
				throw new IllegalArgumentException(id + " has no " + type + " " + value + ". Available " + allowed);
		}
		void apply(Scene scene) {
			if (placement != null) scene.place(id, placement.x(), placement.y(), placement.height(), placement.yaw());
			if (pose != null) scene.play(id, pose);
			if (physics != null) scene.physics(id, physics);
			if (expression != null) scene.expression(id, expression);
			if (equipment != null) scene.equip(id, equipment);
		}
	}

	record Series(String prefix, int first, int last) {}
	record Turn(String speaker, String text, List<String> choices, boolean ended, List<Change> changes,
			String key, List<String> awards, Series series, StageLight light) {
		Turn(String speaker, String text, List<String> choices, boolean ended, List<Change> changes) {
			this(speaker,text,choices,ended,changes,"",List.of(),null,null);
		}
		Turn {
			awards = List.copyOf(awards);
			choices = List.copyOf(choices);
			changes = List.copyOf(changes);
			if (!ended && (text.isBlank() || text.length() > 112 || speaker.length() > 24))
				throw new IllegalArgumentException("Expected 1–112 characters per line and a speaker up to 24 characters");
			if (choices.size() > 4 || choices.stream().anyMatch(s -> s.isBlank() || s.length() > 24))
				throw new IllegalArgumentException("Expected up to four choices with 1–24 characters each");
		}

		void checkInput(int answer) {
			if (ended) throw new IllegalStateException("End of story. Use restart.");
			if (choices.isEmpty() ? answer != -1 : answer < 0 || answer >= choices.size())
				throw new IllegalArgumentException(choices.isEmpty() ? "Use next" : "Choose an index from 0 to " + (choices.size()-1));
		}
	}

	private final Context context;
	private final Value next;

	static Context newContext() {
		var limits = ResourceLimits.newBuilder().statementLimit(200_000, null).build();
		return Context.newBuilder("js").allowHostAccess(HostAccess.NONE).allowHostClassLookup(n -> false)
				.allowCreateThread(false).allowCreateProcess(false).allowNativeAccess(false)
				.allowEnvironmentAccess(EnvironmentAccess.NONE).allowIO(IOAccess.NONE)
				.out(OutputStream.nullOutputStream()).err(OutputStream.nullOutputStream())
				.option("engine.WarnInterpreterOnly", "false").resourceLimits(limits).build();
	}

	StoryScript(String script, String name) { this(script, name, "{}"); }

	StoryScript(String script, String name, String translations) {
		context = newContext();
		try {
			var source = Source.newBuilder("js", "(function* (actor,say,choose,t,line,unlock,passage,lighting) { 'use strict';\n" + script + "\n})", name)
					.buildLiteral();
			next = context.eval("js", DRIVER).execute(context.eval(source), translations);
		} catch (RuntimeException | Error e) {
			close();
			throw e;
		}
	}

	private Series series;
	private StageLight seriesLight;
	private int cursor;

	// A plain run has no per-line JS, choices, achievements or pose changes. Only the landing row needs resolving.
	int skipPlain(List<Integer> answers, int index) {
		if (series == null) return index;
		int until = Math.min(index + series.last - cursor, answers.size() - 1);
		while (index < until && answers.get(index) == -1) {
			index++;
			cursor++;
		}
		return index;
	}

	Turn advance(int answer) {
		if (series != null && cursor < series.last) {
			if (answer != -1) throw new IllegalArgumentException("Use next");
			return new Turn("", "…", List.of(), false, List.of(), series.prefix + (++cursor), List.of(), null, seriesLight);
		}
		context.resetLimits();
		var json = next.execute(answer).asString();
		if (json.length() > 131072) throw new IllegalArgumentException("Oversized story turn");
		var turn = JSON.fromJson(json, Turn.class);
		series = turn.series;
		seriesLight = turn.light;
		if (series != null) cursor = series.first;
		return turn;
	}

	@Override public void close() { context.close(true); }
}
