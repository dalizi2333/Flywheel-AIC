package dev.engine_room.flywheel.api.skin;

import java.util.HashMap;
import java.util.Map;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;

import net.minecraft.client.Minecraft;
import net.minecraft.network.Connection;
import net.minecraft.resources.Identifier;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** Bounded per-connection replacement queue. Adapter callbacks run on the client thread, outside a draw. */
public final class ClientSkins {
	public interface Receiver {
		void replace(SkinUpdate update);
		/** Advertise FWS2 only when replaceModel handles the complete pair of item maps. */
		default boolean supportsItemMaterials() { return false; }
		/** Material-only receivers must not keep a reusable binding for a model they never installed. */
		default void replaceModel(SkinUpdate update, SkinAsset asset) {
			throw new UnsupportedOperationException("Receiver does not support model replacements");
		}
		void disconnect();
	}

	/** Opt in to the full FWY1 transport independently of material-only adapters. */
	public interface AvatarReceiver extends Receiver {
		/** Opt in only if the renderer can consume FWY2 texture, spring and motion data. */
		default boolean supportsEffects() { return false; }

		@Override
		void replaceModel(SkinUpdate update, SkinAsset asset);
	}

	/** Supports player UUID targets as well as the local avatar. */
	public interface RemoteAvatarReceiver extends AvatarReceiver {
		/**
		 * Both looks are authorized. Only an already visible matching revision may bridge the swap,
		 * for at most three frames and never past the given System.nanoTime deadline.
		 * Clear, disconnect and newer deliveries override this permission.
		 */
		default void swapModel(SkinUpdate update, SkinAsset asset, long previousRevision, long deadline) {
			replaceModel(update, asset);
		}
	}

	private record Key(Identifier adapter, Identifier target) {}
	private static final Map<Identifier, Receiver> RECEIVERS = new HashMap<>();
	private record Delivery(SkinUpdate material, SkinAsset asset, long previousRevision, long deadline) {}
	// Four registry pages of metadata. Payload bytes cap large images independently.
	private static final RevisionQueue<Key, Delivery> INBOX = new RevisionQueue<>(4 * SkinRegistry.PAGE, 16L << 20, Delivery::asset);
	private static final SkinResidency<Key> ACTIVE = new SkinResidency<>(64L << 20);
	private static final Map<Key, SkinUpdate> RELEASES = new HashMap<>();
	// If a replacement misses the next frame's install budget, still retire the old avatar.
	private static final Map<Key, SkinUpdate> REPLACEMENTS = new HashMap<>();
	private static boolean warned;
	private static boolean warnedRelease;

	private ClientSkins() {}

	/** Register once, during client setup. */
	public static synchronized void register(Identifier adapter, Receiver receiver) {
		if (RECEIVERS.putIfAbsent(adapter, receiver) != null) throw new IllegalArgumentException("Duplicate skin adapter " + adapter);
	}

	public static NativeImage image(SkinPixels pixels) {
		NativeImage image = new NativeImage(pixels.width(), pixels.height(), false);
		for (int y = 0; y < pixels.height(); y++) {
			for (int x = 0; x < pixels.width(); x++) image.setPixel(x, y, pixels.argb(x, y));
		}
		return image;
	}

	public static void install(IEventBus modBus) {
		modBus.addListener(RegisterClientPayloadHandlersEvent.class, event -> {
			event.register(AppearanceMenu.Reply.TYPE, (packet, ctx) -> ClientAppearance.receive(ctx.connection(), packet));
			event.register(EntitySkins.Update.TYPE, (packet, ctx) -> {
				var mc = Minecraft.getInstance();
				var listener = mc.getConnection();
				if (listener != null && listener.getConnection() == ctx.connection() && mc.level != null)
					packet.apply(mc.level.getEntity(packet.entityId()));
			});
			event.register(SkinUpdate.TYPE, (packet, ctx) -> {
				if (SkinAvatarUpdate.ADAPTER.equals(packet.adapter()) && !SkinAvatarUpdate.TARGET.equals(packet.target())) {
					// A remote player accepts only a full model or a withdrawal, never a recolor.
					if (packet.base() != null || !remoteTarget(packet.target())) return;
				}
				accept(ctx.connection(), packet, null, 0);
			});
			event.register(SkinModelUpdate.TYPE, (packet, ctx) -> accept(ctx.connection(), packet.material(), packet.asset(), 0));
			event.register(SkinAvatarUpdate.TYPE, (packet, ctx) -> {
				if (RECEIVERS.get(packet.adapter()) instanceof AvatarReceiver)
					accept(ctx.connection(), packet.material(), packet.asset(), 0);
			});
			event.register(SkinRemoteAvatarUpdate.TYPE, (packet, ctx) -> {
				if (remoteTarget(packet.target())) accept(ctx.connection(), packet.material(), packet.asset(), 0);
			});
			event.register(SkinRemoteAvatarSwap.TYPE, (packet, ctx) -> {
				var next = packet.next();
				if (remoteTarget(next.target()))
					accept(ctx.connection(), next.material(), next.asset(), packet.previousRevision());
			});
			event.register(SkinModelReference.TYPE, (packet, ctx) -> {
				if (!current(ctx.connection(), packet.adapter())) return;
				if (SkinAvatarUpdate.ADAPTER.equals(packet.adapter()) && !remoteTarget(packet.target())) return;
				var asset = lookup(packet.adapter(), packet.digest());
				if (asset == null) {
					withdraw(new SkinUpdate(packet.adapter(), packet.target(), packet.revision(), null, null), true);
					return;
				}
				accept(ctx.connection(), new SkinUpdate(packet.adapter(), packet.target(), packet.revision(),
						asset.palette(), asset.icon()), asset, 0);
			});
		});
		var bus = NeoForge.EVENT_BUS;
		bus.addListener(EventPriority.HIGHEST, RenderFrameEvent.Pre.class, event -> {
			var mc = Minecraft.getInstance();
			if (mc.level == null) return;
			// Releases cannot be starved by an install backlog or a loading overlay.
			if (!RELEASES.isEmpty()) RELEASES.entrySet().removeIf(entry -> release(entry.getKey(), entry.getValue()));
			if (mc.getOverlay() == null) INBOX.drain(2, ClientSkins::publish);
			if (!REPLACEMENTS.isEmpty()) {
				REPLACEMENTS.forEach((key, removal) -> {
					// Leave the incoming grant and its queue position intact.
					if (ACTIVE.contains(key) && !release(key, removal)) RELEASES.put(key, removal);
				});
				REPLACEMENTS.clear();
			}
		});
		bus.addListener(ClientPlayerNetworkEvent.LoggingIn.class, event -> {
			var listener = Minecraft.getInstance().getConnection();
			if (listener != null && NetworkRegistry.hasChannel(listener, SkinItemMaterialReady.TYPE.id())) {
				var items = RECEIVERS.entrySet().stream().filter(e -> e.getValue().supportsItemMaterials())
						.map(Map.Entry::getKey).collect(java.util.stream.Collectors.toSet());
				if (!items.isEmpty()) listener.send(new SkinItemMaterialReady(items));
			}
			if (listener != null && RECEIVERS.get(SkinAvatarUpdate.ADAPTER) instanceof AvatarReceiver avatar
					&& avatar.supportsEffects() && NetworkRegistry.hasChannel(listener, SkinAvatarEffectsReady.TYPE.id()))
				listener.send(SkinAvatarEffectsReady.INSTANCE);
			if (listener != null && RECEIVERS.get(SkinAvatarUpdate.ADAPTER) instanceof AvatarReceiver &&
					NetworkRegistry.hasChannel(listener, SkinAvatarReady.TYPE.id())) listener.send(SkinAvatarReady.INSTANCE);
			if (listener != null && RECEIVERS.get(SkinAvatarUpdate.ADAPTER) instanceof RemoteAvatarReceiver &&
					NetworkRegistry.hasChannel(listener, SkinRemoteAvatarReady.TYPE.id())) listener.send(SkinRemoteAvatarReady.INSTANCE);
		});
		bus.addListener(EventPriority.HIGHEST, ClientPlayerNetworkEvent.LoggingOut.class, event -> {
			ClientAppearance.closeCurrent();
			INBOX.clear();
			RELEASES.clear();
			REPLACEMENTS.clear();
			ACTIVE.clear();
			warned = warnedRelease = false;
			for (var receiver : RECEIVERS.values()) {
				try {
					receiver.disconnect();
				} catch (RuntimeException error) {
					LogUtils.getLogger().warn("Could not release session skins", error);
				}
			}
		});
	}

	private static boolean remoteTarget(Identifier target) {
		var player = SkinRemoteAvatarUpdate.player(target);
		var self = Minecraft.getInstance().player;
		return player != null && (self == null || !player.equals(self.getUUID()))
				&& RECEIVERS.get(SkinAvatarUpdate.ADAPTER) instanceof RemoteAvatarReceiver;
	}

	private static boolean current(Connection source, Identifier adapter) {
		var listener = Minecraft.getInstance().getConnection();
		return listener != null && listener.getConnection() == source && RECEIVERS.containsKey(adapter);
	}

	private static SkinAsset lookup(Identifier adapter, String digest) {
		return ACTIVE.lookup(adapter.toString(), digest);
	}

	private static void accept(Connection source, SkinUpdate update, SkinAsset asset, long previousRevision) {
		if (!current(source, update.adapter())) return;
		if (asset != null && asset.material() != null && !RECEIVERS.get(update.adapter()).supportsItemMaterials()) {
			withdraw(removal(update), true);
			return;
		}
		if (asset != null && asset.effects() != null
				&& !(RECEIVERS.get(update.adapter()) instanceof AvatarReceiver avatar && avatar.supportsEffects())) {
			withdraw(removal(update), true);
			return;
		}
		if (update.base() == null) {
			withdraw(update, false);
			return;
		}
		var key = new Key(update.adapter(), update.target());
		if (asset != null) {
			var canonical = ACTIVE.canonical(key.adapter().toString(), asset);
			if (canonical != asset) {
				asset = canonical;
				update = new SkinUpdate(key.adapter(), key.target(), update.revision(), asset.palette(), asset.icon());
			}
		}
		long deadline = previousRevision == 0 ? 0 : System.nanoTime() + 100_000_000L;
		var result = INBOX.offer(key, update.revision(), new Delivery(update, asset, previousRevision, deadline),
				SkinResidency.payload(update.base(), update.icon(), asset));
		switch (result) {
		case STALE -> {}
		case FULL -> withdraw(removal(update), true);
		case ACCEPTED -> {
			if (SkinAvatarUpdate.ADAPTER.equals(key.adapter()) && !SkinAvatarUpdate.TARGET.equals(key.target())
					&& ACTIVE.contains(key)) REPLACEMENTS.put(key, removal(update));
			if (asset == null) ACTIVE.withdraw(key);
			else ACTIVE.grant(key, key.adapter().toString(), asset);
		}
		}
	}

	private static void withdraw(SkinUpdate removal, boolean rejected) {
		var key = new Key(removal.adapter(), removal.target());
		if (!INBOX.cancel(key, removal.revision())) return;
		REPLACEMENTS.remove(key);
		ACTIVE.withdraw(key);
		if (ACTIVE.contains(key)) RELEASES.put(key, removal);
		if (rejected) reject(removal);
	}

	private static SkinUpdate removal(SkinUpdate update) {
		return new SkinUpdate(update.adapter(), update.target(), update.revision(), null, null);
	}

	/**
	 * Report a failed deferred install on the client thread. The exact asset object and revision must
	 * still be live. Late worker completions cannot reject a new login or a superseding delivery.
	 */
	public static void rejectModel(SkinUpdate update, SkinAsset expected) {
		var key = new Key(update.adapter(), update.target());
		if (expected == null || !INBOX.current(key, update.revision()) || !ACTIVE.contains(key)
				|| ACTIVE.model(key) != expected || RELEASES.containsKey(key)) return;
		ACTIVE.withdraw(key);
		RELEASES.put(key, removal(update));
		reject(update);
	}

	private static void reject(SkinUpdate update) {
		var listener = Minecraft.getInstance().getConnection();
		if (listener != null && NetworkRegistry.hasChannel(listener, SkinRejection.TYPE.id())) {
			listener.send(new SkinRejection(update.adapter(), update.target(), update.revision()));
		} else if (!warned) {
			warned = true;
			LogUtils.getLogger().warn("Session skin installation rejected, remote does not support retry receipts");
		}
	}

	private static boolean release(Key key, SkinUpdate removal) {
		try {
			RECEIVERS.get(key.adapter()).replace(removal);
			ACTIVE.remove(key);
			return true;
		} catch (RuntimeException error) {
			if (!warnedRelease) {
				warnedRelease = true;
				LogUtils.getLogger().error("Could not release skin for {}, retrying on the next frame", key.adapter(), error);
			}
			return false;
		}
	}

	private static void publish(Delivery delivery) {
		var update = delivery.material();
		var key = new Key(update.adapter(), update.target());
		REPLACEMENTS.remove(key);
		if (!RELEASES.containsKey(key) && ACTIVE.reserve(key, update.adapter().toString(), update.base(), update.icon(), delivery.asset())) {
			try {
				var receiver = RECEIVERS.get(update.adapter());
				var asset = ACTIVE.model(key);
				if (asset == null) receiver.replace(update);
				else if (delivery.previousRevision() > 0 && receiver instanceof RemoteAvatarReceiver remote
						&& System.nanoTime() - delivery.deadline() < 0)
					remote.swapModel(update, asset, delivery.previousRevision(), delivery.deadline());
				else receiver.replaceModel(update, asset);
				return;
			} catch (RuntimeException error) {
				LogUtils.getLogger().warn("Could not install skin for {}", update.adapter(), error);
			}
		}
		ACTIVE.withdraw(key);
		if (ACTIVE.contains(key)) {
			var removal = removal(update);
			if (!release(key, removal)) RELEASES.put(key, removal);
			else RELEASES.remove(key);
		}
		reject(update);
	}
}
