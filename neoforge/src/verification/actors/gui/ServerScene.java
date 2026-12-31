package dev.engine_room.flywheel.actorcheck;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.api.item.gun.FireMode;

import mods.flammpfeil.slashblade.SlashBlade;
import mods.flammpfeil.slashblade.capability.slashblade.BladeStateAccess;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;

import static dev.engine_room.flywheel.actorcheck.Control.*;

/** A disposable local world. No server-side GUI library, external packs or player permissions. */
final class ServerScene {
	private int ticks;
	private ServerPlayer owner;
	private ItemStack before;
	private boolean moved;
	private EntityMaid maid;

	void tick(ServerPlayer player) {
		check(++ticks < 4000, "Waiting for panels");
		if (ticks < 15) return;
		if (owner == null) {
			check(System.getProperty("flywheel.webui.bundle") == null, "Client runtime configured on server");
			owner = player;
			player.setGameMode(GameType.CREATIVE);
			var level = player.level();
			var def = SlashBlade.getSlashBladeDefinitionRegistry(level).getValue(SlashBlade.prefix("yamato"));
			check(def != null, "No Yamato");
			var blade = def.getBlade(level.registryAccess());
			var state = BladeStateAccess.of(blade).orElseThrow();
			state.setRefine(7);
			state.setKillCount(123);
			state.setProudSoulCount(2631);
			player.setItemInHand(InteractionHand.MAIN_HAND, blade);
			signal("panels.equipped");
		} else if (!moved && has("panels.offhand")) {
			var stack = player.getMainHandItem();
			checkCounters(stack);
			player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			player.setItemInHand(InteractionHand.OFF_HAND, stack);
			moved = true;
			before = stack.copy();
		} else if (moved && maid == null && has("panels.cycle")) {
			var gun = GunItemBuilder.create().setId(Identifier.parse("tacz:glock_17"))
					.setFireMode(FireMode.SEMI).setAmmoCount(9).setAmmoInBarrel(true).build();
			check(!gun.isEmpty(), "Missing bundled gun");
			player.setItemInHand(InteractionHand.MAIN_HAND, gun);
			maid = new EntityMaid(player.level());
			maid.snapTo(player.getX(), player.getY(), player.getZ() + 2, 180, 0);
			maid.setNoAi(true);
			maid.setInvulnerable(true);
			maid.tame(player);
			maid.setModelId("touhou_little_maid:hakurei_reimu");
			check(player.level().addFreshEntity(maid), "Maid spawn");
		}
	}

	private static void checkCounters(ItemStack stack) {
		var state = BladeStateAccess.of(stack).orElseThrow();
		check(state.getKillCount() == 123 && state.getRefine() == 7 && state.getProudSoulCount() == 2631,
				"Read-only preview changed blade progress");
	}

	void verify() {
		check(moved && maid != null && !owner.getMainHandItem().isEmpty(), "Offhand switch and shared panels");
		check(maid.getModelId().equals("touhou_little_maid:hakurei_reimu"), "Browsing changed maid");
		checkCounters(owner.getOffhandItem());
		check(owner.getOffhandItem().getItem() == before.getItem(), "Server blade changed");
		LOG.info("PANEL_SERVER_PASS blade data intact, no server UI runtime");
	}
}
