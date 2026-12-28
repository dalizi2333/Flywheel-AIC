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
		default void replaceModel(SkinUpdate update, SkinAsset asset) {}
		void disconnect();
	}

	private record Key(Identifier adapter, Identifier target) {}
	private static final Map<Identifier, Receiver> RECEIVERS = new HashMap<>();
	private record Delivery(SkinUpdate material, SkinAsset asset) {}
	// Four registry pages of metadata. Payload bytes cap large images independently.
	private static final RevisionQueue<Key, Delivery> INBOX = new RevisionQueue<>(4 * SkinRegistry.PAGE, 16L << 20);
	private static final SkinResidency<Key> ACTIVE = new SkinResidency<>(64L << 20);
	private static final Map<Key, SkinUpdate> RELEASES = new HashMap<>();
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
			event.register(EntitySkins.Update.TYPE, (packet, ctx) -> {
				var mc = Minecraft.getInstance();
				var listener = mc.getConnection();
				if (listener != null && listener.getConnection() == ctx.connection() && mc.level != null)
					packet.apply(mc.level.getEntity(packet.entityId()));
			});
			event.register(SkinUpdate.TYPE, (packet, ctx) -> accept(ctx.connection(), packet, null));
			event.register(SkinModelUpdate.TYPE, (packet, ctx) -> accept(ctx.connection(), packet.material(), packet.asset()));
		});
		var bus = NeoForge.EVENT_BUS;
		bus.addListener(EventPriority.HIGHEST, RenderFrameEvent.Pre.class, event -> {
			var mc = Minecraft.getInstance();
			if (mc.level == null) return;
			// Releases cannot be starved by an install backlog or a loading overlay.
			if (!RELEASES.isEmpty()) RELEASES.entrySet().removeIf(entry -> release(entry.getKey(), entry.getValue()));
			if (mc.getOverlay() == null) INBOX.drain(2, ClientSkins::publish);
		});
		bus.addListener(EventPriority.HIGHEST, ClientPlayerNetworkEvent.LoggingOut.class, event -> {
			INBOX.clear();
			RELEASES.clear();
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

	private static void accept(Connection source, SkinUpdate update, SkinAsset asset) {
		var listener = Minecraft.getInstance().getConnection();
		if (listener == null || listener.getConnection() != source || !RECEIVERS.containsKey(update.adapter())) return;
		var key = new Key(update.adapter(), update.target());
		if (update.base() == null) {
			if (INBOX.cancel(key, update.revision()) && ACTIVE.contains(key)) RELEASES.put(key, update);
			return;
		}
		var result = INBOX.offer(key, update.revision(), new Delivery(update, asset),
				SkinResidency.payload(update.base(), update.icon(), asset));
		if (result == RevisionQueue.Result.FULL) {
			// A rejected replacement must not leave an older installed or queued grant in effect.
			INBOX.cancel(key, update.revision());
			if (ACTIVE.contains(key)) RELEASES.put(key, removal(update));
			reject(update);
		}
	}

	private static SkinUpdate removal(SkinUpdate update) {
		return new SkinUpdate(update.adapter(), update.target(), update.revision(), null, null);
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
		if (!RELEASES.containsKey(key) && ACTIVE.reserve(key, update.adapter().toString(), update.base(), update.icon(), delivery.asset())) {
			try {
				var receiver = RECEIVERS.get(update.adapter());
				var asset = ACTIVE.model(key);
				if (asset == null) receiver.replace(update);
				else receiver.replaceModel(new SkinUpdate(key.adapter(), key.target(), update.revision(), asset.palette(), asset.icon()), asset);
				return;
			} catch (RuntimeException error) {
				LogUtils.getLogger().warn("Could not install skin for {}", update.adapter(), error);
			}
		}
		if (ACTIVE.contains(key)) {
			var removal = removal(update);
			if (!release(key, removal)) RELEASES.put(key, removal);
			else RELEASES.remove(key);
		}
		reject(update);
	}
}
