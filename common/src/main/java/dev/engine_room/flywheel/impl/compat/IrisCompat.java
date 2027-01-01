package dev.engine_room.flywheel.impl.compat;

import java.util.Map;

import org.joml.Matrix4fc;

import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.blaze3d.textures.GpuTextureView;

import dev.engine_room.flywheel.impl.FlwImpl;
import net.irisshaders.iris.Iris;
import net.irisshaders.iris.api.v0.IrisApi;
import net.irisshaders.iris.pathways.HandRenderer;
import net.irisshaders.iris.pbr.texture.PBRTextureManager;
import net.irisshaders.iris.shaderpack.materialmap.NamespacedId;
import net.irisshaders.iris.shaderpack.materialmap.WorldRenderingSettings;
import net.irisshaders.iris.shadows.ShadowRenderer;
import net.irisshaders.iris.vertices.ImmediateState;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;

public final class IrisCompat {
	public static final boolean ACTIVE = CompatMod.IRIS.isLoaded;

	static {
		if (ACTIVE) {
			FlwImpl.LOGGER.debug("Detected Iris");
		}
	}

	private IrisCompat() {
	}

	public static boolean isShaderPackInUse() {
		if (!ACTIVE) {
			return false;
		}

		return Internals.isShaderPackInUse();
	}

	public static boolean isRenderingShadowPass() {
		if (!ACTIVE) {
			return false;
		}

		return Internals.isRenderingShadowPass();
	}

	public static boolean drawOutsideIris(Runnable draw) {
		return ACTIVE && Internals.drawOutsideIris(draw);
	}

	public static boolean isHandPass(boolean solidOnly) {
		return ACTIVE && Internals.isHandPass(solidOnly);
	}

	public static void onAlbedo(GpuTextureView texture) {
		if (ACTIVE) Internals.onAlbedo(texture);
	}

	public static Map<String, RenderSetup.TextureAndSampler> pbrTextures(AbstractTexture atlas) {
		return Internals.pbrTextures(atlas);
	}

	public static int entityId(Identifier entity) {
		return ACTIVE ? Internals.entityId(entity) : -1;
	}

	public static Matrix4fc shadowView() {
		return Internals.shadowView();
	}

	public static boolean availableActorPalette(int binding) {
		return ACTIVE && Internals.availableActorPalette(binding);
	}

	private static final class Internals {
		static boolean availableActorPalette(int binding) {
			// The official Colorwheel 1.3.2 pipeline shifts shader-pack SSBOs by ten.
			return Iris.getCurrentPack().map(pack -> {
				var buffers = pack.getBufferObjects();
				return buffers == null || !buffers.containsKey(binding - 10) && !buffers.containsKey(binding);
			}).orElse(false);
		}

		static Matrix4fc shadowView() {
			return ShadowRenderer.MODELVIEW;
		}

		static int entityId(Identifier entity) {
			var ids = WorldRenderingSettings.INSTANCE.getEntityIds();
			return ids == null ? -1 : ids.applyAsInt(new NamespacedId(entity.getNamespace(), entity.getPath()));
		}

		static boolean isShaderPackInUse() {
			return IrisApi.getInstance()
					.isShaderPackInUse();
		}

		static boolean isRenderingShadowPass() {
			return IrisApi.getInstance()
					.isRenderingShadowPass();
		}

		static boolean drawOutsideIris(Runnable draw) {
			// Iris can redirect vanilla pipeline writes to a temporary world framebuffer.
			if (ImmediateState.isRenderingLevel || ImmediateState.safeToMultiply || isRenderingShadowPass()) {
				return false;
			}

			boolean previous = ImmediateState.bypass;
			ImmediateState.bypass = true;
			try {
				draw.run();
				return true;
			} finally {
				ImmediateState.bypass = previous;
			}
		}

		static boolean isHandPass(boolean solidOnly) {
			if (!ImmediateState.isRenderingLevel || !isShaderPackInUse()) {
				return false;
			}
			var hand = HandRenderer.INSTANCE;
			return hand.isActive() && (!solidOnly || hand.isRenderingSolid());
		}

		static void onAlbedo(GpuTextureView texture) {
			var pipeline = Iris.getPipelineManager().getPipelineNullable();
			if (pipeline != null) pipeline.onSetAlbedoTex(texture);
		}

		static Map<String, RenderSetup.TextureAndSampler> pbrTextures(AbstractTexture atlas) {
			var holder = PBRTextureManager.INSTANCE.getOrLoadHolder(((GlTexture) atlas.getTexture()).glId());
			var normal = holder.normalTexture();
			var specular = holder.specularTexture();
			return Map.of("NormalAtlas", new RenderSetup.TextureAndSampler(normal.getTextureView(), atlas.getSampler()),
					"SpecularAtlas", new RenderSetup.TextureAndSampler(specular.getTextureView(), atlas.getSampler()));
		}
	}
}
