package dev.engine_room.flywheel.webui;

import dev.engine_room.flywheel.api.gui.BundledPage;

import org.lwjgl.glfw.GLFW;

import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.lifecycle.ClientStoppedEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Entry point only for the opt-in Web UI development client. */
@Mod(value = "flywheel_webui", dist = Dist.CLIENT)
public final class WebUiClient {
	private final BundledPage.Bundle bundle = BundledPage.runtime();
	private boolean opened;
	private WebUiProbe probe;

	public WebUiClient() {
		var bus = NeoForge.EVENT_BUS;
		bus.addListener((ClientStoppedEvent event) -> {
			if (probe != null) probe.stopped();
		});
		bus.addListener((ClientTickEvent.Post event) -> {
			if (!opened) open();
			if (probe != null) probe.tick();
		});
		bus.addListener((InputEvent.Key event) -> {
			if (event.getKey() == GLFW.GLFW_KEY_F8 && event.getAction() == GLFW.GLFW_PRESS) open();
		});
		bus.addListener((RenderFrameEvent.Pre event) -> {
			if (Minecraft.getInstance().screen instanceof WebUiScreen screen) screen.paint();
		});
		bus.addListener((RenderFrameEvent.Post event) -> {
			if (Minecraft.getInstance().screen instanceof WebUiScreen screen) screen.afterRender();
		});
	}

	private void open() {
		Minecraft client = Minecraft.getInstance();
		if (!client.isGameLoadFinished() || client.getOverlay() != null || client.screen instanceof WebUiScreen) return;
		if (!opened) probe = WebUiProbe.fromProperties(this::open);
		opened = true;
		client.setScreen(new WebUiScreen(client.screen, bundle, probe));
	}
}
