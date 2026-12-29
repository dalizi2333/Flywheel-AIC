package dev.engine_room.flywheel.actorcheck;

import java.util.Set;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;

import static dev.engine_room.flywheel.actorcheck.Control.*;

final class ServerScene {
	private int ticks;

	void tick(ServerPlayer player) {
		if (++ticks != 12) return;
		var world = player.level();
		double y = world.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, 0, 0);
		check(player.teleportTo(world, .5, y, .5, Set.of(), 0, 0, true), "Viewer not placed");
		signal("paging.ready");
	}

	void verify() {
		check(ticks >= 12, "Viewer didn't join");
	}
}
