package dev.engine_room.flywheel.api.skin;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

import org.jetbrains.annotations.Nullable;

import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/**
 * Server-side routing for rigged FWS models. Registration, tracking and an affirmative host
 * decision only select candidates. Every observer still needs their own database binding and grant.
 * Both predicates run on the server thread and must not wait for I/O.
 */
public record EntitySkinHost(Identifier adapter, Predicate<Entity> accepts, BiPredicate<Entity, ServerPlayer> visible) {
	private static final Map<Identifier, EntitySkinHost> HOSTS = new ConcurrentHashMap<>();

	public EntitySkinHost {
		Objects.requireNonNull(accepts);
		Objects.requireNonNull(visible);
		if (adapter.getPath().isEmpty() || adapter.toString().length() > 128 || adapter.equals(SkinAvatarUpdate.ADAPTER))
			throw new IllegalArgumentException("Invalid entity skin adapter");
	}

	/** Register from common mod construction. The type filter is stable, the per-viewer predicate is dynamic. */
	public void register() {
		if (HOSTS.putIfAbsent(adapter, this) != null) throw new IllegalStateException("Duplicate entity skin adapter " + adapter);
	}

	public static Map<Identifier, EntitySkinHost> hosts() {
		return Map.copyOf(HOSTS);
	}

	/** Inverse of key for a session index. Other targets, including item instances, are not entities. */
	public static @Nullable UUID entityId(Identifier target) {
		if (!target.getNamespace().equals("flywheel") || !target.getPath().startsWith("entity/")
				|| target.getPath().length() != 43) return null;
		try {
			var entity = UUID.fromString(target.getPath().substring(7));
			return key(entity).equals(target) ? entity : null;
		} catch (IllegalArgumentException ignored) {
			return null;
		}
	}

	public static Identifier key(UUID entity) {
		return Identifier.fromNamespaceAndPath("flywheel", "entity/" + entity);
	}
}
