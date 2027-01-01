package dev.engine_room.flywheel.impl.visualization;

import java.lang.reflect.Method;

import org.jspecify.annotations.Nullable;

import dev.engine_room.flywheel.api.backend.Backend;
import dev.engine_room.flywheel.api.backend.BackendManager;
import dev.engine_room.flywheel.api.backend.Engine;
import dev.engine_room.flywheel.api.backend.RenderContext;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import dev.engine_room.flywheel.backend.actor.WorldActors;
import dev.engine_room.flywheel.impl.FlwImpl;
import dev.engine_room.flywheel.impl.compat.IrisCompat;
import dev.engine_room.flywheel.impl.event.RenderContextImpl;

/** Narrow optional bridge to the public methods on Colorwheel's engine and entity context. */
final class ActorPass {
	private final WorldActors actors;
	private final @Nullable Method refresh;

	private ActorPass(WorldActors actors, @Nullable Method refresh) {
		this.actors = actors;
		this.refresh = refresh;
	}

	static @Nullable ActorPass create(Engine engine, VisualizationContext world, Runnable awaitFrame) {
		var backend = Backend.REGISTRY.getIdOrThrow(BackendManager.currentBackend());
		if (backend.toString().equals("flywheel:indirect") && !IrisCompat.isShaderPackInUse()) {
			if (!WorldActors.enabled(false, true)) return null;
			return new ActorPass(new WorldActors(world, id -> world, awaitFrame, null, true), null);
		}
		if (!backend.toString().equals("colorwheel:indirect") || !IrisCompat.isShaderPackInUse()) return null;
		boolean palette = IrisCompat.availableActorPalette(WorldActors.ACTOR_BINDING);
		if (!WorldActors.enabled(true, palette)) return null;
		try {
			var entityContext = world.getClass().getMethod("getEntityVisualCtx", int.class);
			var begin = engine.getClass().getMethod("beginFrame", RenderContext.class);
			return new ActorPass(new WorldActors(world, id -> {
				try {
					return (VisualizationContext) entityContext.invoke(world, IrisCompat.entityId(id));
				} catch (ReflectiveOperationException e) {
					throw new IllegalStateException("Failed to obtain the Colorwheel entity context", e);
				}
			}, awaitFrame, IrisCompat::shadowView, palette, IrisCompat.availableActorPalette(WorldActors.SKIN_BINDING)), begin);
		} catch (ReflectiveOperationException e) {
			FlwImpl.LOGGER.warn("Keeping host actor submissions. Colorwheel lacks the expected entity pass API.", e);
			return null;
		}
	}

	void begin(RenderContext context) {
		actors.begin(context);
	}

	void close() {
		actors.close();
	}

	void render(Engine engine, RenderContext context) {
		finish(engine, context);
		actors.render(engine, context);
	}

	private void finish(Engine engine, RenderContext context) {
		boolean main = context instanceof RenderContextImpl;
		if (!main && !IrisCompat.isRenderingShadowPass()) return;
		boolean changed = actors.finish(main);
		if (main) actors.end();
		// Colorwheel normally stages instances once per frame. An entity collected
		// after its shadow pass must use today's camera pose and visibility set.
		if (changed && refresh != null) {
			try {
				refresh.invoke(engine, context);
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException("Failed to prepare Colorwheel's updated entity set", e);
			}
		}
	}
}
