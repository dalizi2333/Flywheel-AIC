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

import dev.engine_room.flywheel.api.backend.RenderContext;
import dev.engine_room.flywheel.api.material.CardinalLightingMode;
import dev.engine_room.flywheel.api.material.Transparency;
import dev.engine_room.flywheel.api.model.Model;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import dev.engine_room.flywheel.lib.instance.InstanceTypes;
import dev.engine_room.flywheel.lib.instance.PosedInstance;
import dev.engine_room.flywheel.lib.material.CutoutShaders;
import dev.engine_room.flywheel.lib.material.SimpleMaterial;
import dev.engine_room.flywheel.lib.model.SimpleModel;
import dev.engine_room.flywheel.lib.util.ShadersModHelper;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.Vec3i;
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

	private final Map<Key, Batch> batches = new HashMap<>();
	private final Function<Identifier, VisualizationContext> contexts;
	private final Runnable awaitFrame;
	private final @Nullable Supplier<Matrix4fc> shadowView;
	private final Matrix4f position = new Matrix4f();
	private final Matrix3f normal = new Matrix3f();
	private boolean shadowSpace;
	private final VisualizationContext world;
	private RenderContext frame;
	private Vec3i origin;
	private boolean ready, shadowDone, mainDone;

	public WorldActors(VisualizationContext world, Function<Identifier, VisualizationContext> contexts,
			Runnable awaitFrame, @Nullable Supplier<Matrix4fc> shadowView) {
		this.world = world;
		this.contexts = contexts;
		this.awaitFrame = awaitFrame;
		this.shadowView = shadowView;
	}

	/** Render-thread lookup. Always re-check for every layer and never retain this reference. */
	public static @Nullable WorldActors current(Level level) {
		var actors = CURRENT.get();
		if (actors == null || actors.frame.level() != level || actors.mainDone) return null;
		if (ShadersModHelper.isRenderingShadowPass() && actors.shadowDone) return null;
		return actors;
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
				&& Set.of("NO_CARDINAL_LIGHTING", "NO_OVERLAY", "PER_FACE_LIGHTING").containsAll(defines.flags())
				&& (defines.values().isEmpty() || defines.values().equals(Map.of("ALPHA_CUTOUT", "0.1")));
	}

	public void begin(RenderContext frame) {
		this.frame = frame;
		ready = shadowDone = mainDone = false;
		shadowSpace = false;
		position.identity();
		normal.identity();
		CURRENT.set(this);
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
		if (CURRENT.get() != this || mainDone || !supports(pipeline) || geometry.partCount() != pose.size()) return false;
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
		var key = new Key(entity, geometry, pipeline, texture);
		var batch = batches.computeIfAbsent(key, k -> new Batch(k, contexts.apply(k.entity)));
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
		frame = null;
	}

	public void close() {
		end();
		clear();
	}

	private void clear() {
		batches.values().forEach(Batch::clear);
		batches.clear();
	}

	private record Key(Identifier entity, ActorGeometry geometry, RenderPipeline pipeline, Identifier texture) {
	}

	private static final class Batch {
		private final VisualizationContext context;
		private final List<PosedInstance[]> slots = new ArrayList<>();
		private final Model[] models;
		private int used;
		private boolean shadow;

		Batch(Key key, VisualizationContext context) {
			this.context = context;
			var pipeline = key.pipeline;
			boolean translucent = pipeline.getColorTargetState().blendFunction().isPresent();
			var flags = pipeline.getShaderDefines().flags();
			var material = SimpleMaterial.builder()
					.texture(key.texture)
					.mipmap(false)
					.backfaceCulling(pipeline.isCull())
					.ambientOcclusion(false)
					.cardinalLightingMode(flags.contains("NO_CARDINAL_LIGHTING") ? CardinalLightingMode.OFF : CardinalLightingMode.ENTITY)
					.useOverlay(!flags.contains("NO_OVERLAY"))
					.cutout(pipeline.getShaderDefines().values().isEmpty() ? CutoutShaders.OFF : CutoutShaders.ONE_TENTH)
					.transparency(translucent ? Transparency.TRANSLUCENT : Transparency.OPAQUE)
					.build();
			var parts = key.geometry.parts;
			models = new Model[parts.length];
			for (int i = 0; i < parts.length; i++) {
				models[i] = new SimpleModel(List.of(new Model.ConfiguredMesh(material, parts[i])));
			}
		}

		void place(ActorPose pose, boolean shadow, Matrix4f position, Matrix3f normal, float x, float y, float z) {
			if (used != 0 && this.shadow != shadow) used = 0;
			this.shadow = shadow;
			if (used == slots.size()) slots.add(new PosedInstance[models.length]);
			var instances = slots.get(used++);
			for (int i = 0; i < instances.length; ++i) {
				if (pose.visible(i)) {
					if (instances[i] == null) {
						instances[i] = context.instancerProvider().instancer(InstanceTypes.POSED, models[i]).createInstance();
					}
					pose.place(instances[i], i, position, normal, x, y, z);
				} else if (instances[i] != null) {
					instances[i].delete();
					instances[i] = null;
				}
			}
		}

		boolean finish(boolean shadow) {
			if (this.shadow != shadow) used = 0;
			while (slots.size() > used) {
				for (var instance : slots.removeLast()) {
					if (instance != null) instance.delete();
				}
			}
			used = 0;
			return slots.isEmpty();
		}

		void clear() {
			used = 0;
			finish(shadow);
		}
	}
}
