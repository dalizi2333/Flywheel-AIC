package dev.engine_room.flywheel.protectedprobe;

import java.util.List;
import java.util.Objects;
import java.util.Set;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.client.renderer.item.ItemSkins;
import com.tacz.guns.client.renderer.item.TaczDynamicItemModel;
import io.netty.buffer.Unpooled;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.item.TrackingItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.connection.ConnectionType;

/** Resolve GUI keys and inspect the actual TaCZ icon submission without rendering or changing the atlas. */
final class SlotCheck {
	private static final Identifier GEAR = Identifier.parse("fwprobe:gear");
	private static final String MARKER = "flywheel:skin_instance";
	private static Icon ordinary, skinned;
	private static int logged = -1;

	private SlotCheck() {}

	static boolean matches(String role, int phase, Identifier instanceKey) {
		return matches(role, phase, instanceKey, Probe.A.equals(role) && Probe.active(phase));
	}

	static void disconnect() {
		ordinary = skinned = null;
		logged = -1;
	}

	static boolean matches(String role, int phase, Identifier instanceKey, boolean installed) {
		var mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null || mc.getOverlay() != null || mc.screen != null) return false;
		boolean a = Probe.A.equals(role);
		boolean bHolding = Probe.COMBINED || phase >= 5 && phase != 6;
		int selected = (a ? !Probe.COMBINED && phase == 3 : bHolding) ? 1 : 0;
		int plainSlot = a && !Probe.COMBINED && phase <= 1 ? 1 : 0;
		var inventory = mc.player.getInventory();
		if (inventory.getSelectedSlot() != selected || !ItemStack.isSameItemSameComponents(
				mc.player.getMainHandItem(), inventory.getItem(selected))) return false;
		var plain = inventory.getItem(plainSlot);
		if (!ordinaryGun(plain)) return false;

		var marked = inventory.getItem(1 - plainSlot);
		boolean carried = Probe.COMBINED ? !a : a ? phase <= 3 : phase >= 5;
		boolean onGround = !Probe.COMBINED && phase == 4;
		// After pickup A's first free slot is the gun's former slot. The normal unload packet
		// returns the spare optic there. Continue to reject every other unexpected stack.
		if (!carried && !marked.isEmpty() && !(Probe.OPTICS && a && phase >= 5
				&& marked.getCount() == 1 && marked.getItem() instanceof com.tacz.guns.api.item.IAttachment
				&& "optic".equals(RefitCheck.id(marked)))) return false;
		if (phase >= 4) {
			int dropped = 0;
			for (var entity : mc.level.entitiesForRendering()) {
				if (entity instanceof ItemEntity item && !item.isRemoved() && gear(item.getItem())) {
					marked = item.getItem();
					dropped++;
				}
			}
			if (dropped != (onGround ? 1 : 0)) return false;
		}
		var model = ItemSkins.model(instanceKey);
		if (installed != (model != null) || installed != (ItemSkins.revision(instanceKey) > 0)) return false;
		if (!installed) skinned = null; // A later grant creates a new binding.
		var host = TimelessAPI.getGunDisplay(plain).orElse(null);
		if (host == null) return false;
		var base = resolve(mc, plain, plainSlot);
		if (base.type != RenderTypes.entityTranslucent(host.getSlotTexture()))
			throw new AssertionError("Ordinary gun did not submit its host icon");
		if (ordinary == null) ordinary = base;
		if (!ordinary.equals(base)) throw new AssertionError("Ordinary GUI identity or icon changed on swap");

		boolean away = Probe.TRACKING && phase == Probe.AWAY || Probe.COMBINED && phase == Combined.AWAY;
		boolean remoteMarked = false;
		String remote = "none";
		if (Probe.COMBINED || Probe.HANDOFF || Probe.OBSERVERS && a && phase >= 5 || Probe.TRACKING && phase >= 9) {
			// Check the client world, not the tab list. Both players stay connected during the walk.
			String peer = a ? Probe.B : Probe.A;
			var other = mc.level.players().stream().filter(player -> peer.equals(player.getGameProfile().name()))
					.findFirst().orElse(null);
			if (away) {
				if (other != null) return false;
				remote = "absent";
			} else {
				if (other == null || other.isRemoved() || mc.level.getEntity(other.getId()) != other) return false;
				var held = other.getMainHandItem();
				remoteMarked = a ? bHolding : Probe.HANDOFF && phase == 3;
				if (remoteMarked) marked = held;
				else if (!ordinaryGun(held) || !base.equals(resolve(mc, held, 0))) return false;
				remote = remoteMarked ? "marked" : "plain";
			}
		}
		int bytes = 0;
		if (carried || onGround || remoteMarked) {
			if (!gear(marked) || !instanceKey.equals(ItemSkins.displayKey(marked))
					|| !Objects.equals(ItemSkins.modelKey(marked), installed ? instanceKey : null)) return false;
			bytes = verifyMarker(mc, marked, instanceKey);
			if (Probe.HANDOFF) InventoryHandoff.verifyGun(marked, phase == 3 ? 5 : 3);
			var icon = resolve(mc, marked, 1 - plainSlot);
			if (installed) {
				if (icon.identity.equals(base.identity) || icon.type == base.type
						|| icon.type != RenderTypes.entityTranslucent(model.texture.withSuffix("_icon")))
					throw new AssertionError("Installed instance did not receive a separate GUI key and icon");
				if (skinned == null) skinned = icon;
				if (!skinned.equals(icon)) throw new AssertionError("Instance GUI identity or icon changed on swap");
			} else if (!base.equals(icon)) throw new AssertionError("Unentitled instance did not use the host icon and key");
			if (Probe.REFIT && !AtlasCheck.matches(role, phase, plain, base, marked, icon)) return false;
		}
		if (logged != phase) {
			logged = phase;
			LogUtils.getLogger().info("SLOT_CHECK {} phase={} selected={} distinct={} ground={} markedStackBytes={} remote={}",
					role, phase, selected, installed, onGround, bytes, remote);
		}
		return true;
	}

	private static boolean gear(ItemStack stack) {
		return stack.getCount() == 1 && stack.getMaxStackSize() == 1
				&& stack.getItem() instanceof IGun gun && GEAR.equals(gun.getGunId(stack));
	}

	private static boolean ordinaryGun(ItemStack stack) {
		var data = stack.get(DataComponents.CUSTOM_DATA);
		return gear(stack) && GEAR.equals(ItemSkins.displayKey(stack)) && ItemSkins.modelKey(stack) == null
				&& (data == null || !data.contains(MARKER));
	}

	private static int verifyMarker(Minecraft mc, ItemStack stack, Identifier key) {
		var tag = stack.get(DataComponents.CUSTOM_DATA).copyTag().getCompoundOrEmpty(MARKER);
		if (!tag.keySet().equals(Set.of("adapter", "content", "id"))
				|| !"tacz:display".equals(tag.getStringOr("adapter", ""))
				|| !GEAR.toString().equals(tag.getStringOr("content", ""))
				|| !key.toString().equals("flywheel:instance/" + tag.getStringOr("id", "")))
			throw new AssertionError("Unexpected public instance marker");
		// Bound this fixture's entire network stack, including all components. Even its raw palette is 1 KiB.
		var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), mc.level.registryAccess(), ConnectionType.NEOFORGE);
		try {
			ItemStack.STREAM_CODEC.encode(buf, stack);
			int bytes = buf.readableBytes();
			if (bytes >= 1024) throw new AssertionError("Unexpectedly large fixture stack: " + bytes);
			return bytes;
		} finally {
			buf.release();
		}
	}

	// Resource reload re-bakes the item model. TaCZ includes that object in the atlas key.
	// Allow exactly this element to change once, keeping the icon, stack key and grant token.
	static void reloaded(Minecraft mc) {
		var holder = mc.level.getPlayerByUUID(Combined.HOLDER);
		if (ordinary == null || skinned == null || holder == null) throw new AssertionError("Missing pre-reload slots");
		ordinary = ordinary.afterReload(resolve(mc, mc.player.getMainHandItem(), 0));
		skinned = skinned.afterReload(resolve(mc, holder.getMainHandItem(), 1));
	}

	record Icon(List<?> identity, RenderType type) {
		Icon afterReload(Icon next) {
			if (type != next.type || identity.size() != next.identity.size())
				throw new AssertionError("Reload changed icon texture or key length");
			int models = 0;
			for (int i = 0; i < identity.size(); i++) {
				var before = identity.get(i);
				var after = next.identity.get(i);
				if (before instanceof TaczDynamicItemModel && after instanceof TaczDynamicItemModel && before != after)
					models++;
				else if (!before.equals(after))
					throw new AssertionError("Reload changed GUI identity element " + i + " of " + before.getClass());
			}
			if (models != 1) throw new AssertionError("Expected one re-baked TaCZ model per slot");
			return next;
		}
	}

	static Icon resolve(Minecraft mc, ItemStack stack, int slot) {
		var state = new TrackingItemStackRenderState();
		mc.getItemModelResolver().updateForTopItem(state, stack, ItemDisplayContext.GUI, mc.level, mc.player, slot);
		var collector = new IconCollector();
		state.submit(new PoseStack(), collector, 15728880, OverlayTexture.NO_OVERLAY, 0);
		if (collector.icon == null || !(state.getModelIdentity() instanceof List<?> key) || key.isEmpty())
			throw new AssertionError("Missing GUI slot submission or model identity");
		return new Icon(List.copyOf(key), collector.icon);
	}

	private static final class IconCollector extends SubmitNodeStorage {
		private RenderType icon;

		@Override
		public void submitCustomGeometry(PoseStack pose, RenderType type, SubmitNodeCollector.CustomGeometryRenderer geometry) {
			if (icon != null) throw new AssertionError("Duplicate GUI slot submission");
			icon = type;
		}
	}
}
