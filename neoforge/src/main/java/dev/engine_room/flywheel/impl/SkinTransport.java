package dev.engine_room.flywheel.impl;

import dev.engine_room.flywheel.api.skin.EntitySkins;
import dev.engine_room.flywheel.api.skin.SkinUpdate;
import dev.engine_room.flywheel.api.skin.SkinModelUpdate;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** The optional transport also runs on a dedicated server. Rendering stays in the client entry point. */
@Mod("flywheel")
public final class SkinTransport {
	public SkinTransport(IEventBus bus) {
		EntitySkins.install(bus);
		ServerSkinBindings.install();
		bus.addListener(RegisterPayloadHandlersEvent.class, event -> {
			var channel = event.registrar("1").optional();
			channel.playToClient(SkinUpdate.TYPE, SkinUpdate.CODEC);
			channel.playToClient(SkinModelUpdate.TYPE, SkinModelUpdate.CODEC);
		});
	}
}
