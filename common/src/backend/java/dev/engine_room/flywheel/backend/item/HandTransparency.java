package dev.engine_room.flywheel.backend.item;

import java.util.OptionalDouble;
import java.util.OptionalInt;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;

import dev.engine_room.flywheel.lib.util.IdentifierUtil;

/** Targets for hand-only weighted blended transparency. Opaque hand geometry writes the shared depth first. */
final class HandTransparency implements AutoCloseable {
	private static final RenderPipeline COMPOSITE = RenderPipeline.builder()
			.withLocation(IdentifierUtil.id("pipeline/hand_transparency_composite"))
			.withVertexShader(IdentifierUtil.id("core/hand_transparency_composite"))
			.withFragmentShader(IdentifierUtil.id("core/hand_transparency_composite"))
			.withSampler("Accumulation")
			.withSampler("Revealage")
			.withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA))
			.withCull(false)
			.withVertexFormat(DefaultVertexFormat.EMPTY, VertexFormat.Mode.TRIANGLES)
			.build();

	final int width;
	final int height;
	final Attachment depth;
	final Attachment accumulation;
	final Attachment revealage;

	HandTransparency(int width, int height) {
		this.width = width;
		this.height = height;
		depth = create("Flywheel hand depth", TextureFormat.DEPTH32);
		accumulation = create("Flywheel hand OIT accumulation", TextureFormat.RGBA8);
		revealage = create("Flywheel hand OIT revealage", TextureFormat.RGBA8);
	}

	private Attachment create(String label, TextureFormat format) {
		var device = RenderSystem.getDevice();
		var texture = device.createTexture(label, GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_COPY_DST,
				format, width, height, 1, 1);
		return new Attachment(texture, device.createTextureView(texture));
	}

	static boolean supported() {
		return RenderSystem.getDevice().precompilePipeline(COMPOSITE).isValid();
	}

	void begin(boolean translucent) {
		var encoder = RenderSystem.getDevice().createCommandEncoder();
		encoder.clearDepthTexture(depth.texture(), 1.0);
		if (translucent) {
			encoder.clearColorTexture(accumulation.texture(), 0);
			encoder.clearColorTexture(revealage.texture(), -1);
		}
	}

	void composite(GpuTextureView target) {
		var sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
		try (var pass = RenderSystem.getDevice().createCommandEncoder()
				.createRenderPass(() -> "Flywheel hand OIT composite", target, OptionalInt.empty(), null, OptionalDouble.empty())) {
			pass.setPipeline(COMPOSITE);
			pass.bindTexture("Accumulation", accumulation.view(), sampler);
			pass.bindTexture("Revealage", revealage.view(), sampler);
			pass.draw(0, 3);
		}
	}

	@Override
	public void close() {
		revealage.close();
		accumulation.close();
		depth.close();
	}

	record Attachment(GpuTexture texture, GpuTextureView view) {
		void close() {
			view.close();
			texture.close();
		}
	}
}
