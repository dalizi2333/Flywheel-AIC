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
	private static final RevisionQueue<Key, Delivery> INBOX = new RevisionQueue<>(16);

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
			if (mc.level != null && mc.getOverlay() == null) INBOX.drain(2, ClientSkins::publish);
		});
		bus.addListener(EventPriority.HIGHEST, ClientPlayerNetworkEvent.LoggingOut.class, event -> {
			INBOX.clear();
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
		INBOX.offer(new Key(update.adapter(), update.target()), update.revision(), new Delivery(update, asset));
	}

	private static void publish(Delivery delivery) {
		var update = delivery.material();
		try {
			var receiver = RECEIVERS.get(update.adapter());
			if (delivery.asset() == null) receiver.replace(update);
			else receiver.replaceModel(update, delivery.asset());
		} catch (RuntimeException error) {
			LogUtils.getLogger().warn("Could not install skin for {}", update.adapter(), error);
		}
	}
}
