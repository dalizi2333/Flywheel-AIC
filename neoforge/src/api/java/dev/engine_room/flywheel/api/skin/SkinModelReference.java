package dev.engine_room.flywheel.api.skin;

import java.util.HexFormat;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** Another independently authorized target using an FWS1 or FWY1 already sent on this adapter and connection. */
public record SkinModelReference(Identifier adapter, Identifier target, long revision, String digest)
		implements CustomPacketPayload {
	public static final Type<SkinModelReference> TYPE = new Type<>(Identifier.fromNamespaceAndPath("flywheel", "skin_ref_v1"));
	public static final StreamCodec<RegistryFriendlyByteBuf, SkinModelReference> CODEC =
			StreamCodec.ofMember(SkinModelReference::write, SkinModelReference::read);

	public SkinModelReference {
		if (revision < 1 || adapter.toString().length() > 128 || target.toString().length() > 192 ||
				digest == null || digest.length() != 64)
			throw new IllegalArgumentException("Invalid model reference");
		for (int i = 0; i < digest.length(); i++) {
			char c = digest.charAt(i);
			if ((c < '0' || c > '9') && (c < 'a' || c > 'f')) throw new IllegalArgumentException("Invalid model digest");
		}
	}

	@Override
	public Type<SkinModelReference> type() { return TYPE; }

	/** Callers must support negative receipts and recheck the grant before retrying with a full model. */
	public boolean sendTo(ServerPlayer recipient) {
		if (!NetworkRegistry.hasChannel(recipient.connection, TYPE.id()) ||
				!NetworkRegistry.hasChannel(recipient.connection, SkinRejection.TYPE.id())) return false;
		PacketDistributor.sendToPlayer(recipient, this);
		return true;
	}

	private void write(RegistryFriendlyByteBuf buf) {
		buf.writeUtf(adapter.toString(), 128);
		buf.writeUtf(target.toString(), 192);
		buf.writeVarLong(revision);
		buf.writeBytes(HexFormat.of().parseHex(digest));
	}

	private static SkinModelReference read(RegistryFriendlyByteBuf buf) {
		var adapter = Identifier.parse(buf.readUtf(128));
		var target = Identifier.parse(buf.readUtf(192));
		long revision = buf.readVarLong();
		var bytes = new byte[32];
		buf.readBytes(bytes);
		return new SkinModelReference(adapter, target, revision, HexFormat.of().formatHex(bytes));
	}
}
