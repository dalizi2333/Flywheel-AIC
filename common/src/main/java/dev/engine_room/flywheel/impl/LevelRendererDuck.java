package dev.engine_room.flywheel.impl;

import java.util.SortedSet;

import org.jetbrains.annotations.Nullable;

import dev.engine_room.flywheel.impl.event.RenderContextImpl;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import net.minecraft.server.level.BlockDestructionProgress;

/**
 * 26.1.2: LevelRenderer 内部状态访问口（供 NeoForge 事件监听取用）。
 * renderLevel HEAD 创建的渲染上下文与破坏进度 map 经此 duck 暴露给
 * RenderLevelStageEvent.AfterOpaqueFeatures 监听，重挂 afterEntities/beforeCrumbling 生命周期。
 * 注：不能放 impl.mixin 包（Mixin 定义包禁止被外部直接引用），由 LevelRendererMixin 实现。
 */
public interface LevelRendererDuck {
	@Nullable
	RenderContextImpl flywheel$getRenderContext();

	Long2ObjectMap<SortedSet<BlockDestructionProgress>> flywheel$getDestructionProgress();
}
