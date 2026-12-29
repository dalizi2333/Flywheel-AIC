package dev.engine_room.flywheel.protectedprobe;

import java.util.Objects;
import java.util.UUID;

import com.mojang.logging.LogUtils;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.attachment.AttachmentType;
import com.tacz.guns.api.item.builder.AttachmentItemBuilder;
import com.tacz.guns.api.item.builder.GunItemBuilder;

import dev.engine_room.flywheel.api.skin.ItemSkinInstance;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;

/** One dedicated-server probe. Only equip mints an item marker. The remaining steps move the same gun. */
final class GunTransfer {
	private static final Identifier ADAPTER = Identifier.parse("tacz:display");
	private static final Identifier GEAR = Identifier.parse("fwprobe:gear");
	private static Identifier target;
	private static UUID dropped;

	static void equip(ServerPlayer a, ServerPlayer b, UUID instance) {
		if (a == b || a.level() != b.level() || dropped != null) throw new AssertionError("Invalid probe setup");
		target = ItemSkinInstance.key(instance);
		var builder = GunItemBuilder.create().setId(GEAR);
		if (Probe.ACTIONS) builder.setAmmoInBarrel(true).setAmmoCount(5).setFireMode(com.tacz.guns.api.item.gun.FireMode.SEMI);
		var plain = builder.build();
		check(plain, null);
		var marked = plain.copy();
		if (Probe.PARTS) {
			var gun = (IGun) marked.getItem();
			for (var id : new String[]{"muzzle", "grip", "scope"}) {
				var key = Identifier.fromNamespaceAndPath("fwprobe", id);
				gun.installAttachment(marked, AttachmentItemBuilder.create().setId(key).build());
				if (!key.equals(gun.getAttachmentId(marked, AttachmentType.valueOf(id.toUpperCase(java.util.Locale.ROOT)))))
					throw new AssertionError("Failed to install " + key);
			}
		}
		ItemSkinInstance.mark(marked, ADAPTER, GEAR, instance);

		// Face the midpoint from opposite ends of the same loaded, flat chunk.
		int x = Probe.OBSERVERS ? (a.getBlockX() & ~15) + 8 : a.getBlockX();
		int z = (a.getBlockZ() & ~15) + 8;
		int y = a.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
		face(a, b, x + 0.5, y, z - 2.5, Probe.OBSERVERS ? 7 : 26);
		for (var player : new ServerPlayer[]{a,b}) {
			player.setMainArm(HumanoidArm.RIGHT);
			player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
		}
		if (Probe.COMBINED) {
			a.getInventory().setItem(0, plain);
			a.getInventory().setItem(1, ItemStack.EMPTY);
			b.getInventory().setItem(0, plain.copy());
			b.getInventory().setItem(1, marked);
			sync(a, 0);
			sync(b, 1);
			checkHands(a, b);
			return;
		}
		a.getInventory().setItem(0, marked);
		a.getInventory().setItem(1, plain);
		b.getInventory().setItem(0, plain.copy());
		b.getInventory().setItem(1, ItemStack.EMPTY);
		if (Probe.REFIT) b.getInventory().setItem(2, AttachmentItemBuilder.create().setId(Identifier.parse("fwprobe:brake")).build());
		if (Probe.OPTICS) a.getInventory().setItem(2, AttachmentItemBuilder.create().setId(Identifier.parse("fwprobe:optic")).build());
		sync(a, 0);
		sync(b, 0);
		ownership(a, 0);
		ownership(b, -1);
	}

	private static void face(ServerPlayer a, ServerPlayer b, double x, double y, double z, float pitch) {
		// Leave B to the left of A's first-person scope so that both are in the same frame.
		int yaw = Probe.HANDOFF_AVATAR ? 28 : 0;
		a.connection.teleport(x, y, z, yaw, pitch);
		b.connection.teleport(x, y, z + 6, 180, pitch);
		if (Probe.OBSERVERS) {
			a.setYHeadRot(yaw);
			a.setYBodyRot(yaw);
			b.setYHeadRot(180);
			b.setYBodyRot(180);
		}
	}

	static void swap(ServerPlayer a) {
		var inv = a.getInventory();
		ownership(a, 0);
		check(inv.getItem(1), null);
		var marked = inv.getItem(0);
		inv.setItem(0, inv.getItem(1));
		inv.setItem(1, marked);
		sync(a, 0);
		ownership(a, 1);
	}

	static void select(ServerPlayer a) {
		ownership(a, 1);
		sync(a, 1);
	}

	static void drop(ServerPlayer a, ServerPlayer b) {
		ownership(a, 1);
		ownership(b, -1);
		var inv = a.getInventory();
		if (dropped != null || inv.getSelectedSlot() != 1 || b.getInventory().getSelectedSlot() != 0 ||
				!inv.getSelectedItem().onDroppedByPlayer(a)) throw new AssertionError("Expected A to drop slot 1");

		// ServerPlayer.drop(boolean) assumes the sender already removed its local stack. Here the server
		// initiates the toss, so leave the remote slot dirty for broadcastChanges and use the same toss hook.
		var item = a.drop(inv.removeFromSelected(true), true);
		if (item == null || item.getOwner() != a || a.level().getEntity(item.getUUID()) != item)
			throw new AssertionError("No live item thrown by A");
		item.setNeverPickUp();
		item.setDeltaMovement(0, 0, 0);
		item.setPos((a.getX()+b.getX())/2, a.getY()+0.25, (a.getZ()+b.getZ())/2);
		if (Probe.OBSERVERS) face(a, b, a.getX(), a.getY(), a.getZ(), 26);
		dropped = item.getUUID();
		check(item.getItem(), target);
		sync(a, 0);
		sync(b, 0);
		ownership(a, -1);
		ownership(b, -1);
		LogUtils.getLogger().info("PROTECTED_GUN_DROP entity={} marker={}", dropped, target);
	}

	static void pickup(ServerPlayer a, ServerPlayer b) {
		if (dropped == null || !(a.level().getEntity(dropped) instanceof ItemEntity item) ||
				item.getOwner() != a || !item.hasPickUpDelay() || b.getInventory().getFreeSlot() != 1)
			throw new AssertionError("Expected the original dropped gun and B's free slot 1");
		check(item.getItem(), target);
		b.teleportTo(item.getX(), item.getY(), item.getZ());
		item.setNoPickUpDelay();
		item.playerTouch(b);
		if (!item.isRemoved()) throw new AssertionError("B did not consume the dropped entity");
		// Resume the original six-block framing after pickup. Aim at the other player's hand.
		if (Probe.OBSERVERS) face(a, b, a.getX(), a.getY(), a.getZ(), 7);
		sync(b, 1);
		ownership(a, -1);
		ownership(b, 1);
		if (a.getInventory().getSelectedSlot() != 0) throw new AssertionError("A changed slot during pickup");
		LogUtils.getLogger().info("PROTECTED_GUN_PICKUP entity={} marker={} owner={}", dropped, target, b.getUUID());
		dropped = null;
	}

	static void stow(ServerPlayer b) {
		switchHand(b, 0);
	}

	static void show(ServerPlayer b) {
		switchHand(b, 1);
	}

	// The client walks B away and back. These entry checks never move a player or reissue a gun.
	static void leave(ServerPlayer a, ServerPlayer b) {
		checkHands(a, b);
		var map = a.level().getChunkSource().chunkMap;
		if (a.distanceTo(b) > 10 || !map.getPlayersWatching(a).contains(b) || !map.getPlayersWatching(b).contains(a))
			throw new AssertionError("Expected mutual tracking before departure");
	}

	static void returnToView(ServerPlayer a, ServerPlayer b) {
		checkHands(a, b);
		var map = a.level().getChunkSource().chunkMap;
		if (b.getZ() - a.getZ() < 80 || map.getPlayersWatching(a).contains(b) || map.getPlayersWatching(b).contains(a))
			throw new AssertionError("Expected B beyond mutual tracking range before return");
	}

	static void rejoin(ServerPlayer a, ServerPlayer b) {
		checkHands(a, b);
		// The client worlds verify tracking after login completes.
		if (a.distanceTo(b) > 10) throw new AssertionError("A did not rejoin near B");
	}

	static void moveHolder(ServerPlayer a, ServerPlayer b, boolean away) {
		if (away) {
			leave(a, b);
			b.connection.teleport(a.getX(), a.getY(), a.getZ() + 160, 180, 7);
		} else {
			returnToView(a, b);
			face(a, b, a.getX(), a.getY(), a.getZ(), 7);
		}
		LogUtils.getLogger().info("COMBINED_TRACK away={} distance={} holder={}", away, a.distanceTo(b), b.getUUID());
	}

	static void checkHolder(ServerPlayer b) {
		if (b.getInventory().getSelectedSlot() != 1) throw new AssertionError("B changed slots while walking");
		check(b.getMainHandItem(), target);
	}

	private static void checkHands(ServerPlayer a, ServerPlayer b) {
		if (a.level() != b.level() || a.getInventory().getSelectedSlot() != 0 ||
				!a.getInventory().getItem(1).isEmpty())
			throw new AssertionError("Expected A on plain slot 0");
		ownership(a, -1);
		ownership(b, 1);
		check(a.getMainHandItem(), null);
		checkHolder(b);
	}

	private static void switchHand(ServerPlayer b, int slot) {
		ownership(b, 1);
		if (b.getInventory().getSelectedSlot() != 1 - slot) throw new AssertionError("Unexpected held slot for B");
		sync(b, slot);
		check(b.getMainHandItem(), slot == 1 ? target : null);
		ownership(b, 1);
	}

	static void restore(ServerPlayer a, ServerPlayer b, int selectedA, int selectedB) {
		if (dropped != null) throw new AssertionError("Unexpected ground item before a handoff");
		target = Probe.TARGET;
		int x = (a.getBlockX() & ~15) + 8, z = (a.getBlockZ() & ~15) + 8;
		int y = a.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
		face(a, b, x + 0.5, y, z - 2.5, 7);
		a.setMainArm(HumanoidArm.RIGHT);
		b.setMainArm(HumanoidArm.RIGHT);
		sync(a, selectedA);
		sync(b, selectedB);
	}

	private static void sync(ServerPlayer player, int slot) {
		player.getInventory().setSelectedSlot(slot);
		player.getInventory().setChanged();
		player.inventoryMenu.broadcastChanges();
		player.connection.send(new ClientboundSetHeldSlotPacket(slot));
	}

	private static void ownership(ServerPlayer player, int markedSlot) {
		var inv = player.getInventory();
		check(inv.getItem(0), markedSlot == 0 ? target : null);
		if (markedSlot == 1) check(inv.getItem(1), target);
		for (int i = 0; i < inv.getContainerSize(); i++) {
			if (i != markedSlot && target.equals(ItemSkinInstance.target(inv.getItem(i), ADAPTER, GEAR)))
				throw new AssertionError("Unexpected duplicate marker in slot " + i);
		}
	}

	private static void check(ItemStack stack, Identifier expected) {
		if (stack.getCount() != 1 || !(stack.getItem() instanceof IGun gun) || !GEAR.equals(gun.getGunId(stack))
				|| !Objects.equals(expected, ItemSkinInstance.target(stack, ADAPTER, GEAR)))
			throw new AssertionError("Expected a single gear gun with marker " + expected);
	}
}
