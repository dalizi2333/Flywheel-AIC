package dev.engine_room.flywheel.api.skin;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** Optional complete display replacement. Use SkinUpdate with a newer revision to revoke. */
public record SkinModelUpdate(Identifier adapter, Identifier target, long revision, SkinAsset asset)
		implements CustomPacketPayload {
	public static final Type<SkinModelUpdate> TYPE = new Type<>(Identifier.fromNamespaceAndPath("flywheel", "skin_model_v1"));
	public static final StreamCodec<RegistryFriendlyByteBuf, SkinModelUpdate> CODEC =
			StreamCodec.ofMember(SkinModelUpdate::write, SkinModelUpdate::read);

	public SkinModelUpdate {
		if (revision < 1 || asset == null || asset.isAvatar() || SkinAvatarUpdate.ADAPTER.equals(adapter) ||
				adapter.toString().length() > 128 || target.toString().length() > 192)
			throw new IllegalArgumentException("Invalid model update");
	}

	@Override
	public Type<SkinModelUpdate> type() { return TYPE; }

	public SkinUpdate material() {
		return new SkinUpdate(adapter, target, revision, asset.palette(), asset.icon());
	}

	public boolean sendTo(ServerPlayer recipient) {
		if (!NetworkRegistry.hasChannel(recipient.connection, TYPE.id())
				|| !SkinItemMaterialReady.supports(recipient, adapter, asset)) return false;
		PacketDistributor.sendToPlayer(recipient, this);
		return true;
	}

	private void write(RegistryFriendlyByteBuf buf) {
		buf.writeUtf(adapter.toString(), 128);
		buf.writeUtf(target.toString(), 192);
		buf.writeVarLong(revision);
		buf.writeByteArray(asset.encoded());
	}

	private static SkinModelUpdate read(RegistryFriendlyByteBuf buf) {
		return new SkinModelUpdate(Identifier.parse(buf.readUtf(128)), Identifier.parse(buf.readUtf(192)),
				buf.readVarLong(), SkinAsset.decode(buf.readByteArray(SkinAsset.MAX_BYTES)));
	}
}
