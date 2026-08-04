package dev.engine_room.flywheel.impl.mixin;

import java.util.Iterator;
import java.util.SortedSet;

import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import com.mojang.blaze3d.vertex.PoseStack;

import dev.engine_room.flywheel.api.visualization.VisualizationManager;
import dev.engine_room.flywheel.backend.engine.uniform.FogUniforms;
import dev.engine_room.flywheel.impl.FlwImplXplat;
import dev.engine_room.flywheel.impl.LevelRendererDuck;
import dev.engine_room.flywheel.impl.ProjectionMatrixCapture;
import dev.engine_room.flywheel.impl.event.RenderContextImpl;
import dev.engine_room.flywheel.lib.visualization.VisualizationHelper;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderBuffers;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.server.level.BlockDestructionProgress;
import net.minecraft.world.entity.Entity;

@Mixin(value = LevelRenderer.class, priority = 1001) // Higher priority to go after Sodium
abstract class LevelRendererMixin implements LevelRendererDuck {
	@Shadow
	@Nullable
	private ClientLevel level;

	@Shadow
	@Final
	private RenderBuffers renderBuffers;

	@Shadow
	@Final
	private Long2ObjectMap<SortedSet<BlockDestructionProgress>> destructionProgress;

	@Unique
	@Nullable
	private RenderContextImpl flywheel$renderContext;

	// 26.1.2: renderLevel 签名重构（LightTexture 参数删除，新增 resourceAllocator/cameraState/terrainFog 等），注入点改为 HEAD
	@Inject(method = "renderLevel", at = @At("HEAD"))
	private void flywheel$beginRender(GraphicsResourceAllocator resourceAllocator, DeltaTracker deltaTracker, boolean renderOutline, CameraRenderState cameraState, Matrix4fc modelViewMatrix, GpuBufferSlice terrainFog, Vector4f fogColor, boolean shouldRenderSky, ChunkSectionsToRender chunkSectionsToRender, CallbackInfo ci) {
		// 26.1.2: fog 在 framegraph 区块 pass 内才 setShaderFog，引擎渲染（HEAD）时拿不到——
		// 直接用 renderLevel 签名自带的 terrainFog 参数作为本帧雾效数据源（OIT 裸 GL 段经 FogUniforms 绑定）
		FogUniforms.setFog(terrainFog);

		// 26.1.2: cameraState.projectionMatrix 不含视角摇晃/传送门/晕眩（这些被乘进
		// GameRenderer.renderLevel 局部投影，见 ProjectionMatrixCapture），优先用捕获的最终投影
		Matrix4f projectionMatrix = ProjectionMatrixCapture.get();
		if (projectionMatrix == null) {
			projectionMatrix = cameraState.projectionMatrix;
		}

		flywheel$renderContext = RenderContextImpl.create((LevelRenderer) (Object) this, level, renderBuffers, modelViewMatrix, projectionMatrix, Minecraft.getInstance().gameRenderer.getMainCamera(), deltaTracker.getGameTimeDeltaPartialTick(false));

		VisualizationManager manager = VisualizationManager.get(level);
		if (manager != null) {
			manager.renderDispatcher().onStartLevelRender(flywheel$renderContext);
		}
	}

	@Inject(method = "renderLevel", at = @At("RETURN"))
	private void flywheel$endRender(CallbackInfo ci) {
		flywheel$renderContext = null;
	}

	@Inject(method = "allChanged", at = @At("RETURN"))
	private void flywheel$reload(CallbackInfo ci) {
		if (level != null) {
			FlwImplXplat.INSTANCE.dispatchReloadLevelRendererEvent(level);
		}
	}

	// 26.1.2: renderEntity 已重构为 extractVisibleEntities + submitEntities 两段。
	// 实体跳过渲染只能在 extract 阶段拦截（submit 阶段只有 EntityRenderState，无 Entity 回指）：
	// 被跳过的实体不产生 EntityRenderState → 不提交任何渲染节点（模型/影子/名牌/火焰全不画），
	// 与 1.21.1 cancel renderEntity 语义等价。require=0 保底，注入失败不阻断启动。
	@ModifyExpressionValue(method = "extractVisibleEntities",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;entitiesForRendering()Ljava/lang/Iterable;"),
			require = 0)
	private Iterable<Entity> flywheel$filterSkippableEntities(Iterable<Entity> original) {
		return () -> {
			Iterator<Entity> it = original.iterator();
			return new Iterator<>() {
				private Entity next;

				@Override
				public boolean hasNext() {
					while (it.hasNext()) {
						Entity entity = it.next();
						if (!shouldSkipVanillaRender(entity)) {
							next = entity;
							return true;
						}
					}
					return false;
				}

				@Override
				public Entity next() {
					return next;
				}
			};
		};
	}

	private static boolean shouldSkipVanillaRender(Entity entity) {
		return VisualizationManager.supportsVisualization(entity.level()) && VisualizationHelper.skipVanillaRender(entity);
	}

	@Override
	public RenderContextImpl flywheel$getRenderContext() {
		return flywheel$renderContext;
	}

	@Override
	public Long2ObjectMap<SortedSet<BlockDestructionProgress>> flywheel$getDestructionProgress() {
		return destructionProgress;
	}
}
