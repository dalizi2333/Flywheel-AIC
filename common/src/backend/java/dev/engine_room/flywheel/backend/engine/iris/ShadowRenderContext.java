package dev.engine_room.flywheel.backend.engine.iris;

import org.joml.Matrix4f;
import org.joml.Matrix4fc;

import dev.engine_room.flywheel.api.backend.RenderContext;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderBuffers;

/**
 * PLAN_IRIS_EMBEDDING.md P2：shadow pass 渲染上下文。
 * <p>
 * 与主视角 {@code RenderContextImpl} 的差异：modelView/projection 是 Iris
 * {@code ShadowRenderer} 的正交阴影相机矩阵（非玩家视角）——IrisShadowFrameUniforms
 * 与嵌入点程序（ftransform → flw_viewProjection）依赖它。camera 仍是玩家相机
 * （阴影相机无 Camera 实体，相机位置/朝向用于 fog/流体判定）。
 */
public record ShadowRenderContext(LevelRenderer renderer, ClientLevel level, RenderBuffers buffers,
								  Matrix4fc modelView, Matrix4fc projection, Matrix4fc viewProjection,
								  Camera camera, float partialTick,
								  ShadowRenderingPhase phase) implements RenderContext {
	public static ShadowRenderContext create(LevelRenderer renderer, ClientLevel level, RenderBuffers buffers,
											 Matrix4fc modelView, Matrix4f projection,
											 Camera camera, float partialTick,
											 ShadowRenderingPhase phase) {
		Matrix4f viewProjection = new Matrix4f(projection);
		viewProjection.mul(modelView);

		return new ShadowRenderContext(renderer, level, buffers, modelView, projection, viewProjection, camera, partialTick, phase);
	}
}
