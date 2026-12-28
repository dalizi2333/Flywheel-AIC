package dev.engine_room.flywheel.api.skin;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** Connection-scoped FWY2 support, independent of viewer permissions and target registration. */
public record SkinAvatarEffectsReady() implements CustomPacketPayload {
	public static final Type<SkinAvatarEffectsReady> TYPE = new Type<>(Identifier.fromNamespaceAndPath("flywheel", "skin_avatar_effects_v1"));
	public static final SkinAvatarEffectsReady INSTANCE = new SkinAvatarEffectsReady();
	public static final StreamCodec<RegistryFriendlyByteBuf, SkinAvatarEffectsReady> CODEC = StreamCodec.unit(INSTANCE);
	private static final Set<ServerGamePacketListenerImpl> READY =
			Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

	/** Server receipt handler. Also works when the optional PostgreSQL bridge is disabled. */
	public void received(IPayloadContext context) {
		if (context.player() instanceof ServerPlayer viewer
				&& NetworkRegistry.hasChannel(viewer.connection, TYPE.id())) READY.add(viewer.connection);
	}

	/** A capability check only. Hosts must separately check authorization and tracking. */
	public static boolean supports(ServerPlayer viewer, SkinAsset asset) {
		return asset.effects() == null || receivedFrom(viewer);
	}

	public static boolean receivedFrom(ServerPlayer viewer) {
		return READY.contains(viewer.connection);
	}

	@Override
	public Type<SkinAvatarEffectsReady> type() { return TYPE; }
}
