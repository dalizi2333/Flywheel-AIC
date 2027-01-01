package dev.engine_room.flywheel.backend.actor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.jspecify.annotations.Nullable;

import com.mojang.blaze3d.pipeline.RenderPipeline;

import dev.engine_room.flywheel.api.backend.Engine;
import dev.engine_room.flywheel.api.backend.RenderContext;
import dev.engine_room.flywheel.api.material.CardinalLightingMode;
import dev.engine_room.flywheel.api.material.Transparency;
import dev.engine_room.flywheel.api.model.Model;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import dev.engine_room.flywheel.lib.instance.InstanceTypes;
import dev.engine_room.flywheel.lib.instance.PosedInstance;
import dev.engine_room.flywheel.lib.material.CutoutShaders;
import dev.engine_room.flywheel.lib.material.SimpleMaterial;
import dev.engine_room.flywheel.lib.material.SimpleMaterialShaders;
import dev.engine_room.flywheel.lib.material.StandardMaterialShaders;
import dev.engine_room.flywheel.lib.model.SimpleModel;
import dev.engine_room.flywheel.lib.util.IdentifierUtil;
import dev.engine_room.flywheel.lib.util.ShadersModHelper;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;

/**
 * Late world submissions for hosts which evaluate their poses in submitEntities.
 * Only available during an eligible world pass. Each accepted layer is owned by the
 * world's ordinary instancers, including its mesh pool, visibility and indirect draws.
 * GUI, outlines, special shaders and other unsupported passes stay with the host.
 */
public final class WorldActors {
	private static final ThreadLocal<WorldActors> CURRENT = new ThreadLocal<>();
	private static final Set<String> ENTITY_FLAGS = Set.of("NO_CARDINAL_LIGHTING", "NO_OVERLAY", "PER_FACE_LIGHTING");
	private static final SimpleMaterialShaders PER_FACE = new SimpleMaterialShaders(
			StandardMaterialShaders.DEFAULT.vertexSource(), IdentifierUtil.id("material/actor_per_face.frag"));
	private static final Map<String, String> CUTOUT = Map.of("ALPHA_CUTOUT", "0.1");
	private static volatile boolean shaderHost;

	/** Called by an interested client host before a world is loaded. Does not touch GL or choose a backend. */
	public static void requestShaderPass() {
		shaderHost = true;
	}

	/** Automatic selection only for the shader path and only where the full palette fits. */
	public static boolean enabled(boolean shaders, boolean paletteAvailable) {
		var explicit = System.getProperty("flywheel.actor.indirect");
		return explicit == null ? shaderHost && shaders && paletteAvailable && ActorPalette.supported()
				: Boolean.parseBoolean(explicit);
	}

	private final Map<Key, Batch> batches = new HashMap<>();
	private final Function<Identifier, VisualizationContext> contexts;
	private final Runnable awaitFrame;
	private final @Nullable Supplier<Matrix4fc> shadowView;
	private final Matrix4f position = new Matrix4f();
	private final Matrix3f normal = new Matrix3f();
	private boolean shadowSpace;
	private final VisualizationContext world;
	private final @Nullable ActorPalette palette;
	private RenderContext frame;
	private @Nullable EntityRenderState entity;
	private Vec3i origin;
	private boolean ready, shadowDone, mainDone;

	public WorldActors(VisualizationContext world, Function<Identifier, VisualizationContext> contexts,
			Runnable awaitFrame, @Nullable Supplier<Matrix4fc> shadowView, boolean paletteAvailable) {
		this.world = world;
		this.contexts = contexts;
		this.awaitFrame = awaitFrame;
		this.shadowView = shadowView;
		palette = paletteAvailable && Boolean.parseBoolean(System.getProperty("flywheel.actor.palette", "true")) && ActorPalette.supported()
				? new ActorPalette(shadowView != null) : null;
	}

	/** Render-thread lookup. Always re-check for every layer and never retain this reference. */
	public static @Nullable WorldActors current(Level level) {
		var actors = CURRENT.get();
		if (actors == null || actors.frame.level() != level || actors.mainDone) return null;
		if (ShadersModHelper.isRenderingShadowPass() && actors.shadowDone) return null;
		return actors;
	}

	/** Entity type for equipment submitted synchronously by a world renderer. Never infer it from the local player. */
	public @Nullable Identifier entityType() {
		if (entity == null || entity.entityType == null || entity.outlineColor != 0) return null;
		return BuiltInRegistries.ENTITY_TYPE.getKey(entity.entityType);
	}

	/** Dispatcher hook. Nested submissions restore the outer owner, including on exceptional exit. */
	public static void duringEntity(EntityRenderState state, CameraRenderState camera, Runnable submit) {
		var actors = CURRENT.get();
		if (actors == null) {
			submit.run();
			return;
		}
		var previous = actors.entity;
		try {
			actors.entity = camera == actors.frame.cameraRenderState() || ShadersModHelper.isRenderingShadowPass() ? state : null;
			submit.run();
		} finally {
			actors.entity = previous;
		}
	}

	public static boolean supports(RenderPipeline pipeline) {
		// A host can derive a distinct pipeline per material from the entity snippet.
		// Only accept states that have a lossless Flywheel material equivalent.
		var base = RenderPipelines.ENTITY_CUTOUT;
		var defines = pipeline.getShaderDefines();
		return pipeline.getVertexShader().equals(base.getVertexShader())
				&& pipeline.getFragmentShader().equals(base.getFragmentShader())
				&& pipeline.getVertexFormat() == base.getVertexFormat()
				&& pipeline.getVertexFormatMode() == base.getVertexFormatMode()
				&& pipeline.getPolygonMode() == base.getPolygonMode()
				&& Objects.equals(pipeline.getDepthStencilState(), base.getDepthStencilState())
				&& (pipeline.getColorTargetState().equals(base.getColorTargetState())
						|| pipeline.getColorTargetState().equals(RenderPipelines.ENTITY_TRANSLUCENT.getColorTargetState()))
				&& pipeline.getSamplers().contains("Sampler0") && base.getSamplers().containsAll(pipeline.getSamplers())
				&& base.getUniforms().containsAll(pipeline.getUniforms())
				&& ENTITY_FLAGS.containsAll(defines.flags())
				&& (defines.values().isEmpty() || defines.values().equals(CUTOUT));
	}

	public void begin(RenderContext frame) {
		this.frame = frame;
		ready = shadowDone = mainDone = false;
		shadowSpace = false;
		position.identity();
		normal.identity();
		if (palette != null) palette.begin();
		CURRENT.set(this);
	}

	public boolean supportsLocalPoses() {
		return palette != null && palette.hasSolver();
	}

	/** Check before omitting host matrices. A host can still submit its evaluated pose on failure. */
	public boolean canSolve(ActorLocalPose pose) {
		return palette != null && !pose.geometry.retired() && palette.canSolve(pose);
	}

	private void prepare() {
		if (ready) return;
		// Joining once on demand avoids racing the asynchronous recreation/compaction plan.
		awaitFrame.run();
		if (!world.renderOrigin().equals(origin)) {
			clear();
			origin = world.renderOrigin();
		}
		ready = true;
	}

	/**
	 * Pass the original entity pose, including Iris' shadow view when present. Data is copied
	 * synchronously, including per-part packed light. Return false to keep host ownership.
	 */
	public boolean submit(Identifier entity, ActorGeometry geometry, ActorPose pose, RenderPipeline pipeline, Identifier texture) {
		if (CURRENT.get() != this || mainDone || geometry.retired() || !supports(pipeline) || geometry.partCount() != pose.size()) return false;
		boolean shadow = ShadersModHelper.isRenderingShadowPass();
		if (shadow && shadowDone) return false;
		prepare();
		if (shadowSpace != shadow) {
			shadowSpace = shadow;
			if (shadow && shadowView != null) {
				// Iris submits with its light view already baked into the pose stack.
				// Colorwheel expects camera-relative geometry, then applies the light view once.
				var view = shadowView.get();
				position.set(view).invertAffine();
				normal.set(view).transpose();
			} else {
				position.identity();
				normal.identity();
			}
		}
		if (pose.locals != null && (pose.locals.geometry != geometry || !canSolve(pose.locals))) return false;
		var stream = palette != null && palette.fits(geometry.partCount()) ? palette : null;
		var key = new Key(entity, geometry, pipeline, texture, stream);
		var batch = batches.computeIfAbsent(key, k -> new Batch(k, contexts.apply(k.entity), shadowView == null));
		var camera = frame.cameraRenderState().pos;
		batch.place(pose, shadow, position, normal, (float) (camera.x - origin.getX()), (float) (camera.y - origin.getY()),
				(float) (camera.z - origin.getZ()));
		return true;
	}

	/** Finish before the engine's solid upload. A translucent continuation must reuse that upload. */
	public boolean finish(boolean main) {
		if (mainDone || !main && shadowDone) return false;
		boolean reupload = main && shadowDone && !batches.isEmpty();
		if (main) mainDone = true;
		else shadowDone = true;
		if (!batches.isEmpty()) {
			prepare();
			batches.values().removeIf(batch -> batch.finish(!main));
		}
		return reupload;
	}

	public void end() {
		if (CURRENT.get() == this) CURRENT.remove();
		entity = null;
		frame = null;
	}

	public void render(Engine engine, RenderContext context) {
		if (palette == null) engine.render(context);
		else palette.render(engine, context);
	}

	public void close() {
		end();
		clear();
		if (palette != null) palette.close();
	}

	private void clear() {
		batches.values().forEach(Batch::clear);
		batches.clear();
	}

	private record Key(Identifier entity, ActorGeometry geometry, RenderPipeline pipeline, Identifier texture, @Nullable ActorPalette palette) {
	}

	private static final class Batch {
		private final VisualizationContext context;
		private final List<PosedInstance[]> slots = new ArrayList<>();
		private final List<ActorInstance> actors = new ArrayList<>();
		private final Key key;
		private final boolean centerLight;
		private final Model[] models;
		private int used;
		private boolean shadow;

		Batch(Key key, VisualizationContext context, boolean centerLight) {
			this.centerLight = centerLight;
			this.key = key;
			this.context = context;
			var pipeline = key.pipeline;
			boolean translucent = pipeline.getColorTargetState().blendFunction().isPresent();
			var flags = pipeline.getShaderDefines().flags();
			// Native entity_cutout shades the back of a quad with -normal. Shader packs own their lighting.
			boolean unlit = flags.contains("NO_CARDINAL_LIGHTING");
			boolean perFace = centerLight && !unlit && flags.contains("PER_FACE_LIGHTING") && !pipeline.isCull();
			var material = SimpleMaterial.builder()
					.shaders(perFace ? PER_FACE : StandardMaterialShaders.DEFAULT)
					.texture(key.texture)
					.mipmap(false)
					.backfaceCulling(pipeline.isCull())
					.ambientOcclusion(false)
					.cardinalLightingMode(unlit || perFace ? CardinalLightingMode.OFF : CardinalLightingMode.ENTITY)
					.useOverlay(!flags.contains("NO_OVERLAY"))
					.cutout(pipeline.getShaderDefines().values().isEmpty() ? CutoutShaders.OFF : CutoutShaders.ONE_TENTH)
					.transparency(translucent ? Transparency.TRANSLUCENT : Transparency.OPAQUE)
					.build();
			if (key.palette != null) {
				models = new Model[]{new SimpleModel(List.of(new Model.ConfiguredMesh(material, key.geometry.whole)))};
				return;
			}
			var parts = key.geometry.parts;
			models = new Model[parts.length];
			for (int i = 0; i < parts.length; i++) {
				models[i] = new SimpleModel(List.of(new Model.ConfiguredMesh(material, parts[i])));
			}
		}

		void place(ActorPose pose, boolean shadow, Matrix4f position, Matrix3f normal, float x, float y, float z) {
			if (used != 0 && this.shadow != shadow) used = 0;
			this.shadow = shadow;
			if (key.palette != null) {
				if (used == actors.size()) actors.add(context.instancerProvider().instancer(ActorInstance.TYPE, models[0]).createInstance());
				var instance = actors.get(used++);
				pose.appearance(instance, centerLight);
				instance.pose.set(position).translateLocal(x, y, z);
				instance.normal.set(normal);
				if (!shadow) key.palette.observe(key.geometry, pose);
				instance.first = key.palette.append(key.geometry, pose, centerLight);
				instance.layerMask = key.palette.layerMask;
				instance.count = key.geometry.partCount();
				instance.setChanged();
				return;
			}
			if (used == slots.size()) slots.add(new PosedInstance[models.length]);
			var instances = slots.get(used++);
			for (int i = 0; i < instances.length; ++i) {
				if (pose.visible(i)) {
					if (instances[i] == null) {
						instances[i] = context.instancerProvider().instancer(InstanceTypes.POSED, models[i]).createInstance();
					}
					pose.place(instances[i], i, position, normal, x, y, z, centerLight);
				} else if (instances[i] != null) {
					instances[i].delete();
					instances[i] = null;
				}
			}
		}

		boolean finish(boolean shadow) {
			if (this.shadow != shadow || key.geometry.retired()) used = 0;
			while (actors.size() > used) actors.removeLast().delete();
			while (slots.size() > used) {
				for (var instance : slots.removeLast()) {
					if (instance != null) instance.delete();
				}
			}
			used = 0;
			return slots.isEmpty() && actors.isEmpty();
		}

		void clear() {
			used = 0;
			finish(shadow);
		}
	}
}
