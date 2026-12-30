package dev.engine_room.flywheel.impl;

import java.util.UUID;

import dev.engine_room.flywheel.api.skin.EntitySkinHost;
import dev.engine_room.flywheel.api.skin.ItemSkinInstance;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** Administrative discovery only. Marking an item creates neither an entitlement nor a binding. */
final class SkinTargetCommands {
	private SkinTargetCommands() {}

	static void register(RegisterCommandsEvent event) {
		var command = Commands.literal("aic_target").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS));
		command.then(Commands.literal("entity").then(Commands.argument("entity", EntityArgument.entity()).executes(ctx -> {
			var source = ctx.getSource();
			var entity = EntityArgument.getEntity(ctx, "entity");
			int found = 0;
			for (var host : EntitySkinHost.hosts().values()) {
				if (!host.accepts().test(entity)) continue;
				source.sendSuccess(() -> Component.literal(host.adapter() + " " + EntitySkinHost.key(entity.getUUID())), false);
				found++;
			}
			if (found == 0) source.sendFailure(Component.literal("No registered skin host for this entity"));
			return found;
		})));
		for (boolean mark : new boolean[]{false, true}) {
			command.then(Commands.literal(mark ? "mark" : "held").then(Commands.argument("player", EntityArgument.player())
					.executes(ctx -> held(ctx.getSource(), EntityArgument.getPlayer(ctx, "player"), mark))));
		}
		event.getDispatcher().register(command);
	}

	private static int held(CommandSourceStack source, ServerPlayer player, boolean mark) {
		var stack = player.getMainHandItem();
		var hosts = ItemSkinInstance.hosts().stream().filter(host -> ItemSkinInstance.content(host, stack) != null).toList();
		if (hosts.size() != 1) {
			source.sendFailure(Component.literal("Expected a single supported item in the main hand"));
			return 0;
		}
		var adapter = hosts.getFirst();
		var content = ItemSkinInstance.content(adapter, stack);
		if (mark && !ItemSkinInstance.marked(stack)) {
			ItemSkinInstance.mark(stack, adapter, content, UUID.randomUUID());
			player.getInventory().setChanged();
			player.containerMenu.broadcastChanges();
		}
		var target = ItemSkinInstance.target(stack, adapter, content);
		if (target == null) {
			source.sendFailure(Component.literal("Missing or incompatible instance marker"));
			return 0;
		}
		source.sendSuccess(() -> Component.literal(adapter + " " + target + " (" + content + ")"), false);
		return 1;
	}
}
