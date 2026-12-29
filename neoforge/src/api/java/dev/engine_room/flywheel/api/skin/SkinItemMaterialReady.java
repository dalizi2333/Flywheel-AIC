package dev.engine_room.flywheel.api.skin;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Map;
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

/** One bounded FWS2 capability list per connection. This never grants access to a model. */
public record SkinItemMaterialReady(Set<Identifier> adapters) implements CustomPacketPayload {
	public static final Type<SkinItemMaterialReady> TYPE = new Type<>(Identifier.parse("flywheel:skin_item_material_v1"));
	public static final StreamCodec<RegistryFriendlyByteBuf, SkinItemMaterialReady> CODEC =
			StreamCodec.ofMember(SkinItemMaterialReady::write, SkinItemMaterialReady::read);
	private static final Map<ServerGamePacketListenerImpl, Set<Identifier>> READY =
			Collections.synchronizedMap(new WeakHashMap<>());

	public SkinItemMaterialReady {
		adapters = Set.copyOf(adapters);
		if (adapters.isEmpty() || adapters.size() > SkinRegistry.PAGE || adapters.stream().anyMatch(id -> id.toString().length() > 128))
			throw new IllegalArgumentException("Invalid item material capabilities");
	}

	private void write(RegistryFriendlyByteBuf buf) {
		buf.writeVarInt(adapters.size());
		for (var id : adapters) buf.writeUtf(id.toString(), 128);
	}

	private static SkinItemMaterialReady read(RegistryFriendlyByteBuf buf) {
		int size = buf.readVarInt();
		if (size < 1 || size > SkinRegistry.PAGE) throw new IllegalArgumentException("Invalid material adapter count");
		var adapters = new LinkedHashSet<Identifier>();
		for (int i = 0; i < size; i++) adapters.add(Identifier.parse(buf.readUtf(128)));
		return new SkinItemMaterialReady(adapters);
	}

	/** True on the first valid announcement, regardless of the number of adapters. */
	public boolean received(IPayloadContext context) {
		return context.player() instanceof ServerPlayer viewer && NetworkRegistry.hasChannel(viewer.connection, TYPE.id())
				&& READY.putIfAbsent(viewer.connection, adapters) == null;
	}

	public static boolean receivedFrom(ServerPlayer player, Identifier adapter) {
		return READY.getOrDefault(player.connection, Set.of()).contains(adapter);
	}

	public static boolean supports(ServerPlayer player, Identifier adapter, SkinAsset asset) {
		return asset.material() == null || receivedFrom(player, adapter);
	}

	@Override public Type<SkinItemMaterialReady> type() { return TYPE; }
}
