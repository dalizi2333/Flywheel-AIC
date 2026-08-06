package dev.engine_room.flywheel.impl.compat.iris;

import dev.engine_room.flywheel.backend.engine.iris.IrisEmbeddingEngine;
import dev.engine_room.flywheel.backend.engine.iris.ShadowRenderContext;
import dev.engine_room.flywheel.backend.engine.iris.ShadowRenderingPhase;
import dev.engine_room.flywheel.impl.LevelRendererDuck;
import dev.engine_room.flywheel.impl.event.RenderContextImpl;
import dev.engine_room.flywheel.impl.visualization.VisualizationManagerImpl;
import net.irisshaders.iris.shadows.ShadowRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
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

	/**
	 * P2：shadow pass 提交（ShadowRendererMixin 锚点转发）。
	 * <p>
	 * 阴影矩阵取自 Iris {@link ShadowRenderer#MODELVIEW}/{@link ShadowRenderer#PROJECTION}
	 * （正交阴影相机），渲染上下文其余字段复用主视角数据（相机/partialTick 一致）。
	 * 仅嵌入点引擎生效（其他后端 no-op）。
	 */
	public static void renderShadow(ShadowRenderingPhase phase) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		LevelRenderer levelRenderer = mc.levelRenderer;

		if (level == null || !(levelRenderer instanceof LevelRendererDuck duck)) {
			return;
		}

		RenderContextImpl ctx = duck.flywheel$getRenderContext();

		if (ctx == null) {
			return;
		}

		VisualizationManagerImpl manager = VisualizationManagerImpl.get(level);

		if (manager == null) {
			return;
		}

		if (manager.getEngineImpl() instanceof IrisEmbeddingEngine embeddingEngine) {
			ShadowRenderContext shadowCtx = ShadowRenderContext.create(levelRenderer, level, ctx.buffers(),
					ShadowRenderer.MODELVIEW, ShadowRenderer.PROJECTION, ctx.camera(), ctx.partialTick(), phase);

			embeddingEngine.renderShadow(shadowCtx);
		}
	}
}
