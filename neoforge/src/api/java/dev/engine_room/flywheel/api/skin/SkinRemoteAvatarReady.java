package dev.engine_room.flywheel.api.skin;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Once per login when the client supports tracked avatars. This announces capability only. */
public record SkinRemoteAvatarReady() implements CustomPacketPayload {
	public static final Type<SkinRemoteAvatarReady> TYPE = new Type<>(Identifier.fromNamespaceAndPath("flywheel", "skin_remote_avatar_ready_v1"));
	public static final SkinRemoteAvatarReady INSTANCE = new SkinRemoteAvatarReady();
	public static final StreamCodec<RegistryFriendlyByteBuf, SkinRemoteAvatarReady> CODEC = StreamCodec.unit(INSTANCE);

	@Override
	public Type<SkinRemoteAvatarReady> type() { return TYPE; }
}
