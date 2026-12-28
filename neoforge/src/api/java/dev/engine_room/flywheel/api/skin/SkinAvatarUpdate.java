package dev.engine_room.flywheel.api.skin;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** Bounded FWY1/FWY2 replacement for the recipient's own avatar. Use SkinUpdate with a newer revision to revoke. */
public record SkinAvatarUpdate(Identifier adapter, Identifier target, long revision, SkinAsset asset)
		implements CustomPacketPayload {
	public static final Identifier ADAPTER = Identifier.parse(AvatarTarget.ADAPTER);
	public static final Identifier TARGET = Identifier.parse(AvatarTarget.ACTIVE);
	public static final Type<SkinAvatarUpdate> TYPE = new Type<>(Identifier.fromNamespaceAndPath("flywheel", "skin_avatar_v1"));
	public static final StreamCodec<RegistryFriendlyByteBuf, SkinAvatarUpdate> CODEC =
			StreamCodec.ofMember(SkinAvatarUpdate::write, SkinAvatarUpdate::read);

	public SkinAvatarUpdate {
		if (revision < 1 || asset == null || !asset.isAvatar() || !ADAPTER.equals(adapter) || !TARGET.equals(target))
			throw new IllegalArgumentException("Invalid avatar update");
	}

	@Override
	public Type<SkinAvatarUpdate> type() { return TYPE; }

	public SkinUpdate material() {
		return new SkinUpdate(adapter, target, revision, asset.palette(), asset.icon());
	}

	public boolean sendTo(ServerPlayer recipient) {
		if (!SkinAvatarEffectsReady.supports(recipient, asset) || !NetworkRegistry.hasChannel(recipient.connection, TYPE.id())) return false;
		PacketDistributor.sendToPlayer(recipient, this);
		return true;
	}

	private void write(RegistryFriendlyByteBuf buf) {
		buf.writeVarLong(revision);
		buf.writeByteArray(asset.encoded());
	}

	private static SkinAvatarUpdate read(RegistryFriendlyByteBuf buf) {
		return new SkinAvatarUpdate(ADAPTER, TARGET,
				buf.readVarLong(), SkinAsset.decode(buf.readByteArray(SkinAsset.MAX_BYTES)));
	}
}
