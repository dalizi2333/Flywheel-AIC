package dev.engine_room.flywheel.protectedprobe;

import static dev.engine_room.flywheel.protectedprobe.Probe.*;

import java.util.List;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.tacz.guns.client.renderer.item.ItemSkins;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

/** Exercise the actual TaCZ caches without placing 48 guns in the scene. Never close borrowed resources here. */
final class BurstCheck {
	private static final Object HAND = new Object(), WORLD = new Object();
	private static final String[] NAMES = {"rim", "plate", "axle"};
	private static final int[] LIGHTS = {0xf000f0, 0xf000f0, 0xf000f0};
	private static GpuBuffer hand, world;
	private static ItemSkins.DisplayModel borrowed;
	private static GunCheck.Image base, icon;
	private static int checked = -1;

	static boolean matches(Minecraft mc, boolean first, int phase) {
		if (mc.level == null || mc.player == null || mc.screen != null || mc.getOverlay() != null) return false;
		if (REUSE) return reuse(mc, first, phase);
		if (!first) return true; // B's empty ledger and all 48 bindings are checked every frame.
		int from = switch (phase) {
		case 1 -> 0;
		case 2 -> BATCH - 1;
		case 5 -> BATCH;
		default -> KEYS.size();
		};
		int end = phase == 1 || phase == 2 ? BATCH : KEYS.size();
		boolean ready = true;
		for (int i = 0; i < KEYS.size(); i++) {
			var key = KEYS.get(i);
			int deliveries = i < BATCH ? (phase >= 4 ? 2 : phase >= 1 ? 1 : 0) : (phase == 5 ? 1 : 0);
			if (Receipt.models(key) != deliveries || Receipt.clears(key) != (i < CLEARS[phase] ? 1 : 0))
				throw new AssertionError("Wrong burst receipt for " + key);
			boolean live = ItemSkins.model(key) != null;
			long revision = ItemSkins.revision(key);
			if (phase >= 4 && i < BATCH && (live || revision != 0))
				throw new AssertionError("Replayed revision revived " + key);
			boolean expected = i >= from && i < end;
			if (live != expected || revision != (expected ? 1 : 0)) ready = false;
		}
		if (!ready) return false; // The render thread drains multiple frames per batch.
		return shared(KEYS.subList(from, end), phase);
	}

	private static boolean reuse(Minecraft mc, boolean first, int phase) {
		var keys = ReuseFixture.keys(first ? A : B);
		var active = first ? ReuseFixture.activeKeys(phase, true) : List.<Identifier>of();
		for (int i = 0; i < (first ? ReuseFixture.inventorySize(phase) : BATCH); i++) {
			var stack = mc.player.getInventory().getItem(9 + i);
			var key = keys.get(i);
			if (!key.equals(ItemSkins.displayKey(stack)) ||
					!java.util.Objects.equals(ItemSkins.modelKey(stack), active.contains(key) ? key : null)) return false;
		}
		if (!first) return true;
		for (var key : KEYS) {
			if ((ItemSkins.model(key) != null) != active.contains(key) ||
					(ItemSkins.revision(key) > 0) != active.contains(key)) return false;
		}
		if (phase == 1) {
			for (var key : active)
				if (Receipt.models(key) + Receipt.references(key) != 1) throw new AssertionError("Duplicate first delivery");
		}
		if (phase == 3 && Receipt.references(KEYS.get(BATCH)) != 1)
			throw new AssertionError("New alias did not reuse the retained model");
		if (phase == 7 && (!Receipt.missed() || Receipt.models(KEYS.get(BATCH + 1)) != 1 ||
				Receipt.references(KEYS.get(BATCH + 1)) != 1))
			throw new AssertionError("Missing reference did not recover with a full model");
		return shared(active, phase);
	}

	private static boolean shared(List<Identifier> active, int phase) {
		if (active.isEmpty()) released();
		else {
			if (checked != phase) inspect(active);
			if (!base.open() || !icon.open() || hand.isClosed() || world.isClosed())
				throw new AssertionError("Shared resources closed before the last clear");
		}
		checked = phase;
		return true;
	}

	private static void inspect(List<Identifier> active) {
		var anchor = ItemSkins.model(active.getFirst());
		if (borrowed != null && borrowed != anchor) checkRevokedHandle();
		borrowed = anchor;
		if (anchor.asset.vertexCount() != GunCheck.MARE) throw new AssertionError("Wrong burst geometry");
		var palette = GunCheck.image(anchor.texture, anchor.asset.palette());
		var slot = GunCheck.image(anchor.texture.withSuffix("_icon"), anchor.asset.icon());
		if (base != null && (!base.equals(palette) || !icon.equals(slot)))
			throw new AssertionError("Retained textures replaced");
		base = palette;
		icon = slot;
		MaterialCheck.mounted(anchor);
		for (var key : active) {
			var model = ItemSkins.model(key);
			if (anchor.asset != model.asset || !anchor.texture.equals(model.texture))
				throw new AssertionError("Identical payloads did not share the asset and texture");
			var h = model.prepare(HAND, NAMES, LIGHTS);
			var w = model.prepareWorld(WORLD, NAMES, LIGHTS, key);
			if (h == null || w == null || h.vertexCount() != GunCheck.MARE || w.vertexCount() != GunCheck.MARE
					|| h.vertexBuffer() == w.vertexBuffer()) throw new AssertionError("Invalid hand/world buffers");
			if (hand != null && (hand != h.vertexBuffer() || world != w.vertexBuffer()))
				throw new AssertionError("Identical payloads did not share each host batch");
			hand = h.vertexBuffer();
			world = w.vertexBuffer();
		}
	}

	private static void checkRevokedHandle() {
		if (borrowed == null || borrowed.prepare(HAND, NAMES, LIGHTS) != null)
			throw new AssertionError("Revoked target reused a borrowed mesh");
		borrowed = null;
	}

	static void released() {
		for (var key : KEYS)
			if (ItemSkins.model(key) != null || ItemSkins.revision(key) != 0)
				throw new AssertionError("Unexpected burst binding " + key);
		if (hand == null) return;
		checkRevokedHandle();
		base.assertClosed();
		icon.assertClosed();
		MaterialCheck.released();
		if (!hand.isClosed() || !world.isClosed()) throw new AssertionError("Shared burst VBO still open");
		base = icon = null;
		hand = world = null;
	}

	static String status() {
		return (REUSE ? "Reuse" : "Burst") + "[active=" + KEYS.stream().filter(key -> ItemSkins.model(key) != null).count()
				+ ",sharedBuffers=" + (hand == null ? 0 : 2) + "] " + Receipt.codecStats();
	}
}
