package dev.engine_room.flywheel.api.internal;

import net.minecraft.client.renderer.texture.AbstractTexture;

/** Borrow these textures only until the returned cleanup runs, including across shader changes. */
public interface SessionMaterialLink {
	SessionMaterialLink INSTANCE = DependencyInjection.load(SessionMaterialLink.class,
			"dev.engine_room.flywheel.impl.SessionMaterialLinkImpl");

	Runnable attach(AbstractTexture base, AbstractTexture normal, AbstractTexture specular);
}
