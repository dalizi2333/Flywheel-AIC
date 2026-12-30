package dev.engine_room.flywheel.actorcheck;

import static org.lwjgl.opengl.GL33C.*;

import java.util.Arrays;
import java.util.List;

import com.mojang.blaze3d.opengl.GlTexture;
import dev.engine_room.flywheel.protectedprobe.PairedFrames;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.GuiItemAtlas;
import net.minecraft.client.renderer.item.TrackingItemStackRenderState;
import net.minecraft.world.item.ItemDisplayContext;

import static dev.engine_room.flywheel.actorcheck.Control.*;

/** Time the normal hotbar lookup. Schedule invalidation one frame ahead via the public animated flag. */
public final class AtlasTiming {
	private static final int WARM = 120;
	private static Object identity;
	private static PairedFrames clock;
	private static GuiItemAtlas.SlotView slot;
	private static int[] reference;
	private static int lookups, redraws, samples, pixels, readyChecks, redrawChecks;
	private static boolean scheduled, active, redraw, cleared;

	private AtlasTiming() {}

	static void start(Minecraft mc) {
		var state = new TrackingItemStackRenderState();
		mc.getItemModelResolver().updateForTopItem(state, mc.player.getMainHandItem(), ItemDisplayContext.GUI, mc.level, mc.player, 0);
		check(!state.isAnimated(), "Expected a static icon");
		identity = List.copyOf((List<?>) state.getModelIdentity());
		clock = PairedFrames.atlas(WARM, Boolean.getBoolean("hand.reverse"));
	}

	public static void begin(TrackingItemStackRenderState item) {
		if (identity == null || !identity.equals(item.getModelIdentity())) return;
		check(++lookups == 1 && !item.isAnimated(), "Unstable hotbar identity");
		// The allocator releases an animated key at endFrame. This leaves the pixels, UVs and item unchanged.
		if (!scheduled ? clock.grouped() : clock.nextGrouped()) item.setAnimated();
		if (scheduled) {
			redraw = clock.grouped();
			active = true;
			clock.begin();
		}
	}

	public static void redraw(boolean clear) {
		if (active) {
			redraws++;
			cleared = clear;
		}
	}

	public static void end(GuiItemAtlas.SlotView current) {
		if (!active) return;
		clock.end();
		active = false;
		check(current != null && (slot == null || slot.equals(current)), "Missing or moved atlas slot");
		slot = current;
		check(redraw ? redraws == 1 && cleared : redraws == 0, "Unexpected atlas redraw");
		samples++;
	}

	static boolean frame(int vertices) {
		check(!active && lookups == 1, "No single hotbar lookup this frame");
		if (scheduled && (samples <= 2 || samples == 2 * WARM - 1 || samples == 2 * WARM || clock.done())) {
			compareIcon();
		}
		lookups = redraws = 0;
		cleared = false;
		scheduled = true;
		if (!clock.done()) return false;
		check(readyChecks >= 2 && redrawChecks >= 2, "Missing bitmap comparisons");
		clock.reportAtlas();
		LOG.info("HAND_ATLAS_PASS vertices={} reverse={} frames={} readyChecks={} redrawChecks={} pixels={} slotSize={} lookupsPerFrame=1",
				vertices, Boolean.getBoolean("hand.reverse"), samples, readyChecks, redrawChecks, pixels,
				(int) Math.sqrt(reference.length));
		identity = null;
		clock = null;
		slot = null;
		reference = null;
		return true;
	}

	// Only during warmup or after the last sample. Compare the whole RGBA tile including transparent edges.
	private static void compareIcon() {
		var texture = (GlTexture) slot.textureView().texture();
		int width = texture.getWidth(0), height = texture.getHeight(0);
		int x = Math.round(slot.u0() * width), y = Math.round(slot.v1() * height);
		int n = Math.round(slot.u1() * width) - x;
		check(n > 0 && n == Math.round(slot.v0() * height) - y, "Unexpected slot shape");
		int previous = glGetInteger(GL_TEXTURE_BINDING_2D);
		var raw = new int[width * height];
		try {
			glBindTexture(GL_TEXTURE_2D, texture.glId());
			glGetTexImage(GL_TEXTURE_2D, 0, GL_RGBA, GL_UNSIGNED_BYTE, raw);
		} finally {
			glBindTexture(GL_TEXTURE_2D, previous);
		}
		var icon = new int[n * n];
		for (int row = 0; row < n; row++) System.arraycopy(raw, (y + row) * width + x, icon, row * n, n);
		if (reference == null) {
			reference = icon;
			for (int color : icon) if ((color >>> 24) != 0) pixels++;
			check(pixels >= 32, "No visible slot pixels");
		} else {
			check(Arrays.equals(reference, icon), "Icon changed on redraw");
		}
		if (redraw) redrawChecks++;
		else readyChecks++;
	}
}
