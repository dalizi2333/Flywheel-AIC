package dev.engine_room.flywheel.protectedprobe;

import static dev.engine_room.flywheel.protectedprobe.Probe.*;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.tacz.guns.client.renderer.item.ItemSkins;
import net.minecraft.client.Minecraft;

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
		if (from == end) released();
		else {
			if (checked != phase) inspect(from, end);
			if (!base.open() || !icon.open() || hand.isClosed() || world.isClosed())
				throw new AssertionError("Shared resources closed before the last clear");
		}
		checked = phase;
		return true;
	}

	private static void inspect(int from, int end) {
		var anchor = ItemSkins.model(KEYS.get(from));
		if (from == BATCH - 1) checkRevokedHandle();
		borrowed = anchor;
		if (anchor.asset.vertexCount() != GunCheck.MARE) throw new AssertionError("Wrong burst geometry");
		var palette = GunCheck.image(anchor.texture, anchor.asset.palette());
		var slot = GunCheck.image(anchor.texture.withSuffix("_icon"), anchor.asset.icon());
		if (base != null && (!base.equals(palette) || !icon.equals(slot)))
			throw new AssertionError("Retained textures replaced");
		base = palette;
		icon = slot;
		for (var key : KEYS.subList(from, end)) {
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
		if (!hand.isClosed() || !world.isClosed()) throw new AssertionError("Shared burst VBO still open");
		base = icon = null;
		hand = world = null;
	}

	static String status() {
		return "Burst[active=" + KEYS.stream().filter(key -> ItemSkins.model(key) != null).count()
				+ ",sharedBuffers=" + (hand == null ? 0 : 2) + "]";
	}
}
