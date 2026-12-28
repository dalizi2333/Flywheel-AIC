package dev.engine_room.flywheel.api.skin;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/**
 * One authorized change of a tracked player's appearance. Only the exact previous delivery
 * on this connection may cover preparation of the replacement, for at most three frames
 * or 100 ms from receipt. No permission to resolve or install the old asset again.
 */
public record SkinRemoteAvatarSwap(long previousRevision, SkinRemoteAvatarUpdate next) implements CustomPacketPayload {
	public static final Type<SkinRemoteAvatarSwap> TYPE = new Type<>(Identifier.fromNamespaceAndPath("flywheel", "skin_remote_avatar_swap_v1"));
	public static final StreamCodec<RegistryFriendlyByteBuf, SkinRemoteAvatarSwap> CODEC =
			StreamCodec.ofMember(SkinRemoteAvatarSwap::write, SkinRemoteAvatarSwap::read);

	public SkinRemoteAvatarSwap {
		if (previousRevision <= 0 || previousRevision >= next.revision())
			throw new IllegalArgumentException("Invalid remote avatar transition");
	}

	@Override
	public Type<SkinRemoteAvatarSwap> type() { return TYPE; }

	public boolean sendTo(ServerPlayer recipient) {
		if (recipient.getUUID().equals(SkinRemoteAvatarUpdate.player(next.target()))
				|| !SkinAvatarEffectsReady.supports(recipient, next.asset())
				|| !NetworkRegistry.hasChannel(recipient.connection, TYPE.id())) return false;
		PacketDistributor.sendToPlayer(recipient, this);
		return true;
	}

	private void write(RegistryFriendlyByteBuf buf) {
		buf.writeVarLong(previousRevision);
		SkinRemoteAvatarUpdate.CODEC.encode(buf, next);
	}

	private static SkinRemoteAvatarSwap read(RegistryFriendlyByteBuf buf) {
		return new SkinRemoteAvatarSwap(buf.readVarLong(), SkinRemoteAvatarUpdate.CODEC.decode(buf));
	}
}
