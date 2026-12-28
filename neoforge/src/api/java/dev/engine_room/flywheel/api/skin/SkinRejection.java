package dev.engine_room.flywheel.api.skin;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Optional negative receipt for one delivery. Contains no viewer, asset identifier or authorization. */
public record SkinRejection(Identifier adapter, Identifier target, long revision) implements CustomPacketPayload {
	public static final Type<SkinRejection> TYPE = new Type<>(Identifier.fromNamespaceAndPath("flywheel", "skin_rejected_v1"));
	public static final StreamCodec<RegistryFriendlyByteBuf, SkinRejection> CODEC =
			StreamCodec.ofMember(SkinRejection::write, SkinRejection::read);

	@Override
	public Type<SkinRejection> type() { return TYPE; }

	private void write(RegistryFriendlyByteBuf buf) {
		buf.writeUtf(adapter.toString(), 128);
		buf.writeUtf(target.toString(), 192);
		buf.writeVarLong(revision);
	}

	private static SkinRejection read(RegistryFriendlyByteBuf buf) {
		return new SkinRejection(Identifier.parse(buf.readUtf(128)), Identifier.parse(buf.readUtf(192)), buf.readVarLong());
	}
}
