package dev.engine_room.flywheel.api.skin;

import java.util.ArrayList;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** One preview card, owned by the render thread. A GUI extraction borrows the view until rendering ends. */
public final class PreviewSurface implements AutoCloseable {
	private static final ArrayList<PreviewSurface> submitted = new ArrayList<>();
	private final TextureTarget target;
	private boolean closed, borrowed;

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
		if (!borrowed) {
			submitted.add(this);
			borrowed = true;
		}
	}

	/** Flywheel frame hook. The GUI has consumed every texture view extracted for this frame. */
	public static void finishFrame() {
		for (int i = 0; i < submitted.size(); i++) {
			var surface = submitted.get(i);
			surface.borrowed = false;
			if (surface.closed) surface.target.destroyBuffers();
		}
		submitted.clear();
	}

	@Override
	public void close() {
		if (closed) return;
		// Revocation can land between GUI extraction and draw. Hide the content immediately,
		// but a queued blit must still be able to sample the (now transparent) color view.
		if (borrowed) begin(0);
		else target.destroyBuffers();
		closed = true;
	}
}
