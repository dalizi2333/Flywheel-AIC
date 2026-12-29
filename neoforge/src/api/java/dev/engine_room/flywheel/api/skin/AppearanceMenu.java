package dev.engine_room.flywheel.api.skin;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Menu packets are metadata only. There is no client-supplied player, digest, option key or payload. */
public final class AppearanceMenu {
	public static final int SELF = -1;
	public static final int OPEN = -1;
	public static final int CLEAR = 0;

	private AppearanceMenu() {}

	/** Slot is SELF for one's own avatar or the currently selected hotbar slot. Choice indices are one-based. */
	public record Request(long id, Identifier adapter, Identifier content, Identifier expected, int slot, long ticket,
			int choice) implements CustomPacketPayload {
		public static final Type<Request> TYPE = new Type<>(Identifier.fromNamespaceAndPath("flywheel", "appearance_request_v1"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC = StreamCodec.ofMember(Request::write, Request::read);

		@Override public Type<Request> type() { return TYPE; }

		public boolean valid() {
			return id > 0 && slot >= SELF && slot < 9 && choice >= OPEN && choice <= SkinChoices.LIMIT
					&& (choice == OPEN ? ticket == 0 : ticket > 0);
		}

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarLong(id);
			buf.writeUtf(adapter.toString(), 128);
			buf.writeUtf(content.toString(), 192);
			buf.writeUtf(expected.toString(), 192);
			buf.writeVarInt(slot);
			buf.writeVarLong(ticket);
			buf.writeVarInt(choice);
		}

		private static Request read(RegistryFriendlyByteBuf buf) {
			return new Request(buf.readVarLong(), Identifier.parse(buf.readUtf(128)), Identifier.parse(buf.readUtf(192)),
					Identifier.parse(buf.readUtf(192)), buf.readVarInt(), buf.readVarLong(), buf.readVarInt());
		}
	}

	public enum Status { READY, LOCKED, STALE, UNAVAILABLE }

	public record Reply(long id, Identifier target, Status status, long ticket, int selected, List<String> labels)
			implements CustomPacketPayload {
		public static final Type<Reply> TYPE = new Type<>(Identifier.fromNamespaceAndPath("flywheel", "appearance_menu_v1"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Reply> CODEC = StreamCodec.ofMember(Reply::write, Reply::read);

		public Reply {
			labels = List.copyOf(labels);
			if (labels.size() > SkinChoices.LIMIT || selected < 0 || selected > labels.size() ||
					status != Status.READY && !labels.isEmpty()) throw new IllegalArgumentException("Invalid menu");
		}

		@Override public Type<Reply> type() { return TYPE; }

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarLong(id);
			buf.writeUtf(target.toString(), 192);
			buf.writeEnum(status);
			buf.writeVarLong(ticket);
			buf.writeVarInt(selected);
			buf.writeVarInt(labels.size());
			for (String label : labels) buf.writeUtf(label, 40);
		}

		private static Reply read(RegistryFriendlyByteBuf buf) {
			long id = buf.readVarLong();
			var target = Identifier.parse(buf.readUtf(192));
			var status = buf.readEnum(Status.class);
			long ticket = buf.readVarLong();
			int selected = buf.readVarInt();
			int count = buf.readVarInt();
			if (count < 0 || count > SkinChoices.LIMIT) throw new IllegalArgumentException("Invalid menu size");
			var names = new ArrayList<String>(count);
			for (int i = 0; i < count; i++) names.add(buf.readUtf(40));
			return new Reply(id, target, status, ticket, selected, names);
		}
	}
}
