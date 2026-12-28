package dev.engine_room.flywheel.api.skin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTextureView;

/**
 * Borrowed color and depth for one host hand pass. An arm and a held item have separate owners.
 * A null result declines before suppression. Never retain the views after the pass.
 */
public record HandTarget(GpuTextureView color, GpuTextureView depth, int width, int height) {
	public static HandTarget capture(RenderTarget target) {
		if (RenderSystem.outputColorTextureOverride != null || RenderSystem.outputDepthTextureOverride != null
				|| target.width < 1 || target.height < 1 || target.getColorTextureView() == null
				|| target.getDepthTextureView() == null) return null;
		return new HandTarget(target.getColorTextureView(), target.getDepthTextureView(), target.width, target.height);
	}

	public boolean matches(GpuTextureView expectedColor, GpuTextureView expectedDepth) {
		return color == expectedColor && depth == expectedDepth;
	}
}
