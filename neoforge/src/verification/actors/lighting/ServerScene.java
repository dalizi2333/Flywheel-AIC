package dev.engine_room.flywheel.actorcheck;

import java.util.Set;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;

import static dev.engine_room.flywheel.actorcheck.Control.*;

public final class ServerScene {
	private int stage = -1, y;

	void tick(ServerPlayer player) {
		if (stage != -1 && !has("lighting.next." + (stage + 1))) return;
		var level = player.level();
		var server = level.getServer();
		var source = server.createCommandSourceStack();
		if (stage < 0) {
			y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, 0, 0);
			check(player.teleportTo(level, .5, y, .5, Set.of(), 0, -10, true), "Cannot position local viewer");
		}
		String[] commands = switch (++stage) {
		case 0 -> new String[] {
			"time set 3200", "weather clear", "gamerule minecraft:advance_time false",
			"fill -10 " + (y - 1) + " -16 10 " + (y - 1) + " 8 smooth_stone",
			"fill -10 " + y + " -10 10 " + (y + 4) + " -10 bricks",
			"fill -3 " + y + " -4 -3 " + (y + 2) + " -4 stripped_birch_log",
			"fill 3 " + y + " -4 3 " + (y + 2) + " -4 stripped_birch_log"
		};
		case 1 -> new String[] {"fill -1 " + y + " 1 1 " + y + " 1 bricks"};
		case 2 -> new String[] {"fill -1 " + y + " 1 1 " + y + " 1 air", "fill -7 " + (y+4) + " -5 7 " + (y+4) + " 4 stone"};
		case 3 -> new String[] {"fill -7 " + (y+4) + " -5 7 " + (y+4) + " 4 air"};
		case 4, 5, 6 -> new String[] {};
		default -> throw new AssertionError("Unknown scene");
		};
		for (String command : commands) server.getCommands().performPrefixedCommand(source, command);
		signal("lighting." + stage);
	}

	void verify() {
		check(stage == 4 || stage == 6, "Lighting setup incomplete");
	}
}
