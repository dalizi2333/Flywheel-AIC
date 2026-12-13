package dev.engine_room.flywheel.backend.item;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.OptionalInt;

import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector4f;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.CompareOp;
import com.mojang.blaze3d.platform.DestFactor;
import com.mojang.blaze3d.platform.SourceFactor;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.QuadInstance;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;

import dev.engine_room.flywheel.backend.FlwBackend;
import dev.engine_room.flywheel.lib.internal.FlwLibLink;
import dev.engine_room.flywheel.lib.util.IdentifierUtil;
import dev.engine_room.flywheel.lib.util.ShadersModHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;

/**
 * Opt-in development path for one baked test mesh shared by the GUI atlas and both hands.
 */
public final class GpuItemRenderer {
	private static final boolean ENABLED = Boolean.getBoolean("flywheel.experimental.gpuItems");
	private static final int PBR_INSPECTION = switch (System.getProperty("flywheel.experimental.handPbrInspect", "")) {
		case "normal" -> 1;
		case "specular" -> 2;
		default -> 0;
	};
	private static final String SAMPLE_NAMESPACE = "flywheel_testmodelmod";
	private static final String SAMPLE_SPRITE_PREFIX = "block/gpu_item_probe/";
	private static final String LENS_SPRITE = SAMPLE_SPRITE_PREFIX + "tinted_glass";
	// Use the same format for packing and drawing. Iris extends the vanilla entity format in its world pass.
	private static final VertexFormat VERTEX_FORMAT = VertexFormat.builder()
			.add("Position", VertexFormatElement.POSITION)
			.add("Color", VertexFormatElement.COLOR)
			.add("UV0", VertexFormatElement.UV0)
			.add("Normal", VertexFormatElement.NORMAL)
			.padding(1)
			.build();
	private static final RenderPipeline PIPELINE = RenderPipeline.builder()
			.withLocation(IdentifierUtil.id("pipeline/gpu_item_probe"))
			.withVertexShader(IdentifierUtil.id("core/gpu_item_probe"))
			.withFragmentShader("core/item")
			.withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
			.withUniform("Projection", UniformType.UNIFORM_BUFFER)
			.withUniform("Fog", UniformType.UNIFORM_BUFFER)
			.withUniform("Lighting", UniformType.UNIFORM_BUFFER)
			.withSampler("Sampler0")
			.withSampler("Sampler2")
			.withVertexFormat(VERTEX_FORMAT, VertexFormat.Mode.QUADS)
			.withDepthStencilState(DepthStencilState.DEFAULT)
			.withShaderDefine("ALPHA_CUTOUT", 0.1f)
			.build();
	private static final RenderSetup TEXTURES = RenderSetup.builder(PIPELINE)
			.withTexture("Sampler0", TextureAtlas.LOCATION_BLOCKS)
			.useLightmap()
			.createRenderSetup();
	private static final DepthStencilState READ_HAND_DEPTH = new DepthStencilState(CompareOp.LESS_THAN_OR_EQUAL, false);
	private static final RenderPipeline HAND_PBR = handPipeline("hand_pbr")
			.withSampler("NormalAtlas").withSampler("SpecularAtlas")
			.withDepthStencilState(DepthStencilState.DEFAULT).build();
	private static final RenderPipeline HAND_ACCUMULATE = handPipeline("hand_oit_accumulate")
			.withSampler("NormalAtlas").withSampler("SpecularAtlas")
			.withShaderDefine("FLW_ACCUMULATION")
			.withDepthStencilState(READ_HAND_DEPTH).withColorTargetState(new ColorTargetState(BlendFunction.ADDITIVE)).build();
	private static final RenderPipeline HAND_REVEAL = handPipeline("hand_oit_reveal")
			.withShaderDefine("FLW_REVEALAGE")
			.withDepthStencilState(READ_HAND_DEPTH)
			.withColorTargetState(new ColorTargetState(new BlendFunction(SourceFactor.ZERO, DestFactor.ONE_MINUS_SRC_COLOR))).build();

	private static Mesh mesh;
	private static Mesh lensMesh;
	private static HandTransparency handTargets;
	private static int loggedContexts;
	private static boolean loggedIrisGui;
	private static int loggedIrisHands;
	private static final Matrix4f IRIS_HAND_PROJECTION = new Matrix4f();
	private static boolean capturedProjection;
	private static ProjectionMatrixBuffer handProjectionBuffer;
	private static final List<LateHand> pendingItems = new ArrayList<>(4);
	private static boolean loggedOit;
	private static final Map<ArmGeometry, Mesh> ARM_MESHES = new HashMap<>();
	private static final List<LateArm> pendingArms = new ArrayList<>(2);
	private static boolean loggedArms;

	private GpuItemRenderer() {
	}

	private static RenderPipeline.Builder handPipeline(String name) {
		return RenderPipeline.builder()
				.withLocation(IdentifierUtil.id("pipeline/" + name))
				.withVertexShader(IdentifierUtil.id("core/gpu_item_probe"))
				.withFragmentShader(IdentifierUtil.id("core/gpu_hand_material"))
				.withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
				.withUniform("Projection", UniformType.UNIFORM_BUFFER)
				.withUniform("Lighting", UniformType.UNIFORM_BUFFER)
				.withSampler("Sampler0")
				.withSampler("Sampler2")
				.withVertexFormat(VERTEX_FORMAT, VertexFormat.Mode.QUADS);
	}

	public static boolean draw(SubmitNodeStorage.ItemSubmit submit) {
		if (!ENABLED || submit.foilType() != ItemStackRenderState.FoilType.NONE
				|| submit.outlineColor() != 0 || submit.overlayCoords() != OverlayTexture.NO_OVERLAY) {
			return false;
		}
		var context = submit.displayContext();
		var quads = submit.quads();
		if ((context != ItemDisplayContext.GUI && !context.firstPerson()) || quads.isEmpty()
				|| !isSampleSprite(quads.getFirst().materialInfo().sprite().contents().name())) {
			return false;
		}
		boolean shaderPack = ShadersModHelper.isShaderPackInUse();
		boolean irisHand = shaderPack && context.firstPerson();
		boolean lens = quads.getFirst().materialInfo().sprite().contents().name().getPath().equals(LENS_SPRITE);
		if (lens && !irisHand) {
			return false;
		}
		if (shaderPack && (!ShadersModHelper.IS_IRIS_LOADED
				|| (irisHand && (!capturedProjection || !FlwLibLink.INSTANCE.isIrisHandPass(true))))) {
			return false;
		}

		var renderType = lens ? Sheets.translucentBlockItemSheet() : Sheets.cutoutBlockItemSheet();
		var target = renderType.outputTarget().getRenderTarget();
		var colorOverride = RenderSystem.outputColorTextureOverride;
		var depthOverride = RenderSystem.outputDepthTextureOverride;
		if ((colorOverride == null) != (depthOverride == null)
				|| (context == ItemDisplayContext.GUI && (colorOverride == null || !RenderSystem.getScissorStateForRenderTypeDraws().enabled()))) {
			return false;
		}
		var color = colorOverride != null ? colorOverride : target.getColorTextureView();
		var depth = depthOverride != null ? depthOverride : target.getDepthTextureView();
		if (color == null || depth == null) {
			return false;
		}

		var device = RenderSystem.getDevice();
		var geometry = lens ? lensMesh : mesh;
		if (geometry == null) {
			for (var quad : quads) {
				var material = quad.materialInfo();
				if (material.itemRenderType() != renderType || material.isTinted() || material.lightEmission() != 0
						|| !isSampleSprite(material.sprite().contents().name())) {
					return false;
				}
			}
			if (!device.precompilePipeline(PIPELINE).isValid()) {
				return false;
			}
			geometry = upload(quads);
			if (geometry == null) {
				return false;
			}
			if (lens) {
				lensMesh = geometry;
			} else {
				mesh = geometry;
			}
		} else if (!geometry.matches(quads)) {
			return false;
		}

		if (irisHand) {
			return deferIrisHand(submit, geometry, lens);
		}
		if (shaderPack) {
			if (!FlwLibLink.INSTANCE.drawOutsideIris(() -> drawMesh(submit, color, depth))) {
				return false;
			}
			if (!loggedIrisGui) {
				loggedIrisGui = true;
				FlwBackend.LOGGER.info("GPU item probe drew in GUI with Iris shader overrides bypassed");
			}
		} else {
			drawMesh(submit, color, depth);
			int contextBit = 1 << context.ordinal();
			if ((loggedContexts & contextBit) == 0) {
				loggedContexts |= contextBit;
				FlwBackend.LOGGER.info("GPU item probe drew in {}", context);
			}
		}
		return true;
	}

	private static void drawMesh(SubmitNodeStorage.ItemSubmit submit, GpuTextureView color, GpuTextureView depth) {
		var pose = submit.pose();
		drawMesh(new Matrix4f(RenderSystem.getModelViewMatrix()).mul(pose.pose()), new Matrix4f().set(pose.normal()),
				submit.lightCoords(), color, depth, null, null, mesh, TEXTURES, PIPELINE);
	}

	private static void drawMesh(Matrix4fc modelView, Matrix4fc normalMatrix, int light, GpuTextureView color, GpuTextureView depth,
			GpuBufferSlice projection, GpuBufferSlice lighting, Mesh geometry, RenderSetup textures, RenderPipeline pipeline) {
		var transforms = RenderSystem.getDynamicUniforms().writeTransform(
				modelView,
				new Vector4f(1, 1, 1, 1),
				new Vector3f(light & 0xffff, light >>> 16, pipeline == HAND_PBR ? PBR_INSPECTION : 0),
				normalMatrix);
		var indices = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS);
		var indexBuffer = indices.getBuffer(geometry.indexCount());
		var boundTextures = textures.getTextures();
		if (pipeline == HAND_PBR || pipeline == HAND_ACCUMULATE) {
			var atlas = Minecraft.getInstance().getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS);
			boundTextures.putAll(FlwLibLink.INSTANCE.irisPbrTextures(atlas));
		}
		try (var pass = RenderSystem.getDevice().createCommandEncoder()
				.createRenderPass(() -> "Flywheel GPU item", color, OptionalInt.empty(), depth, OptionalDouble.empty())) {
			pass.setPipeline(pipeline);
			var scissor = RenderSystem.getScissorStateForRenderTypeDraws();
			if (scissor.enabled()) {
				pass.enableScissor(scissor.x(), scissor.y(), scissor.width(), scissor.height());
			}
			RenderSystem.bindDefaultUniforms(pass);
			if (projection != null) {
				pass.setUniform("Projection", projection);
			}
			if (lighting != null) {
				pass.setUniform("Lighting", lighting);
			}
			pass.setUniform("DynamicTransforms", transforms);
			boundTextures.forEach((name, texture) -> pass.bindTexture(name, texture.textureView(), texture.sampler()));
			pass.setVertexBuffer(0, geometry.vertices());
			pass.setIndexBuffer(indexBuffer, indices.type());
			pass.drawIndexed(0, 0, geometry.indexCount(), 1);
		}
	}

	public static void beginHandFrame() {
		capturedProjection = false;
		pendingItems.clear();
		pendingArms.clear();
	}

	public static void captureIrisHandProjection(Matrix4fc projection) {
		// The Iris translucent hand pass can rewrite Iris's projection buffer.
		// Snapshot its CPU matrix only before any solid hand has been queued.
		if (ENABLED && !capturedProjection && FlwLibLink.INSTANCE.isIrisHandPass(false)) {
			IRIS_HAND_PROJECTION.set(projection);
			capturedProjection = true;
		}
	}

	private static boolean deferIrisHand(SubmitNodeStorage.ItemSubmit submit, Mesh geometry, boolean lens) {
		var device = RenderSystem.getDevice();
		if (lens ? (!device.precompilePipeline(HAND_ACCUMULATE).isValid() || !device.precompilePipeline(HAND_REVEAL).isValid()
				|| !HandTransparency.supported()) : !device.precompilePipeline(HAND_PBR).isValid()) {
			return false;
		}
		var pose = submit.pose();
		pendingItems.add(new LateHand(submit.displayContext(), new Matrix4f(RenderSystem.getModelViewMatrix()).mul(pose.pose()),
				new Matrix4f().set(pose.normal()), submit.lightCoords(), RenderSystem.getShaderLights(), geometry, lens));
		return true;
	}

	public static boolean deferIrisArm(PoseStack.Pose pose, int light, Identifier skin, ModelPart arm, boolean sleeve) {
		if (!ENABLED || !capturedProjection || !FlwLibLink.INSTANCE.isIrisHandPass(true)
				|| !RenderSystem.getDevice().precompilePipeline(PIPELINE).isValid()) {
			return false;
		}
		var geometry = ARM_MESHES.computeIfAbsent(new ArmGeometry(arm, sleeve), key -> uploadArm(key.arm()));
		if (geometry == null) {
			return false;
		}
		pendingArms.add(new LateArm(new Matrix4f(RenderSystem.getModelViewMatrix()).mul(pose.pose()),
				new Matrix4f().set(pose.normal()), light, RenderSystem.getShaderLights(), geometry, skin));
		return true;
	}

	public static void drawDeferredIrisHands() {
		if (pendingItems.isEmpty() && pendingArms.isEmpty()) {
			return;
		}
		try {
			var target = Minecraft.getInstance().getMainRenderTarget();
			var color = target.getColorTextureView();
			if (color == null) {
				return;
			}
			FlwLibLink.INSTANCE.drawOutsideIris(() -> {
				if (handTargets == null || handTargets.width != target.width || handTargets.height != target.height) {
					if (handTargets != null) {
						handTargets.close();
					}
					handTargets = new HandTransparency(target.width, target.height);
				}
				boolean translucent = pendingItems.stream().anyMatch(LateHand::lens);
				handTargets.begin(translucent);
				var depth = handTargets.depth.view();
				if (handProjectionBuffer == null) {
					handProjectionBuffer = new ProjectionMatrixBuffer("Flywheel deferred hand");
				}
				var projection = handProjectionBuffer.getBuffer(IRIS_HAND_PROJECTION);
				for (var arm : pendingArms) {
					var textures = RenderSetup.builder(PIPELINE).withTexture("Sampler0", arm.skin()).useLightmap().createRenderSetup();
					drawMesh(arm.modelView(), arm.normalMatrix(), arm.light(), color, depth, projection, arm.lighting(), arm.mesh(), textures, PIPELINE);
					if (!loggedArms) {
						loggedArms = true;
						FlwBackend.LOGGER.info("GPU item probe drew deferred Iris player arm");
					}
				}
				for (var item : pendingItems) {
					if (!item.lens()) {
						drawDeferredHand(item, color, depth, projection);
					}
				}
				if (translucent) {
					for (var item : pendingItems) {
						if (item.lens()) {
							drawHandMaterial(item, handTargets.accumulation.view(), depth, projection, HAND_ACCUMULATE);
							drawHandMaterial(item, handTargets.revealage.view(), depth, projection, HAND_REVEAL);
						}
					}
					handTargets.composite(color);
					if (!loggedOit) {
						loggedOit = true;
						FlwBackend.LOGGER.info("GPU item probe composited hand OIT over shared arm and item depth");
					}
				}
			});
		} finally {
			beginHandFrame();
		}
	}

	private static void drawDeferredHand(LateHand hand, GpuTextureView color, GpuTextureView depth, GpuBufferSlice projection) {
		drawHandMaterial(hand, color, depth, projection, HAND_PBR);
		int contextBit = 1 << hand.context().ordinal();
		if ((loggedIrisHands & contextBit) == 0) {
			loggedIrisHands |= contextBit;
			FlwBackend.LOGGER.info("GPU item probe drew deferred Iris hand with labPBR in {}", hand.context());
		}
	}

	private static void drawHandMaterial(LateHand hand, GpuTextureView color, GpuTextureView depth, GpuBufferSlice projection,
			RenderPipeline pipeline) {
		drawMesh(hand.modelView(), hand.normalMatrix(), hand.light(), color, depth, projection, hand.lighting(), hand.mesh(), TEXTURES,
				pipeline);
	}

	private static boolean isSampleSprite(Identifier sprite) {
		return sprite.getNamespace().equals(SAMPLE_NAMESPACE) && sprite.getPath().startsWith(SAMPLE_SPRITE_PREFIX);
	}

	public static void logPipelineStatus() {
		if (ENABLED && (!ShadersModHelper.isShaderPackInUse() || ShadersModHelper.IS_IRIS_LOADED)) {
			if (RenderSystem.getDevice().precompilePipeline(PIPELINE).isValid()) {
				FlwBackend.LOGGER.info("GPU item probe pipeline ready");
			} else {
				FlwBackend.LOGGER.warn("GPU item probe pipeline unavailable; using vanilla item rendering");
			}
		}
	}

	private static Mesh upload(List<BakedQuad> quads) {
		var identity = new PoseStack().last();
		var instance = new QuadInstance();
		instance.setOverlayCoords(OverlayTexture.NO_OVERLAY);
		instance.setColor(-1);
		int bytes = Math.multiplyExact(quads.size(), 4 * VERTEX_FORMAT.getVertexSize());
		try (var storage = new ByteBufferBuilder(bytes)) {
			var builder = new BufferBuilder(storage, VertexFormat.Mode.QUADS, VERTEX_FORMAT);
			for (var quad : quads) {
				builder.putBakedQuad(identity, quad, instance);
			}
			try (var data = builder.buildOrThrow()) {
				if (data.drawState().format() != VERTEX_FORMAT) {
					FlwBackend.LOGGER.warn("GPU item probe received an unexpected packed vertex format");
					return null;
				}
				var vertices = RenderSystem.getDevice().createBuffer(() -> "Flywheel GPU item vertices", GpuBuffer.USAGE_VERTEX, data.vertexBuffer());
				FlwBackend.LOGGER.info("GPU item probe uploaded {} vertices", data.drawState().vertexCount());
				return new Mesh(List.copyOf(quads), vertices, data.drawState().indexCount());
			}
		}
	}

	private static Mesh uploadArm(ModelPart arm) {
		try (var storage = new ByteBufferBuilder(2048)) {
			var builder = new BufferBuilder(storage, VertexFormat.Mode.QUADS, VERTEX_FORMAT);
			arm.render(new PoseStack(), builder, 0, OverlayTexture.NO_OVERLAY);
			try (var data = builder.build()) {
				if (data == null || data.drawState().format() != VERTEX_FORMAT) {
					return null;
				}
				var vertices = RenderSystem.getDevice().createBuffer(() -> "Flywheel player arm vertices", GpuBuffer.USAGE_VERTEX, data.vertexBuffer());
				return new Mesh(List.of(), vertices, data.drawState().indexCount());
			}
		}
	}

	public static void clear() {
		clearForReload();
		if (handTargets != null) {
			handTargets.close();
			handTargets = null;
		}
	}

	public static void clearForReload() {
		// The main color target caches framebuffers by depth texture ID. Reusing
		// an ID after reload can leave an old depth attachment in that cache.
		// Keep the hand targets until resize or shutdown, like the main target.
		for (var arm : ARM_MESHES.values()) {
			arm.vertices().close();
		}
		ARM_MESHES.clear();
		loggedArms = false;
		loggedOit = false;
		if (lensMesh != null) {
			lensMesh.vertices().close();
			lensMesh = null;
		}
		if (mesh != null) {
			mesh.vertices().close();
			mesh = null;
			loggedContexts = 0;
			loggedIrisGui = false;
			loggedIrisHands = 0;
		}
		if (handProjectionBuffer != null) {
			handProjectionBuffer.close();
			handProjectionBuffer = null;
		}
		beginHandFrame();
	}

	private record LateHand(ItemDisplayContext context, Matrix4f modelView, Matrix4f normalMatrix, int light, GpuBufferSlice lighting,
			Mesh mesh, boolean lens) {
	}

	private record ArmGeometry(ModelPart arm, boolean sleeve) {
	}

	private record LateArm(Matrix4f modelView, Matrix4f normalMatrix, int light, GpuBufferSlice lighting, Mesh mesh, Identifier skin) {
	}

	private record Mesh(List<BakedQuad> quads, GpuBuffer vertices, int indexCount) {
		boolean matches(List<BakedQuad> candidate) {
			// ItemStackRenderState owns and reuses mutable quad lists. Compare the baked objects.
			if (candidate.size() != quads.size()) {
				return false;
			}
			for (int i = 0; i < quads.size(); i++) {
				if (candidate.get(i) != quads.get(i)) {
					return false;
				}
			}
			return true;
		}
	}
}
