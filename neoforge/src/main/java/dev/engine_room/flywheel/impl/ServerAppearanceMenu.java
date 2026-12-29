package dev.engine_room.flywheel.impl;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import org.jetbrains.annotations.Nullable;

import dev.engine_room.flywheel.api.skin.AppearanceMenu;
import dev.engine_room.flywheel.api.skin.AppearanceMenu.Reply;
import dev.engine_room.flywheel.api.skin.AppearanceMenu.Request;
import dev.engine_room.flywheel.api.skin.AppearanceMenu.Status;
import dev.engine_room.flywheel.api.skin.ItemSkinInstance;
import dev.engine_room.flywheel.api.skin.SkinChoices;
import dev.engine_room.flywheel.api.skin.SkinRegistry;
import dev.engine_room.flywheel.api.skin.SkinRegistry.Target;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** One short-lived menu per connection. Only the server chooses the viewer, instance and SQL keys. */
final class ServerAppearanceMenu {
	private final Map<ServerGamePacketListenerImpl, Dialog> dialogs = new HashMap<>();
	private final SkinRegistry registry;
	private final List<ServerSkinBindings> adapters;
	private long sequence;
	private int queued;

	private static final class Dialog {
		long expires, budget;
		boolean pending;

		// Permit an immediate click after open while bounding sustained catalog reads.
		boolean take(long now) {
			long step = TimeUnit.MILLISECONDS.toNanos(100);
			if (budget == 0 || now - budget > 3 * step) budget = now - 3 * step;
			if (now - budget < 0) return false;
			budget += step;
			return true;
		}
		@Nullable Ticket ticket;
	}

	private record Ticket(long id, Identifier adapter, Identifier content, Identifier target, int slot,
			SkinChoices.Menu menu) {
		boolean accepts(Request request) {
			return id == request.ticket() && slot == request.slot() && adapter.equals(request.adapter())
					&& content.equals(request.content()) && target.equals(request.expected())
					&& request.choice() <= menu.options().size() && !menu.locked();
		}
	}

	ServerAppearanceMenu(SkinRegistry registry, List<ServerSkinBindings> adapters) {
		this.registry = registry;
		this.adapters = adapters;
	}

	void expire() {
		long now = System.nanoTime();
		dialogs.entrySet().removeIf(e -> !e.getKey().isAcceptingMessages() || now - e.getValue().expires >= 0);
	}

	void stop() {
		dialogs.clear();
	}

	void request(ServerPlayer player, Request request) {
		var connection = player.connection;
		if (!request.valid() || !connection.isAcceptingMessages() ||
				!NetworkRegistry.hasChannel(connection, Reply.TYPE.id())) return;
		var dialog = dialogs.computeIfAbsent(connection, k -> new Dialog());
		long now = System.nanoTime();
		if (dialog.pending || queued >= 8 || !dialog.take(now)) {
			fail(player, request, Status.UNAVAILABLE);
			return;
		}
		var old = dialog.ticket;
		dialog.ticket = null;
		boolean open = request.choice() == AppearanceMenu.OPEN;
		if (!open && (now - dialog.expires >= 0 || old == null || !old.accepts(request))) {
			fail(player, request, Status.STALE);
			return;
		}
		dialog.expires = now + TimeUnit.MINUTES.toNanos(2);
		boolean self = request.slot() == AppearanceMenu.SELF;
		var adapter = adapters.stream().filter(a -> a.offers(request.adapter(), request.content(), self))
				.findFirst().orElse(null);
		if (adapter == null) {
			fail(player, request, Status.UNAVAILABLE);
			return;
		}
		var target = identify(player, adapter, request, open, request.expected());
		if (target == null) {
			fail(player, request, Status.STALE);
			return;
		}
		var key = new Target(player.getUUID(), target.toString());
		var level = player.level();
		queued++;
		dialog.pending = true;
		registry.choices(request.adapter().toString(), key, self ? null : request.content().toString())
				.whenCompleteAsync((menu, error) -> {
					queued--;
					dialog.pending = false;
					if (dialogs.get(connection) != dialog || !connection.isAcceptingMessages()
							|| player.connection != connection || level.getServer().getPlayerList().getPlayer(key.subject()) != player)
						return;
					if (error != null) {
						fail(player, request, Status.UNAVAILABLE);
						return;
					}
					// The player may have swapped a slot, dropped this gun, changed level or lost a grant during SQL.
					if (player.level() != level || !target.equals(identify(player, adapter, request, false, target))
							|| !open && !menu.equals(old.menu())) {
						fail(player, request, Status.STALE);
						return;
					}
					if (menu.locked()) {
						PacketDistributor.sendToPlayer(player, new Reply(request.id(), target, Status.LOCKED, 0, 0, List.of()));
						return;
					}
					if (!open) {
						var selected = request.choice() == 0 ? null : menu.options().get(request.choice() - 1);
						adapter.choose(player, target, request.content(), selected);
					}
					var selected = AppearancePreferences.get(player, request.adapter(), target);
					int index = selected == null ? 0 : menu.options().indexOf(selected) + 1;
					var ticket = new Ticket(++sequence, request.adapter(), request.content(), target, request.slot(), menu);
					dialog.ticket = ticket;
					var labels = menu.options().stream().map(SkinChoices.Option::label).toList();
					PacketDistributor.sendToPlayer(player, new Reply(request.id(), target, Status.READY, ticket.id(), index, labels));
				}, level.getServer());
	}

	private static @Nullable Identifier identify(ServerPlayer player, ServerSkinBindings adapter,
			Request request, boolean mint, Identifier expected) {
		if (request.slot() == AppearanceMenu.SELF)
			return request.content().equals(expected) ? expected : null;
		if (player.isSpectator() || player.getInventory().getSelectedSlot() != request.slot()) return null;
		ItemStack stack = player.getMainHandItem();
		var content = ItemSkinInstance.content(request.adapter(), stack);
		if (!request.content().equals(content)) return null;
		if (mint && expected.equals(content) && !ItemSkinInstance.marked(stack)) {
			var id = UUID.randomUUID();
			ItemSkinInstance.mark(stack, request.adapter(), content, id);
			player.getInventory().setChanged();
			player.containerMenu.broadcastChanges();
			expected = ItemSkinInstance.key(id);
		}
		return expected.equals(ItemSkinInstance.target(stack, request.adapter(), content))
				&& adapter.owns(player, expected) ? expected : null;
	}

	private static void fail(ServerPlayer player, Request request, Status status) {
		PacketDistributor.sendToPlayer(player, new Reply(request.id(), request.expected(), status, 0, 0, List.of()));
	}
}
