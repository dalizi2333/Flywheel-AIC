package dev.engine_room.flywheel.api.skin;

import java.util.List;
import java.util.concurrent.TimeUnit;

import org.jetbrains.annotations.Nullable;

import dev.engine_room.flywheel.api.skin.AppearanceMenu.Reply;
import dev.engine_room.flywheel.api.skin.AppearanceMenu.Request;
import dev.engine_room.flywheel.api.skin.AppearanceMenu.Status;
import net.minecraft.client.Minecraft;
import net.minecraft.network.Connection;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/**
 * A short-lived screen controller on the client thread. Dispose it when the screen closes.
 * Cancelled responses and replies from an earlier connection cannot reopen or select anything.
 */
public final class ClientAppearance implements AutoCloseable {
	private static long next;
	private static @Nullable ClientAppearance current;
	private final Identifier adapter, content;
	private final int slot;
	private Identifier target;
	private @Nullable Reply menu;
	private long waiting, deadline;

	public static ClientAppearance open(Identifier adapter, Identifier content, Identifier target, int slot) {
		closeCurrent();
		var dialog = new ClientAppearance(adapter, content, target, slot);
		current = dialog;
		dialog.refresh();
		return dialog;
	}

	private ClientAppearance(Identifier adapter, Identifier content, Identifier target, int slot) {
		this.adapter = adapter;
		this.content = content;
		this.target = target;
		this.slot = slot;
	}

	public void refresh() {
		send(0, AppearanceMenu.OPEN);
	}

	public void choose(int index) {
		var reply = menu();
		if (reply != null && reply.status() == Status.READY && index >= 0 && index <= reply.labels().size())
			send(reply.ticket(), index);
	}

	private void send(long ticket, int choice) {
		if (current != this || waiting != 0) return;
		var listener = Minecraft.getInstance().getConnection();
		menu = null;
		waiting = ++next;
		deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
		if (listener == null || !NetworkRegistry.hasChannel(listener, Request.TYPE.id()) ||
				!NetworkRegistry.hasChannel(listener, Reply.TYPE.id())) {
			unavailable();
			return;
		}
		listener.send(new Request(waiting, adapter, content, target, slot, ticket, choice));
	}

	static void receive(Connection source, Reply reply) {
		var client = current;
		var listener = Minecraft.getInstance().getConnection();
		if (client == null || client.waiting == 0 || reply.id() != client.waiting || listener == null
				|| listener.getConnection() != source) return;
		client.menu = reply;
		client.waiting = 0;
		if (reply.status() == Status.READY || reply.status() == Status.LOCKED) client.target = reply.target();
	}

	public @Nullable Reply menu() {
		if (waiting != 0 && System.nanoTime() - deadline >= 0) unavailable();
		return menu;
	}

	private void unavailable() {
		menu = new Reply(waiting, target, Status.UNAVAILABLE, 0, 0, List.of());
		waiting = 0;
	}

	static void closeCurrent() {
		if (current != null) current.close();
	}

	@Override
	public void close() {
		if (current == this) current = null;
		menu = null;
		waiting = 0;
	}
}
