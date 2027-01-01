package dev.engine_room.flywheel.actorcheck;

import com.elfmcys.ysm.client.render.gpu.PlayerModels;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

import static dev.engine_room.flywheel.actorcheck.Control.*;

public final class ClientScene {
	private static final String[] NAMES = {"local-actor", "blocked", "shade", "hand", "restored", "no-caster", "caster-back"};
	private final boolean iris = System.getProperty("actor.expectedBackend") != null;
	private int stage, tick, errors;
	private PlayerModels.PackStats initial;
	private long previous;
	private int direct, shadowBaseline, suppressedBaseline;

	public ClientScene() {
		if (Boolean.getBoolean("actor.checkWorld")) {
			ActorViewer.skipActor = Samples::skipCaster;
			ActorViewer.measureActor = Samples::measure;
		}
	}

	@SubscribeEvent
	public void begin(RenderFrameEvent.Pre event) {
		previous = PlayerModels.packStats().solved();
	}

	boolean frame(Minecraft mc) {
		if (PlayerModels.packStats().solved() > previous + 1) errors++;
		if (!has("lighting." + stage)) return false;
		String name = NAMES[stage];
		if (++tick == 1) {
			Samples.suppressCaster = iris && stage == 5;
			mc.options.setCameraType(stage == 3 ? CameraType.FIRST_PERSON : CameraType.THIRD_PERSON_FRONT);
			mc.options.hideGui = stage != 3;
			if (stage == 0) PlayerModels.requestSkin("light_probe");
		}
		if (tick == 48) {
			Samples.peak = 0;
			shadowBaseline = Samples.shadow;
			suppressedBaseline = Samples.suppressed;
			initial = PlayerModels.packStats();
		}
		if (tick == 100) ActorViewer.capture(mc, name);
		if (tick < 112 || !has("captured." + name)) return false;
		var stats = PlayerModels.packStats();
		LOG.info("ACTOR_LIGHTING {} skin={} status={} peak={} stats={}", name, PlayerModels.currentSkin(),
				PlayerModels.skinStatus(), Samples.peak, stats);
		check("light_probe".equals(PlayerModels.currentSkin()), "Selected avatar never installed");
		if (iris) {
			check(stats.fallback() == initial.fallback(), "Composite fallback active");
			check(errors == 0 && stats.solved() - initial.solved() <= tick - 48, "Multiple solves per frame");
			if (stage == 3) {
				check(stats.hands() > initial.hands(), "Iris hand pass did not consume an arm");
				check(stats.world() == initial.world(), "Local body also rendered in first person");
			} else {
				check(stats.world() > initial.world() && stats.shadows() > initial.shadows(), "Missing world or shadow");
				check(stats.transparent() > initial.transparent(), "Translucent part missing");
				check(Samples.peak > 0, "No visible body samples");
				if (stage == 5) {
					check(Samples.shadow == shadowBaseline && Samples.suppressed > suppressedBaseline,
							"Only the shadow draw must be suppressed for the negative control");
				} else {
					// The stone roof can win every depth test from the sun's point of view.
					check(Samples.suppressed == suppressedBaseline, "Caster suppressed unexpectedly");
					if (stage != 2) check(Samples.shadow > shadowBaseline, "No sunlit shadow samples");
				}
				if (stage == 0) direct = Samples.peak;
				if (stage == 1) check(Samples.peak > 0 && Samples.peak * 100 < direct * 95, "Foreground did not occlude actor");
			}
		} else check(stats.world() == 0 && stats.shadows() == 0 && stats.hands() == 0, "Iris active without shader pack");
		if (++stage < (iris ? NAMES.length : 5)) {
			signal("lighting.next." + stage);
			tick = 0;
			return false;
		}
		LOG.info("ACTOR_LIGHTING_PASS {} litSamples={} shadowSamples={} material={} glErrors={}",
				stats, Samples.lit, Samples.shadow, Samples.maps, Samples.errors);
		long indirect = PlayerModels.indirectSubmissions();
		LOG.info("ACTOR_LIGHTING_INDIRECT accepted={}", indirect);
		if (Boolean.getBoolean("actor.checkWorld")) {
			check(indirect > 0 && indirect == stats.world() + stats.shadows(), "Body bypassed the world pass");
		} else check(indirect == 0, "Unexpected world path in fallback test");
		if (Boolean.getBoolean("actor.expectMaps")) check(Samples.maps >= 3, "Missing actor or hand PBR maps");
		check(Samples.errors == 0, "GL error or wrong depth target");
		return true;
	}
}
