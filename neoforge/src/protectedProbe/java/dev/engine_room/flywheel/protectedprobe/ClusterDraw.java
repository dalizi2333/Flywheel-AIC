package dev.engine_room.flywheel.protectedprobe;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.client.renderer.item.ItemSkins;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** In this fixture only A can receive skins. X is A's hand mesh and Y is B's world mesh as seen by A. */
final class ClusterDraw {
	private static final ClusterDraw X = new ClusterDraw(Probe.TARGET), Y = new ClusterDraw(Probe.OTHER);

	private final Identifier key;
	private final List<GpuBuffer> buffers = new ArrayList<>();
	private GunCheck.Image base, icon;
	private SlotCheck.Icon gui;
	private long revision;

	private ClusterDraw(Identifier key) {
		this.key = key;
	}

	static void handUploaded(GpuBuffer buffer) {
		// The hand has one owner at a time. World light batches may coexist.
		if (buffer.isClosed() || X.live()) throw new AssertionError("Unexpected hand VBO lifetime");
		X.buffers.add(buffer);
	}

	static void worldUploaded(GpuBuffer buffer) {
		Y.buffers.add(buffer);
	}

	static boolean matches(boolean first, int mask) {
		var mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null || mc.screen != null || mc.getOverlay() != null ||
				mc.options.getCameraType() != CameraType.FIRST_PERSON || mc.options.hideGui ||
				mc.player.getInventory().getSelectedSlot() != 0 || !mc.player.getOffhandItem().isEmpty()) return false;
		var peer = mc.level.players().stream()
				.filter(p -> (first ? Probe.B : Probe.A).equals(p.getGameProfile().name())).findFirst().orElse(null);
		if (peer == null || peer.isRemoved() || !peer.getOffhandItem().isEmpty()) return false;
		var local = mc.player.getMainHandItem();
		var remote = peer.getMainHandItem();
		var plain = mc.player.getInventory().getItem(1);
		if (!gear(plain, GunCheck.GEAR) || !gear(local, first ? X.key : Y.key) ||
				!gear(remote, first ? Y.key : X.key)) return false;
		var data = plain.get(DataComponents.CUSTOM_DATA);
		if (data != null && data.contains("flywheel:skin_instance") || ItemSkins.modelKey(plain) != null)
			throw new AssertionError("The plain gun acquired an instance");
		requireUnbound(GunCheck.GEAR);
		var host = TimelessAPI.getGunDisplay(plain).orElse(null);
		if (host == null) return false;
		var ordinary = SlotCheck.resolve(mc, plain, 1);
		if (ordinary.type() != RenderTypes.entityTranslucent(host.getSlotTexture()))
			throw new AssertionError("The plain gun lost its host icon");

		boolean x = X.matches(mc, first ? local : remote, ordinary, (mask & 1) != 0);
		boolean y = Y.matches(mc, first ? remote : local, ordinary, (mask & 2) != 0);
		if (!x || !y) return false;
		if (mask == 3 && (X.gui.identity().equals(Y.gui.identity()) || X.gui.type() == Y.gui.type()
				|| X.base.gpu() == Y.base.gpu() || X.icon.gpu() == Y.icon.gpu()))
			throw new AssertionError("X and Y share a material or GUI binding");
		return true;
	}

	private static boolean gear(ItemStack stack, Identifier expected) {
		return stack.getCount() == 1 && stack.getItem() instanceof IGun gun && GunCheck.GEAR.equals(gun.getGunId(stack))
				&& expected.equals(ItemSkins.displayKey(stack));
	}

	private boolean matches(Minecraft mc, ItemStack stack, SlotCheck.Icon ordinary, boolean expected) {
		var model = ItemSkins.model(key);
		long current = ItemSkins.revision(key);
		if (expected != (model != null) || expected != (current > 0)
				|| !Objects.equals(ItemSkins.modelKey(stack), expected ? key : null)) return false;
		var slot = SlotCheck.resolve(mc, stack, 0);
		if (!expected) {
			checkReleased();
			if (!ordinary.equals(slot)) throw new AssertionError("Incorrect fallback icon or key for " + key);
			return true;
		}

		if (model.asset.vertexCount() != GunCheck.MARE || slot.identity().equals(ordinary.identity()) ||
				slot.type() != RenderTypes.entityTranslucent(model.texture.withSuffix("_icon")))
			throw new AssertionError("Incorrect skin or GUI binding for " + key);
		var next = GunCheck.image(model.texture, model.asset.palette());
		var nextIcon = GunCheck.image(model.texture.withSuffix("_icon"), model.asset.icon());
		if (base == null) {
			verifyDigest(model.asset.encoded());
			revision = current;
			gui = slot;
			base = next;
			icon = nextIcon;
		} else if (revision != current || !gui.equals(slot) || !base.equals(next) || !icon.equals(nextIcon)) {
			throw new AssertionError("Retained skin was rebound for " + key);
		}
		return base.open() && icon.open() && live();
	}

	private void verifyDigest(byte[] encoded) {
		try {
			var digest = MessageDigest.getInstance("SHA-256").digest(encoded);
			if (!Probe.hash(key).equals(HexFormat.of().formatHex(digest)))
				throw new AssertionError("Unexpected model bytes for " + key);
		} catch (NoSuchAlgorithmException impossible) {
			throw new AssertionError(impossible);
		} finally {
			Arrays.fill(encoded, (byte) 0);
		}
	}

	private boolean live() {
		return buffers.stream().anyMatch(buffer -> !buffer.isClosed());
	}

	private static void requireUnbound(Identifier id) {
		if (ItemSkins.model(id) != null || ItemSkins.revision(id) != 0)
			throw new AssertionError("Unexpected active binding for " + id);
	}

	private void checkReleased() {
		requireUnbound(key);
		if (live()) throw new AssertionError("Session VBO still open for " + key);
		buffers.clear();
		if (base != null) {
			base.assertClosed();
			icon.assertClosed();
			base = icon = null;
			gui = null;
			revision = 0;
		}
	}

	static void released() {
		requireUnbound(GunCheck.GEAR);
		X.checkReleased();
		Y.checkReleased();
	}

	static String status() {
		return ",revisionY=" + ItemSkins.revision(Y.key) + ",handVbo=" + X.live() + ",worldVbo=" + Y.live();
	}
}
