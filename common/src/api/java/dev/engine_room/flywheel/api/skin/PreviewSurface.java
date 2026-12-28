package dev.engine_room.flywheel.api.skin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Persistent color/depth pair for one visible preview. Client thread only, close after the last GUI submission. */
public final class PreviewSurface implements AutoCloseable {
	private final TextureTarget target;
	private boolean closed;

	public PreviewSurface(int width, int height) {
		if (width < 1 || height < 1 || width > 1024 || height > 1024) throw new IllegalArgumentException();
		target = new TextureTarget("Flywheel skin preview", width, height, true);
	}

	public RenderTarget begin(int background) {
		if (closed) throw new IllegalStateException();
		RenderSystem.getDevice().createCommandEncoder().clearColorAndDepthTextures(
				target.getColorTexture(), background, target.getDepthTexture(), 1.0);
		return target;
	}

	/** Reuse between animation samples. GUI clipping and layering belong to the caller. */
	public void blit(GuiGraphicsExtractor gui, int x, int y, int width, int height) {
		if (closed) throw new IllegalStateException();
		gui.blit(target.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR),
				x, y, x + width, y + height, 0, 1, 1, 0);
	}

	@Override
	public void close() {
		if (!closed) target.destroyBuffers();
		closed = true;
	}
}
