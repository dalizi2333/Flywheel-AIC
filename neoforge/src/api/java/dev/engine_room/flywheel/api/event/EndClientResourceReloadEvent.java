package dev.engine_room.flywheel.api.event;

import java.util.Optional;

import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.resources.ResourceManager;
import net.neoforged.bus.api.Event;
import net.neoforged.fml.event.IModBusEvent;

/**
 * This event is posted to mod event buses.
 * <p>
 * Since 26.1.2, the success path is forwarded from the official {@link net.neoforged.neoforge.client.event.ClientResourceLoadFinishedEvent}
 * (fired by NeoForge when the client finishes loading or reloading its resources successfully), with {@code error} always empty.
 * <p>
 * The failure path is fired from a {@code rollbackResourcePacks} mixin injection; in that case {@code error} holds the cause and
 * {@link #resourceManager()} is in its pre-rollback state.
 */
public final class EndClientResourceReloadEvent extends Event implements IModBusEvent {
	private final Minecraft minecraft;
	private final ResourceManager resourceManager;
	private final boolean initialReload;
	private final Optional<Throwable> error;

	public EndClientResourceReloadEvent(Minecraft minecraft, ResourceManager resourceManager, boolean initialReload, Optional<Throwable> error) {
		this.minecraft = minecraft;
		this.resourceManager = resourceManager;
		this.initialReload = initialReload;
		this.error = error;
	}

	public Minecraft minecraft() {
		return minecraft;
	}

	public ResourceManager resourceManager() {
		return resourceManager;
	}

	public boolean isInitialReload() {
		return initialReload;
	}

	public Optional<Throwable> error() {
		return error;
	}
}
