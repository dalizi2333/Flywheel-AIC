package dev.engine_room.flywheel.api.skin;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Once per login when an avatar receiver is installed. This announces capability only. */
public record SkinAvatarReady() implements CustomPacketPayload {
	public static final Type<SkinAvatarReady> TYPE = new Type<>(Identifier.fromNamespaceAndPath("flywheel", "skin_avatar_ready_v1"));
	public static final SkinAvatarReady INSTANCE = new SkinAvatarReady();
	public static final StreamCodec<RegistryFriendlyByteBuf, SkinAvatarReady> CODEC = StreamCodec.unit(INSTANCE);

	@Override
	public Type<SkinAvatarReady> type() { return TYPE; }
}
