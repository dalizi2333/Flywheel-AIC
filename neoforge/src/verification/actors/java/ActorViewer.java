package dev.engine_room.flywheel.actorcheck;

import java.io.IOException;
import java.nio.file.Path;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;

import static dev.engine_room.flywheel.actorcheck.Control.LOG;
import static dev.engine_room.flywheel.actorcheck.Control.MODE;
import static dev.engine_room.flywheel.actorcheck.Control.PAIRED;
import static dev.engine_room.flywheel.actorcheck.Control.ROLE;
import static dev.engine_room.flywheel.actorcheck.Control.check;
import static dev.engine_room.flywheel.actorcheck.Control.signal;

@Mod(value = "aic_actor_check", dist = Dist.CLIENT)
public final class ActorViewer {
	static java.util.function.BooleanSupplier skipActor;
	static java.util.function.IntConsumer measureActor;
	static boolean hideSessionStand;
	static int hiddenStandCommands;
	static boolean hideStandGlow;
	static int hiddenGlowLayers;

	public static boolean skipStandGlow() {
		if (!hideStandGlow) return false;
		hiddenGlowLayers++;
		return true;
	}

	interface Shaders {
		boolean shadow();
		String current();
		void toggle(boolean enabled);
	}

	private static Shaders shaders;
	interface Timing {
		void begin();
		void end();

		/** Count baseline draws and world submissions outside the timed frame. */
		boolean hold(int actors, long[] baseline, long... submissions);
	}
	static Timing timing;
	private static boolean disabled;
	private static volatile Throwable captureFailure;

	private final ClientScene scene = new ClientScene();
	private final String expected = System.getProperty("actor.expectedBackend");
	private boolean finished;
	private int checked, direct;

	static boolean shadowPass() {
		return shaders != null && shaders.shadow();
	}

	static void switchPack(boolean enabled) {
		check(shaders != null && disabled == enabled, "Invalid shader transition");
		shaders.toggle(enabled);
		disabled = !enabled;
		LOG.info("ACTOR_PACK enabled={}", enabled);
	}

	public ActorViewer() throws ReflectiveOperationException {
		if (expected != null) {
			shaders = (Shaders) Class.forName(getClass().getPackageName() + ".ShaderCheck").getDeclaredConstructor().newInstance();
		}
		NeoForge.EVENT_BUS.register(scene);
		if (Boolean.getBoolean("actor.timing")) {
			timing = (Timing) Class.forName(getClass().getPackageName() + ".WorldTiming").getDeclaredConstructor().newInstance();
			NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Pre.class, event -> {
				if (!finished) timing.begin();
			});
		}
		NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Post.class, event -> {
			if (finished) return;
			var mc = Minecraft.getInstance();
			try {
				if (timing != null) timing.end();
				if (captureFailure != null) throw captureFailure;
				if (mc.player == null || mc.level == null || mc.getOverlay() != null || mc.screen != null) return;
				if (expected != null) {
					var actual = shaders.current();
					String target = disabled ? "shaders-disabled/flywheel:indirect" : expected;
					check(target.equals(actual), "Expected " + target + ", got " + actual);
					if (disabled) direct++;
					else checked++;
				}
				if (!scene.frame(mc)) return;
				if (expected != null) {
					check(!disabled && checked >= 10, "No stable shader interval");
					if (Boolean.getBoolean("actor.study.adaptive")) {
						check(direct >= 160, "No stable direct interval");
						LOG.info("ACTOR_PACK_RETURN_PASS nativeFrames={} shaderFrames={}", direct, checked);
					}
					LOG.info("ACTOR_SHADER_PASS backend={} frames={}", expected, checked);
				}
				finished = true;
				LOG.info("ACTOR_CLIENT_PASS mode={}", MODE);
				signal(PAIRED ? "scene.complete." + ROLE : "scene.complete");
				mc.stop();
			} catch (Throwable error) {
				finished = true;
				LOG.error("ACTOR_FAIL client", error);
				mc.stop();
			}
		});
	}

	/** Only for the bundled, openly distributed test scene, never for session skins. */
	static void capture(Minecraft mc, String name) {
		Screenshot.takeScreenshot(mc.getMainRenderTarget(), image -> {
			try (image) {
				image.writeToFile(Path.of(name + ".png"));
				signal("captured." + name);
			} catch (IOException | RuntimeException e) {
				captureFailure = e;
			}
		});
	}
}
