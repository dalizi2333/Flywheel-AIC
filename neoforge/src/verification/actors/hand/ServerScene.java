package dev.engine_room.flywheel.actorcheck;

import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.builder.GunItemBuilder;

import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

import static dev.engine_room.flywheel.actorcheck.Control.*;

final class ServerScene {
	private static final Identifier GEAR = Identifier.parse("fwprobe:gear");
	private int ticks;

	void tick(ServerPlayer viewer) {
		check(++ticks < 3200, "Hand timing timed out");
		if (ticks == 1) {
			viewer.getInventory().setSelectedSlot(0);
			viewer.getInventory().setItem(0, GunItemBuilder.create().setId(GEAR).build());
			viewer.inventoryMenu.broadcastChanges();
		}
		var stack = viewer.getMainHandItem();
		check(stack.getItem() instanceof IGun gun && GEAR.equals(gun.getGunId(stack)), "Expected the gear fixture");
	}

	void verify() {
		check(ticks > 30, "No stable interval");
		LOG.info("HAND_FIXTURE_PASS ticks={}", ticks);
	}
}
