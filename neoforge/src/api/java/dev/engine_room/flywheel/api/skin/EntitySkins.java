package dev.engine_room.flywheel.api.skin;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import com.mojang.logging.LogUtils;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * A transient, entity-scoped reference to an appearance owned by a cooperating mod.
 * The mod decides what to select, persists its policy and resolves names from its own catalog.
 * No asset bytes, file paths, database credentials or renderer instructions are transferred.
 */
public final class EntitySkins {
	private static final DeferredRegister<AttachmentType<?>> TYPES =
			DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, "flywheel");
	// Explicit optional payload instead of a synced attachment (which would require matching registries).
	private static final AttachmentType<Optional<Binding>> CHOICE =
			AttachmentType.builder(() -> Optional.<Binding>empty()).build();

	private EntitySkins() {}

	/** Server thread only. Read an in-memory snapshot without blocking or mutating game state.
	 * Return null to restore the host model for this viewer. */
	@FunctionalInterface
	public interface ViewerRule {
		@Nullable Identifier resolve(Entity entity, UUID viewerId);
	}

	private sealed interface Binding {
		Identifier adapter();
	}

	private static void validateAdapter(Identifier adapter) {
		if (adapter.getPath().isEmpty() || adapter.toString().length() > 128)
			throw new IllegalArgumentException("Invalid entity skin adapter");
	}

	private record PerViewer(Identifier adapter, ViewerRule rule) implements Binding {
		PerViewer {
			validateAdapter(adapter);
			Objects.requireNonNull(rule);
		}
	}

	private record Choice(Identifier adapter, Identifier appearance) implements Binding {
		Choice {
			validateAdapter(adapter);
			if (appearance.getPath().isEmpty() || appearance.toString().length() > 192)
				throw new IllegalArgumentException("Invalid entity appearance identifier");
		}
	}

	/** Effective choice on the client, fixed choice only on the server. Null means use the host renderer. */
	public static @Nullable Identifier current(Entity entity, Identifier adapter) {
		return binding(entity) instanceof Choice value && value.adapter.equals(adapter) ? value.appearance : null;
	}

	/** Server-side policy query only. Does not check tracking, send a packet or grant access to asset bytes. */
	public static @Nullable Identifier currentFor(Entity entity, Identifier adapter, UUID viewerId) {
		serverLevel(entity);
		var value = binding(entity);
		if (entity.isRemoved() || value == null || !value.adapter().equals(adapter)) return null;
		var selected = resolve(entity, value, Objects.requireNonNull(viewerId));
		return selected == null ? null : selected.appearance;
	}

	/** Server thread. Returns true if the selection changed. Another adapter's choice is never overwritten. */
	public static boolean select(Entity entity, Identifier adapter, Identifier appearance) {
		return change(entity, adapter, new Choice(adapter, appearance));
	}

	/** Server thread. Evaluate separately for each tracker now and on tracking start.
	 * When inputs to an installed rule change, call refresh for each affected viewer. */
	public static boolean bind(Entity entity, Identifier adapter, ViewerRule rule) {
		return change(entity, adapter, new PerViewer(adapter, rule));
	}

	/** Server thread. Send a fresh choice or reset only to this tracker (or the entity itself).
	 * Returns true when a packet was submitted, even if the choice has not changed. */
	public static boolean refresh(Entity entity, Identifier adapter, ServerPlayer viewer) {
		var level = serverLevel(entity);
		var value = binding(entity);
		if (value == null || !value.adapter().equals(adapter) || entity.isRemoved()
				|| viewer.isRemoved() || viewer.level() != level) return false;
		if (viewer != entity && !level.getChunkSource().chunkMap.getPlayersWatching(entity).contains(viewer)) return false;
		return send(entity, value, viewer);
	}

	/** Server thread. Release this adapter's appearance or rule, restoring the host model for everyone. */
	public static boolean clear(Entity entity, Identifier adapter) {
		return change(entity, adapter, null);
	}

	private static @Nullable Binding binding(Entity entity) {
		var value = entity.getExistingDataOrNull(CHOICE);
		return value == null ? null : value.orElse(null);
	}

	private static ServerLevel serverLevel(Entity entity) {
		if (!(entity.level() instanceof ServerLevel level) || !level.getServer().isSameThread())
			throw new IllegalStateException("Access server entity skin policy on the server thread");
		return level;
	}

	private static boolean change(Entity entity, Identifier adapter, @Nullable Binding next) {
		var level = serverLevel(entity);
		if (entity.isRemoved()) return false;
		var previous = binding(entity);
		if (previous == null ? next == null : !previous.adapter().equals(adapter) || previous.equals(next)) return false;
		set(entity, next);
		for (var player : level.getChunkSource().chunkMap.getPlayersWatching(entity)) send(entity, next, player);
		if (entity instanceof ServerPlayer player) send(entity, next, player);
		return true;
	}

	private static @Nullable Choice resolve(Entity entity, @Nullable Binding value, UUID viewerId) {
		if (value == null || value instanceof Choice) return (Choice) value;
		var policy = (PerViewer) value;
		try {
			var appearance = policy.rule.resolve(entity, viewerId);
			return appearance == null ? null : new Choice(policy.adapter, appearance);
		} catch (RuntimeException e) {
			LogUtils.getLogger().warn("Resetting entity skin after viewer rule failed for {}", policy.adapter, e);
			return null;
		}
	}

	private static boolean send(Entity entity, @Nullable Binding value, ServerPlayer viewer) {
		if (viewer.connection == null || !NetworkRegistry.hasChannel(viewer.connection, Update.TYPE.id())) return false;
		var choice = resolve(entity, value, viewer.getUUID());
		PacketDistributor.sendToPlayer(viewer, new Update(entity.getId(), entity.getUUID(), choice));
		return true;
	}

	private static void set(Entity entity, @Nullable Binding next) {
		if (next == null) entity.removeData(CHOICE);
		else entity.setData(CHOICE, Optional.of(next));
	}

	/** Flywheel initialization only. Server tracking starts after the spawn packet is queued. */
	public static void install(IEventBus bus) {
		TYPES.register("entity_skin", () -> CHOICE);
		TYPES.register(bus);
		bus.addListener(RegisterPayloadHandlersEvent.class, event ->
				event.registrar("1").optional().playToClient(Update.TYPE, Update.CODEC));
		NeoForge.EVENT_BUS.addListener(PlayerEvent.StartTracking.class, event -> {
			if (!(event.getEntity() instanceof ServerPlayer player)) return;
			var entity = event.getTarget();
			var selected = binding(entity);
			if (selected != null) send(entity, selected, player);
		});
	}

	/** Internal, ordered play-channel message. UUID protects against recycled entity IDs. */
	record Update(int entityId, UUID uuid, @Nullable Choice value) implements CustomPacketPayload {
		public static final Type<Update> TYPE = new Type<>(Identifier.fromNamespaceAndPath("flywheel", "entity_skin_v1"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Update> CODEC = StreamCodec.ofMember(Update::write, Update::read);

		@Override
		public Type<Update> type() { return TYPE; }

		void apply(@Nullable Entity entity) {
			if (entity != null && entity.getUUID().equals(uuid)) set(entity, value);
		}

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarInt(entityId);
			buf.writeUUID(uuid);
			buf.writeBoolean(value != null);
			if (value != null) {
				buf.writeUtf(value.adapter.toString(), 128);
				buf.writeUtf(value.appearance.toString(), 192);
			}
		}

		private static Update read(RegistryFriendlyByteBuf buf) {
			int id = buf.readVarInt();
			var uuid = buf.readUUID();
			var next = buf.readBoolean() ? new Choice(Identifier.parse(buf.readUtf(128)), Identifier.parse(buf.readUtf(192))) : null;
			return new Update(id, uuid, next);
		}
	}
}
