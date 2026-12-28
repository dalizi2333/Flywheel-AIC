package dev.engine_room.flywheel.protectedprobe;

import com.mojang.logging.LogUtils;
import com.tacz.guns.api.DefaultAssets;
import com.tacz.guns.inventory.GunSmithTableMenu;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;

/** Mirrors AbstractGunSmithTableBlock.openMenu. Only the block interaction is skipped. */
final class WorkbenchServer {
	private static int session, menuId, previous;
	private static int view;

	private WorkbenchServer() {}

	static void tick(ServerPlayer player, ServerPlayer holder) {
		if (player == null || !Probe.A.equals(player.getGameProfile().name())) throw new AssertionError("Lost workbench viewer");
		if (Probe.SHADERS && session == 2 && menuId == 0 && view < LensView.RETURN.ordinal()) {
			var next = LensView.values()[view + 1];
			if (Probe.has(next.request())) {
				player.connection.teleport(holder.getX() + next.x, holder.getY(), holder.getZ() + next.z, next.yaw, next.pitch);
				view++;
			}
		}
		if (menuId != 0) {
			if (player.containerMenu == player.inventoryMenu) {
				if (!Probe.has("bench.closing" + session + "." + menuId)) throw new AssertionError("Unexpected server close");
				LogUtils.getLogger().info("WORKBENCH_MENU close={} id={}", session, menuId);
				Probe.mark("bench.closed" + session + "." + menuId);
				previous = menuId;
				menuId = 0;
				session++;
			} else if (!(player.containerMenu instanceof GunSmithTableMenu menu) || menu.containerId != menuId) {
				throw new AssertionError("Changed server workbench menu");
			}
		} else if (session < Probe.MENUS && Probe.has("bench.open" + session)) {
			if (player.containerMenu != player.inventoryMenu) throw new AssertionError("Unexpected previous container");
			var table = DefaultAssets.DEFAULT_BLOCK_ID;
			menuId = player.openMenu(new SimpleMenuProvider((id, inv, p) -> new GunSmithTableMenu(id, inv, table),
					Component.translatable("block.tacz.gun_smith_table")), buf -> buf.writeIdentifier(table)).orElseThrow();
			if (menuId <= 0 || menuId == previous || !(player.containerMenu instanceof GunSmithTableMenu menu)
					|| menu.containerId != menuId || !table.equals(menu.getBlockId()))
				throw new AssertionError("Invalid server workbench");
			LogUtils.getLogger().info("WORKBENCH_MENU open={} id={}", session, menuId);
		}
		if (Probe.has("next1") && (session != Probe.MENUS || menuId != 0)) throw new AssertionError("Incomplete workbench sessions");
	}
}
