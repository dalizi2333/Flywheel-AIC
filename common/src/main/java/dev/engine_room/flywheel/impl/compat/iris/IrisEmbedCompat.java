package dev.engine_room.flywheel.impl.compat.iris;

import dev.engine_room.flywheel.backend.engine.iris.IrisEmbeddingEngine;
import dev.engine_room.flywheel.impl.LevelRendererDuck;
import dev.engine_room.flywheel.impl.event.RenderContextImpl;
import dev.engine_room.flywheel.impl.visualization.VisualizationManagerImpl;
import net.minecraft.client.renderer.LevelRenderer;

/**
 * PLAN_IRIS_EMBEDDING.md S6：嵌入点渲染入口（FlywheelNeoForge 事件监听转发）。
 * <p>
 * 半透明时机（AfterTranslucentFeatures，translucent 地形之前）经此转发到
 * {@link IrisEmbeddingEngine#renderTranslucent}；仅嵌入点引擎生效（其他后端 no-op）。
 */
public final class IrisEmbedCompat {
	private IrisEmbedCompat() {
	}

	public static void renderTranslucent(LevelRenderer levelRenderer) {
		if (!(levelRenderer instanceof LevelRendererDuck duck)) {
			return;
		}

		RenderContextImpl ctx = duck.flywheel$getRenderContext();

		if (ctx == null) {
			return;
		}

		VisualizationManagerImpl manager = VisualizationManagerImpl.get(ctx.level());

		if (manager == null) {
			return;
		}

		if (manager.getEngineImpl() instanceof IrisEmbeddingEngine embeddingEngine) {
			embeddingEngine.renderTranslucent(ctx);
		}
	}
}
