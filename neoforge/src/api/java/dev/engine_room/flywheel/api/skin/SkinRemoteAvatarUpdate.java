package dev.engine_room.flywheel.api.skin;

import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** One authorized viewer's FWY1/FWY2 replacement for a tracked player. Only the player UUID is sent as target. */
public record SkinRemoteAvatarUpdate(Identifier adapter, Identifier target, long revision, SkinAsset asset)
		implements CustomPacketPayload {
	public static final Type<SkinRemoteAvatarUpdate> TYPE = new Type<>(Identifier.fromNamespaceAndPath("flywheel", "skin_remote_avatar_v1"));
	public static final StreamCodec<RegistryFriendlyByteBuf, SkinRemoteAvatarUpdate> CODEC =
			StreamCodec.ofMember(SkinRemoteAvatarUpdate::write, SkinRemoteAvatarUpdate::read);

	public SkinRemoteAvatarUpdate {
		if (revision < 1 || asset == null || !asset.isAvatar() || !SkinAvatarUpdate.ADAPTER.equals(adapter) || player(target) == null)
			throw new IllegalArgumentException("Invalid avatar update");
	}

	public static Identifier target(UUID player) {
		return Identifier.parse(AvatarTarget.remote(player));
	}

	public static @Nullable UUID player(Identifier target) {
		return AvatarTarget.player(target.toString());
	}

	@Override
	public Type<SkinRemoteAvatarUpdate> type() { return TYPE; }

	public SkinUpdate material() {
		return new SkinUpdate(adapter, target, revision, asset.palette(), asset.icon());
	}

	public boolean sendTo(ServerPlayer recipient) {
		if (recipient.getUUID().equals(player(target)) || !SkinAvatarEffectsReady.supports(recipient, asset)
				|| !NetworkRegistry.hasChannel(recipient.connection, TYPE.id())) return false;
		PacketDistributor.sendToPlayer(recipient, this);
		return true;
	}

	private void write(RegistryFriendlyByteBuf buf) {
		buf.writeUUID(player(target));
		buf.writeVarLong(revision);
		buf.writeByteArray(asset.encoded());
	}

	private static SkinRemoteAvatarUpdate read(RegistryFriendlyByteBuf buf) {
		return new SkinRemoteAvatarUpdate(SkinAvatarUpdate.ADAPTER, target(buf.readUUID()),
				buf.readVarLong(), SkinAsset.decode(buf.readByteArray(SkinAsset.MAX_BYTES)));
	}
}
