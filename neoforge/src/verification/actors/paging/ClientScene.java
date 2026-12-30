package dev.engine_room.flywheel.actorcheck;

import java.util.Arrays;

import org.joml.Matrix3f;
import org.joml.Matrix4f;

import com.mojang.blaze3d.platform.NativeImage;
import dev.engine_room.flywheel.backend.actor.ActorMesh;
import dev.engine_room.flywheel.backend.actor.ActorPose;
import dev.engine_room.flywheel.backend.actor.ActorRenderer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import static dev.engine_room.flywheel.actorcheck.Control.*;

/** Live color readback for three pages, including a skipped middle page and a reused mutable pose. */
public final class ClientScene {
	private static final int COUNT = 257;
	private final ActorPose pose = new ActorPose();
	private final Matrix4f transform = new Matrix4f();
	private final Matrix3f normal = new Matrix3f();
	private ActorMesh mesh;
	private ActorRenderer renderer;
	private DynamicTexture white, split;
	private final Matrix4f uv = new Matrix4f();
	private int[] reference;
	private int ticks, phase;
	private volatile int[] pixels;
	private boolean pending, closed;
	private Throwable failure;

	private void open() {
		var counts = new int[COUNT];
		Arrays.fill(counts, 4);
		mesh = new ActorMesh(counts, (part, out) -> {
			int color = switch (part) {
				case 127 -> 0xFFFF0000;
				case 126, 128 -> 0xFF00FF00;
				case 256 -> 0xFF0000FF;
				default -> 0xFFFF00FF;
			};
			out.vertex(-.32f, -.32f, 0, color, 0, 0, 0, 0, 1);
			out.vertex(.32f, -.32f, 0, color, 1, 0, 0, 0, 1);
			out.vertex(.32f, .32f, 0, color, 1, 1, 0, 0, 1);
			out.vertex(-.32f, .32f, 0, color, 0, 1, 0, 0, 1);
		});
		white = new DynamicTexture("Actor test", 1, 1, true);
		white.getPixels().setPixel(0, 0, -1);
		white.upload();
		split = new DynamicTexture("Actor test UV", 2, 1, true);
		split.getPixels().setPixel(0, 0, 0);
		split.getPixels().setPixel(1, 0, -1);
		split.upload();
		renderer = new ActorRenderer();
		check(renderer.supports(RenderPipelines.ENTITY_CUTOUT), "Missing two-sided entity shader");
		check(!renderer.supports(RenderPipelines.ENTITY_CUTOUT_DISSOLVE), "Unsupported shader accepted");
	}

	private void slot(int index, float x, boolean show) {
		pose.set(index, transform.translation(x, 0, 3), normal);
		if (show) pose.show(index);
	}

	@SubscribeEvent
	public void draw(RenderLevelStageEvent.AfterOpaqueFeatures event) {
		if (ticks < 1 || closed || failure != null) return;
		try {
			if (renderer == null) open();
			pose.reset(COUNT, 1, 1, 1, 1, phase == 7 ? 0 : 0xF000F0, OverlayTexture.NO_OVERLAY);
			slot(127, -1, phase != 2);
			slot(phase >= 6 ? 126 : 128, 0, phase != 1);
			slot(256, 1, phase != 2);
			// Slots 126 and 127 share a draw. Also verify an override on a separate page,
			// then restore inherited light on the same mutable palette in phase 8.
			if (phase == 6 || phase == 7) {
				int light = phase == 6 ? 0 : 0xF000F0;
				pose.set(126, transform.translation(0, 0, 3), normal, light);
				pose.set(256, transform.translation(1, 0, 3), normal, light);
			}
			int draws;
			if (phase == 3 || phase == 4) {
				float offset = phase == 3 ? .25f : .75f;
				draws = renderer.draw(mesh, pose, ticks, RenderPipelines.ENTITY_CUTOUT, split,
						uv.translation(offset, 0, 0).scale(0, 1, 1));
			} else {
				draws = renderer.draw(mesh, pose, ticks, RenderPipelines.ENTITY_CUTOUT, phase == 5 ? split : white);
			}
			check(draws == (phase < 3 ? 3 - phase : phase >= 6 ? 2 : 3), "Wrong number of pages " + draws);
			pose.reset(COUNT, 1, 1, 1, 1, 0, 0);
			pose.show(127);
			check(renderer.draw(mesh, pose, ticks, RenderPipelines.ENTITY_CUTOUT, white) == 0, "Old page reused");
		} catch (Throwable error) {
			failure = error;
		}
	}

	boolean frame(Minecraft mc) {
		if (failure != null) throw new AssertionError(failure);
		if (!has("paging.ready")) return false;
		mc.options.hideGui = true;
		check(++ticks < 400, "No readback");
		if (renderer == null || ticks < 32) return false;
		if (!pending) {
			pending = true;
			Screenshot.takeScreenshot(mc.getMainRenderTarget(), img -> {
				try (img) {
					pixels = analyze(img);
				}
			});
			return false;
		}
		if (pixels == null) return false;
		LOG.info("AIC_SCENE page={} rgb={}", phase, Arrays.toString(pixels));
		if (phase == 0) reference = pixels.clone();
		for (int i = 0; i < 3; i++) {
			boolean expected = phase != 3 && (i == 1 ? phase != 1 : phase != 2);
			if (phase == 4) check(Math.abs(pixels[i] - reference[i]) < 50, "White UV sample " + i);
			if (phase == 5) check(Math.abs(2 * pixels[i] - reference[i]) < 200, "UV matrix leaked " + i);
			if (phase >= 6) {
				boolean lit = phase == 8 || (phase == 6 ? i == 0 : i != 0);
				check(lit ? pixels[i + 4] >= reference[i + 4] - 12 : pixels[i + 4] + 30 < reference[i + 4],
						"Wrong light at phase " + phase + " channel " + i);
				if (!lit) continue;
			}
			check(expected ? pixels[i] > 500 : pixels[i] < 50, "Page " + i + " visibility at phase " + phase);
		}
		check(pixels[3] < 50, "Stale slot or vertex offset");
		pixels = null;
		pending = false;
		if (++phase < 9) return false;
		closed = true;
		mesh.close();
		mesh.close();
		renderer.close();
		renderer.close();
		white.close();
		split.close();
		return true;
	}

	private static int[] analyze(NativeImage img) {
		int[] counts = new int[7];
		for (int y = 0; y < img.getHeight(); y++) {
			for (int x = 0; x < img.getWidth(); x++) {
				int rgb = img.getPixel(x, y);
				int r = rgb >>> 16 & 255, g = rgb >>> 8 & 255, b = rgb & 255;
				if (g < 15 && b < 15) counts[4] = Math.max(counts[4], r);
				if (r < 15 && b < 15) counts[5] = Math.max(counts[5], g);
				if (r < 15 && g < 15) counts[6] = Math.max(counts[6], b);
				if (r > 45 && g < 15 && b < 15) counts[0]++;
				if (g > 45 && r < 15 && b < 15) counts[1]++;
				if (b > 45 && g < 15 && r < 15) counts[2]++;
				if (r > 45 && g < 15 && b > 45) counts[3]++;
			}
		}
		return counts;
	}
}
