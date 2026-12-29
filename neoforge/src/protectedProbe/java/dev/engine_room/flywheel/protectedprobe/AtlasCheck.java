package dev.engine_room.flywheel.protectedprobe;

import static org.lwjgl.opengl.GL33C.*;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.GuiItemAtlas;
import net.minecraft.client.renderer.feature.ItemFeatureRenderer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.item.TrackingItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Exercise actual HUD extraction, atlas allocation and GPU draws. Copies never touch an inventory. */
public final class AtlasCheck {
	private static final Map<Object, Tile> TILES = new LinkedHashMap<>();
	private static final int FRAMES = 6;
	private static int phase = -1, frames, redraws, glints, samples;
	private static String role;
	private static ItemStack[] icons;
	private static Tile drawing;

	private AtlasCheck() {}

	static void install() {
		NeoForge.EVENT_BUS.addListener(RenderGuiEvent.Pre.class, event -> {
			if (icons == null) return;
			for (int i = 0; i < icons.length; ++i) event.getGuiGraphics().item(icons[i], 4 + 20 * i, 4);
		});
	}

	static boolean matches(String client, int step, ItemStack plain, SlotCheck.Icon base, ItemStack marked, SlotCheck.Icon skin) {
		if (step == 2 || step == 4 || step == 6) return true;
		if (phase == step) return icons == null;
		phase = step;
		role = client;
		frames = redraws = glints = samples = 0;
		icons = new ItemStack[]{plain.copy(), plain.copy(), marked.copy(), marked.copy()};
		for (int i = 0; i < icons.length; i++) {
			boolean foil = (i & 1) != 0;
			if (foil) icons[i].set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
			var icon = i < 2 ? base : skin;
			var state = new TrackingItemStackRenderState();
			var mc = Minecraft.getInstance();
			mc.getItemModelResolver().updateForTopItem(state, icons[i], ItemDisplayContext.GUI, mc.level, mc.player, 0);
			var key = List.copyOf((List<?>) state.getModelIdentity());
			if (state.isAnimated() != foil || key.equals(icon.identity()) == foil)
				throw new AssertionError("Missing static/foil distinction");
			var old = TILES.putIfAbsent(key, new Tile(icon.type(), foil));
			if (old != null && (old.type != icon.type() || old.foil != foil)) throw new AssertionError("Atlas key collision");
		}
		if (TILES.size() != (base.equals(skin) ? 2 : 4)) throw new AssertionError("Unexpected number of icon keys");
		return false;
	}

	public static void lookup(TrackingItemStackRenderState item, GuiItemAtlas.SlotView slot) {
		if (icons == null) return;
		var tile = TILES.get(item.getModelIdentity());
		if (tile == null) return;
		if (slot == null || item.isAnimated() != tile.foil || tile.slot != null && !tile.slot.equals(slot))
			throw new AssertionError("Invalid slot reuse");
		tile.slot = slot;
	}

	public static void begin(ItemStackRenderState item) {
		if (icons != null && item instanceof TrackingItemStackRenderState tracked) {
			drawing = TILES.get(tracked.getModelIdentity());
			if (drawing != null) drawing.draws++;
		}
	}

	public static void end() {
		drawing = null;
	}

	public static boolean draw(RenderType type, RenderPass pass, int base, int first, int count, int instances) {
		if (drawing == null) return false;
		int query = glGenQueries();
		try {
			glBeginQuery(GL_SAMPLES_PASSED, query);
			try {
				pass.drawIndexed(base, first, count, instances);
			} finally {
				glEndQuery(GL_SAMPLES_PASSED);
			}
			int passed = glGetQueryObjecti(query, GL_QUERY_RESULT);
			if (type == drawing.type) drawing.base += passed;
			else if (type == ItemFeatureRenderer.getFoilRenderType(drawing.type, true)) {
				drawing.overlay += passed;
				drawing.glints++;
			} else throw new AssertionError("Unexpected gun icon pass " + type);
		} finally {
			glDeleteQueries(query);
		}
		return true;
	}

	static void finishFrame() {
		if (icons == null) return;
		var used = new HashSet<GuiItemAtlas.SlotView>();
		for (var tile : TILES.values()) {
			if (tile.slot == null || !used.add(tile.slot)) throw new AssertionError("Missing or aliased GUI slot");
			if (tile.draws > 1 || tile.draws != 0 && tile.base == 0 || tile.glints != (tile.foil ? 1 : 0)
					|| tile.foil && (tile.overlay == 0 || tile.overlay > tile.base)
					|| !tile.foil && frames > 0 && tile.draws != 0)
				throw new AssertionError("Bad icon frame " + frames + " foil=" + tile.foil + " draws=" + tile.draws
						+ "/" + tile.glints + " samples=" + tile.base + "/" + tile.overlay);
			if (!tile.foil) redraws += tile.draws;
			glints += tile.glints;
			samples += tile.overlay;
			tile.slot = null;
			tile.base = tile.overlay = tile.draws = tile.glints = 0;
		}
		if (++frames < FRAMES) return;
		// A has no marked stack in its own inventory after pickup. Regrant must populate a new static slot.
		if (Probe.A.equals(role) && (phase == 7 || phase == 9) && redraws != 1)
			throw new AssertionError("Expected one cold redraw on remote regrant, got " + redraws);
		LogUtils.getLogger().info("ATLAS_PASS {} phase={} frames={} keys={} cold={} steady=0 glints={} samples={}",
				role, phase, frames, TILES.size(), redraws, glints, samples);
		TILES.clear();
		icons = null;
	}

	private static final class Tile {
		final RenderType type;
		final boolean foil;
		int draws, base, glints, overlay;
		GuiItemAtlas.SlotView slot;

		Tile(RenderType type, boolean foil) {
			this.type = type;
			this.foil = foil;
		}
	}
}
