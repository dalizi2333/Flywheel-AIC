package dev.engine_room.flywheel.backend.engine;

import com.mojang.blaze3d.opengl.GlStateManager;
import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.blaze3d.opengl.GlTextureView;

import dev.engine_room.flywheel.backend.Samplers;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

public class TextureBinder {
	public static void bind(Identifier resourceLocation) {
		GlStateManager._bindTexture(byName(resourceLocation));
	}

	public static void bindLightAndOverlay() {
		var gameRenderer = Minecraft.getInstance().gameRenderer;

		Samplers.OVERLAY.makeActive();
		GlStateManager._bindTexture(((GlTextureView) gameRenderer.overlayTexture().getTextureView()).texture().glId());

		Samplers.LIGHT.makeActive();
		GlStateManager._bindTexture(((GlTextureView) gameRenderer.lightmap()).texture().glId());
	}

	public static void resetLightAndOverlay() {
		// 26.1.2 无 setupOverlayColor/turnOnLightLayer 生命周期，无需重置
	}

	/**
	 * Get a built-in texture by its resource location.
	 *
	 * @param texture The texture's resource location.
	 * @return The texture.
	 */
	public static int byName(Identifier texture) {
		return ((GlTexture) Minecraft.getInstance()
				.getTextureManager()
				.getTexture(texture)
				.getTexture()).glId();
	}
}
