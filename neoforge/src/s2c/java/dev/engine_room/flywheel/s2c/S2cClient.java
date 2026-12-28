package dev.engine_room.flywheel.s2c;

import static dev.engine_room.flywheel.s2c.Probe.*;

import java.io.IOException;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import dev.engine_room.flywheel.api.skin.EntitySkins;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.renderer.entity.state.SheepRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.item.DyeColor;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;

/** A test-only local catalog. Never changes the sheep's underlying synchronized color. */
@Mod(value = "flywheel_s2c", dist = Dist.CLIENT)
public final class S2cClient {
	private static final Map<UUID, Integer> packets = new HashMap<>();
	// Sample once per JVM. The original process can never consume its own restart marker.
	private static final boolean RESTART_AT_LAUNCH = has(A + ".restart");
	private static UUID target;
	private static DyeColor extracted;
	private String viewer;
	private int phase;
	private int frames;
	private int attempts;
	private CompletableFuture<Boolean> image;
	private boolean finished;

	public S2cClient() {
		NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Post.class, event -> {
			if (finished) return;
			var mc = Minecraft.getInstance();
			try {
				step(mc);
			} catch (Exception | AssertionError error) {
				finished = true;
				fail(viewer == null ? "client" : viewer, error);
				mc.stop();
			} finally {
				extracted = null;
			}
		});
	}

	public static void packet(Entity entity) {
		int count = packets.merge(entity.getUUID(), 1, Integer::sum);
		LogUtils.getLogger().info("S2C_UPDATE {} #{} {}", entity.getUUID(), count, EntitySkins.current(entity, ADAPTER));
	}

	public static void extract(Sheep sheep, SheepRenderState state) {
		if (!sheep.getUUID().equals(target)) return;
		var id = EntitySkins.current(sheep, ADAPTER);
		if (GOLD.equals(id)) state.woolColor = DyeColor.YELLOW;
		if (PINK.equals(id)) state.woolColor = DyeColor.MAGENTA;
		extracted = state.woolColor;
	}

	private void step(Minecraft mc) throws IOException {
		check(viewer + " phase " + phase + ", frames " + frames);
		if (mc.player == null || mc.level == null || mc.getOverlay() != null || mc.screen != null) return;
		if (viewer == null) {
			viewer = mc.getUser().getName();
			if (!A.equals(viewer) && !B.equals(viewer)) throw new AssertionError("Unexpected viewer");
			if (A.equals(viewer) && RESTART_AT_LAUNCH) {
				if (!has("server.detached")) throw new AssertionError("ViewerA restarted before disconnect");
				phase = REJOINED;
				mark(A + ".rejoined");
				LogUtils.getLogger().info("S2C_CLIENT_REJOINED {}", viewer);
			} else {
				mark(viewer + ".ready");
				LogUtils.getLogger().info("S2C_CLIENT_READY {}", viewer);
			}
		}
		if (!has("phase" + phase)) return;
		if (target == null) target = UUID.fromString(Files.readString(DIR.resolve("target")));
		boolean first = A.equals(viewer);
		int received = packets.getOrDefault(target, 0);
		if (phase == AWAY && first) {
			if (received != 3) throw new AssertionError("Unexpected update while leaving");
			if (mc.level.getEntity(target) != null || extracted != null) {
				frames = 0;
				return;
			}
			if (++frames < 8) return;
			frames = 0;
			LogUtils.getLogger().info("S2C_UNTRACK_PASS {} sheep={} packets={}", viewer, target, received);
			mark(viewer + ".ack" + phase++);
			return;
		}
		if (phase == RESTART) {
			if (first) {
				if (received != 4) throw new AssertionError("Unexpected update before logout");
				finished = true;
				LogUtils.getLogger().info("S2C_CLIENT_RESTART {}", viewer);
				mark(viewer + ".restart");
				mc.disconnectWithProgressScreen();
				mc.stop();
				return;
			}
			if (!has("server.detached")) return;
		}
		if (!(mc.level.getEntity(target) instanceof Sheep sheep)) return;
		int expectedPackets = phase == CLEAR ? 2 : !first || phase == REJOINED ? 1 : phase == BACK ? 4 : phase + 1;
		if (received < expectedPackets) return;
		if (received > expectedPackets) throw new AssertionError("Unexpected update #" + received);
		var expected = phase == CLEAR ? null : !first ? PINK : phase == 1 ? null : GOLD;
		var wool = expected == null ? DyeColor.WHITE : first ? DyeColor.YELLOW : DyeColor.MAGENTA;
		if (sheep.getColor() != DyeColor.WHITE || !Objects.equals(EntitySkins.current(sheep, ADAPTER), expected))
			throw new AssertionError("Unexpected binding or synchronized wool");
		mc.player.setYRot(first ? -18.435f : 18.435f);
		mc.player.setXRot(13);
		if (extracted != wool) {
			frames = 0;
			return;
		}
		if (++frames < 8) return;
		if (image == null) {
			var result = image = new CompletableFuture<>();
			String name = viewer + "-" + phase + ".png";
			Screenshot.takeScreenshot(mc.getMainRenderTarget(), pixels -> {
				try (pixels) {
					pixels.writeToFile(DIR.resolve(name));
					result.complete(matches(pixels, wool));
				} catch (Exception e) {
					result.completeExceptionally(e);
				}
			});
			return;
		}
		if (!image.isDone()) return;
		boolean matched = image.join();
		frames = 0;
		image = null;
		if (!matched) {
			if (++attempts >= 12) throw new AssertionError("Wool not visible in framebuffer: " + wool);
			return;
		}
		attempts = 0;
		LogUtils.getLogger().info("S2C_CLIENT_PHASE {} {} sheep={} packets={} wool={}", viewer, phase, target, received, wool);
		if (phase < CLEAR) {
			mark(viewer + ".ack" + phase++);
		} else {
			mark(viewer + ".pass");
			LogUtils.getLogger().info("S2C_CLIENT_PASS {}", viewer);
			finished = true;
			mc.stop();
		}
	}

	// Broad color bands in a small central patch tolerate ordinary Minecraft lighting and the crosshair.
	private static boolean matches(NativeImage pixels, DyeColor wool) {
		int w = pixels.getWidth(), h = pixels.getHeight();
		int radius = Math.max(1, Math.min(w, h) / 14);
		int hits = 0;
		for (int y = h / 2 - radius; y < h / 2 + radius; y++) {
			for (int x = w / 2 - radius; x < w / 2 + radius; x++) {
				int rgb = pixels.getPixel(x, y);
				int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
				if (switch (wool) {
					case YELLOW -> r > 55 && g > 42 && r > 1.6 * b && g > 1.6 * b;
					case MAGENTA -> r > 45 && b > 40 && r > 1.3 * g && b > 1.25 * g;
					case WHITE -> r > 80 && Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b)) < 32;
					default -> false;
				}) hits++;
			}
		}
		return hits >= radius * radius / 2;
	}
}
