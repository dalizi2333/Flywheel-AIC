package dev.engine_room.flywheel.backend.engine.iris;

import dev.engine_room.flywheel.api.backend.RenderContext;
import dev.engine_room.flywheel.backend.FlwBackend;
import dev.engine_room.flywheel.backend.engine.EngineImpl;
import dev.engine_room.flywheel.backend.gl.GlStateTracker;
import net.minecraft.world.level.LevelAccessor;

/**
 * PLAN_IRIS_EMBEDDING.md S6：嵌入点引擎（extends {@link EngineImpl}）。
 * <p>
 * solid 渲染复用 EngineImpl 的 afterEntities 入口（super.render）；半透明经
 * {@link #renderTranslucent(RenderContext)}（RenderLevelStageEvent.AfterTranslucentFeatures
 * 时机，FlywheelNeoForge 事件监听 → IrisEmbedCompat 转发）。
 */
public class IrisEmbeddingEngine extends EngineImpl {
	private final IrisInstancedDrawManager drawManager;

	public IrisEmbeddingEngine(LevelAccessor level, IrisInstancedDrawManager drawManager, int maxOriginDistance) {
		super(level, drawManager, maxOriginDistance);
		this.drawManager = drawManager;
	}

	/**
	 * 半透明提交（translucent 地形之前；solid 数据已在 afterEntities 上传）。
	 */
	public void renderTranslucent(RenderContext context) {
		try (var state = GlStateTracker.getRestoreState()) {
			drawManager.renderTranslucent();
		} catch (Exception e) {
			FlwBackend.LOGGER.error("Falling back", e);
			// EngineImpl.triggerFallback 是 private，经 DrawManager 同款回退
			drawManager.triggerFallback();
		}
	}

	/**
	 * Iris 渲染管线销毁（切 pack/关 shader）→ 清 framebuffer 与程序缓存。
	 */
	public void onIrisPipelineDestroy() {
		drawManager.onIrisPipelineDestroy();
	}
}
