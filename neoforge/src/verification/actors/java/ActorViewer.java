package dev.engine_room.flywheel.actorcheck;

import java.io.IOException;
import java.nio.file.Path;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;

import static dev.engine_room.flywheel.actorcheck.Control.*;

@Mod(value = "aic_actor_check", dist = Dist.CLIENT)
public final class ActorViewer {
	private final ClientScene scene = new ClientScene();
	private boolean finished;
	private static volatile Throwable captureFailure;

	public ActorViewer() {
		NeoForge.EVENT_BUS.register(scene);
		NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Post.class, event -> {
			if (finished) return;
			var mc = Minecraft.getInstance();
			try {
				if (captureFailure != null) throw captureFailure;
				if (mc.player == null || mc.level == null || mc.getOverlay() != null || mc.screen != null) return;
				if (!scene.frame(mc)) return;
				finished = true;
				LOG.info("ACTOR_CLIENT_PASS mode={}", MODE);
				signal("scene.complete");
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
