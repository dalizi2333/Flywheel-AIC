package dev.engine_room.flywheel.api.skin;

import org.jetbrains.annotations.Nullable;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/**
 * One complete, ordered replacement for one adapter and logical asset on the recipient's connection.
 * A null base removes the override. Revisions must increase even across removal and resource reload.
 */
public record SkinUpdate(Identifier adapter, Identifier target, long revision, @Nullable SkinPixels base,
		@Nullable SkinPixels icon) implements CustomPacketPayload {
	public static final Type<SkinUpdate> TYPE = new Type<>(Identifier.fromNamespaceAndPath("flywheel", "skin_v1"));
	public static final StreamCodec<RegistryFriendlyByteBuf, SkinUpdate> CODEC = StreamCodec.ofMember(SkinUpdate::write, SkinUpdate::read);

	public SkinUpdate {
		if (revision < 1 || (base == null && icon != null) || adapter.toString().length() > 128 || target.toString().length() > 192)
			throw new IllegalArgumentException("Invalid skin update");
	}

	@Override
	public Type<SkinUpdate> type() { return TYPE; }

	/** Server thread. A successful return means the payload was sent, not that it is already visible. */
	public boolean sendTo(ServerPlayer recipient) {
		if (!NetworkRegistry.hasChannel(recipient.connection, TYPE.id())) return false;
		PacketDistributor.sendToPlayer(recipient, this);
		return true;
	}

	private void write(RegistryFriendlyByteBuf buf) {
		buf.writeUtf(adapter.toString(), 128);
		buf.writeUtf(target.toString(), 192);
		buf.writeVarLong(revision);
		writeImage(buf, base);
		writeImage(buf, icon);
	}

	private static SkinUpdate read(RegistryFriendlyByteBuf buf) {
		return new SkinUpdate(Identifier.parse(buf.readUtf(128)), Identifier.parse(buf.readUtf(192)),
				buf.readVarLong(), readImage(buf), readImage(buf));
	}

	private static void writeImage(RegistryFriendlyByteBuf buf, @Nullable SkinPixels image) {
		buf.writeBoolean(image != null);
		if (image == null) return;
		buf.writeVarInt(image.width());
		buf.writeVarInt(image.height());
		for (int y = 0; y < image.height(); y++) {
			for (int x = 0; x < image.width(); x++) buf.writeInt(image.argb(x, y));
		}
	}

	private static @Nullable SkinPixels readImage(RegistryFriendlyByteBuf buf) {
		if (!buf.readBoolean()) return null;
		int w = buf.readVarInt();
		int h = buf.readVarInt();
		int size = SkinPixels.pixelCount(w, h);
		if (buf.readableBytes() < size * 4) throw new IllegalArgumentException("Incomplete skin");
		int[] argb = new int[size];
		for (int i = 0; i < size; i++) argb[i] = buf.readInt();
		return new SkinPixels(w, h, argb);
	}
}
