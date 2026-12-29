package dev.engine_room.flywheel.protectedprobe;

import com.mojang.logging.LogUtils;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.builder.AmmoItemBuilder;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.api.item.gun.FireMode;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import static dev.engine_room.flywheel.protectedprobe.Probe.*;

/** Dedicated test server. Keep the original instance in its real slot while attacking with swords. */
final class ActionServer {
	private boolean given, fired, reloaded, swords, finished;
	private int slot;
	private ItemStack gun;

	private static void select(ServerPlayer actor, int index) {
		actor.getInventory().setSelectedSlot(index);
		actor.getInventory().setChanged();
		actor.inventoryMenu.broadcastChanges();
		actor.connection.send(new ClientboundSetHeldSlotPacket(index));
	}

	boolean tick(int phase, ServerPlayer a, ServerPlayer b) {
		if (phase == 0 || finished) return false;
		var actor = AVATAR ? a : b;
		var inventory = actor.getInventory();
		if (!given) {
			slot = inventory.getSelectedSlot();
			if (AVATAR) {
				if (!actor.getMainHandItem().isEmpty()) throw new AssertionError("Expected empty local hand");
				inventory.setItem(slot, GunItemBuilder.create().setId(Identifier.parse("tacz:glock_17"))
						.setFireMode(FireMode.SEMI).setAmmoCount(5).setAmmoInBarrel(true).build());
			}
			gun = inventory.getItem(slot);
			if (!(gun.getItem() instanceof IGun) || !inventory.getItem(8).isEmpty() || !inventory.getItem(7).isEmpty())
				throw new AssertionError("Invalid action inventory");
			inventory.setItem(8, AmmoItemBuilder.create().setId(Identifier.parse("tacz:9mm")).setCount(40).build());
			select(actor, slot);
			given = true;
			mark("actor-equipped");
		}
		if (inventory.getItem(slot) != gun) throw new AssertionError("Gun instance changed");
		int ammo = ((IGun)gun.getItem()).getCurrentAmmoCount(gun);
		if (!fired && ammo < 5) {
			fired = true;
			LogUtils.getLogger().info("ACTION_SERVER_FIRE role={} ammo={}", actor.getName().getString(), ammo);
			mark("actor-fired");
		}
		if (fired && !reloaded && ammo > 5) {
			reloaded = true;
			LogUtils.getLogger().info("ACTION_SERVER_RELOAD role={} ammo={}", actor.getName().getString(), ammo);
			mark("actor-reloaded");
		}
		if (!reloaded || !has("actor-fire-pass") || !has("actor-fire-done")) return false;
		if (has("better-combat")) {
			// In the remote case the gun grant is revoked in phase 2, the avatar remains delivered.
			if (COMBINED && phase < 2) return false;
			if (!swords) {
				if (!actor.getOffhandItem().isEmpty()) throw new AssertionError("Expected empty off hand");
				inventory.setItem(7, new ItemStack(Items.IRON_SWORD));
				actor.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.DIAMOND_SWORD));
				select(actor, 7);
				swords = true;
				mark("actor-swords");
			}
			if (!has("actor-combat-pass") || !has("actor-combat-done")) return true;
			inventory.setItem(7, ItemStack.EMPTY);
			actor.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
		}
		inventory.setItem(8, ItemStack.EMPTY);
		if (AVATAR) inventory.setItem(slot, ItemStack.EMPTY);
		select(actor, slot);
		gun = null;
		finished = true;
		mark("actor-restored");
		LogUtils.getLogger().info("ACTION_SERVER_PASS fired=true reloaded=true swords={} remote={}", swords, COMBINED);
		return false;
	}
}
