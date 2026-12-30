package dev.engine_room.flywheel.actorcheck;

import java.io.IOException;
import java.nio.file.Path;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;

import static dev.engine_room.flywheel.actorcheck.Control.*;

@Mod(value = "aic_actor_check", dist = Dist.CLIENT)
public final class ActorViewer {
	private static BooleanSupplier shadows = () -> false;
	private static volatile Throwable captureFailure;

	private final ClientScene scene = new ClientScene();
	private final String expected = System.getProperty("actor.expectedBackend");
	private final Supplier<?> backend;
	private boolean finished;
	private int checked;

	static boolean shadowPass() {
		return shadows.getAsBoolean();
	}

	public ActorViewer() throws ReflectiveOperationException {
		if (expected != null) {
			var probe = Class.forName(getClass().getPackageName() + ".ShaderCheck").getDeclaredConstructor().newInstance();
			backend = (Supplier<?>) probe;
			shadows = (BooleanSupplier) probe;
		} else {
			backend = null;
		}
		NeoForge.EVENT_BUS.register(scene);
		NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Post.class, event -> {
			if (finished) return;
			var mc = Minecraft.getInstance();
			try {
				if (captureFailure != null) throw captureFailure;
				if (mc.player == null || mc.level == null || mc.getOverlay() != null || mc.screen != null) return;
				if (expected != null) {
					var actual = backend.get();
					check(expected.equals(actual), "Expected " + expected + ", got " + actual);
					checked++;
				}
				if (!scene.frame(mc)) return;
				if (expected != null) {
					check(checked >= 10, "No stable shader interval");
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
