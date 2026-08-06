package dev.engine_room.flywheel.backend.engine.uniform;

import org.joml.Math;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector3f;

import com.mojang.blaze3d.buffers.Std140SizeCalculator;

import dev.engine_room.flywheel.api.visualization.VisualizationManager;
import dev.engine_room.flywheel.backend.engine.iris.ShadowRenderContext;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Vec3i;
import net.minecraft.world.phys.Vec3;

/**
 * PLAN_IRIS_EMBEDDING.md P2：shadow pass 的帧级 uniform（阴影矩阵版）。
 * <p>
 * 布局与 {@link FrameUniforms} 完全一致（同 {@code _FlwFrameUniforms} 块），数据为
 * Iris shadow pass 的 modelView/projection（Iris {@code ShadowRenderer} 的正交阴影
 * 相机）——嵌入点程序在 shadow pass 中经 {@code ftransform()}（→ flw_viewProjection）
 * 消费，必须使用阴影矩阵否则投影错位。frustum planes 用阴影 viewProjection 计算
 * （当前嵌入点着色器无 cull 消费点，写入仅为布局完整性；后续引入视锥剔除时天然正确）。
 * <p>
 * shadow pass 渲染时绑槽 0（覆盖主视角 FrameUniforms），主 pass 的
 * {@link Uniforms#bindAll()} 会重新绑定主视角 buffer，无需手动恢复。
 */
public final class IrisShadowFrameUniforms {
	/**
	 * 复用 {@link FrameUniforms} 的布局尺寸（单一事实源，防两份布局漂移）。
	 */
	public static final UniformBuffer BUFFER = new UniformBuffer(Uniforms.FRAME_INDEX, FrameUniforms.SIZE);

	private static final Matrix4f VIEW = new Matrix4f();
	private static final Matrix4f VIEW_INVERSE = new Matrix4f();
	private static final Matrix4f VIEW_PREV = new Matrix4f();
	private static final Matrix4f PROJECTION = new Matrix4f();
	private static final Matrix4f PROJECTION_INVERSE = new Matrix4f();
	private static final Matrix4f PROJECTION_PREV = new Matrix4f();
	private static final Matrix4f VIEW_PROJECTION = new Matrix4f();
	private static final Matrix4f VIEW_PROJECTION_INVERSE = new Matrix4f();
	private static final Matrix4f VIEW_PROJECTION_PREV = new Matrix4f();

	private static final Matrix3f NORMAL = new Matrix3f();

	private static final Vector3f CAMERA_POS = new Vector3f();
	private static final Vector3f CAMERA_POS_PREV = new Vector3f();
	private static final Vector3f CAMERA_LOOK = new Vector3f();
	private static final Vector3f CAMERA_LOOK_PREV = new Vector3f();
	private static final Vector2f CAMERA_ROT = new Vector2f();
	private static final Vector2f CAMERA_ROT_PREV = new Vector2f();

	/** 已写入的裁剪平面（24 个 float），暂停冻结时复用。 */
	private static final float[] FRUSTUM_PLANES = new float[24];

	private static boolean firstWrite = true;

	private IrisShadowFrameUniforms() {
	}

	public static void update(ShadowRenderContext context) {
		UniformWriterCursor c = UniformWriter.cursor(BUFFER);
		setPrev();

		Vec3i renderOrigin = VisualizationManager.getOrThrow(context.level())
				.renderOrigin();
		var camera = context.camera();
		Vec3 cameraPos = camera.position();
		var camX = (float) (cameraPos.x - renderOrigin.getX());
		var camY = (float) (cameraPos.y - renderOrigin.getY());
		var camZ = (float) (cameraPos.z - renderOrigin.getZ());

		VIEW.set(context.modelView());
		VIEW.translate(-camX, -camY, -camZ);
		PROJECTION.set(context.projection());
		VIEW_PROJECTION.set(context.viewProjection());
		VIEW_PROJECTION.translate(-camX, -camY, -camZ);

		CAMERA_POS.set(camX, camY, camZ);
		CAMERA_LOOK.set(camera.rotation().transform(0, 0, -1, new Vector3f()));
		CAMERA_ROT.set(camera.xRot(), camera.yRot());

		if (firstWrite) {
			setPrev();
		}

		computeFrustumPlanes(VIEW_PROJECTION);
		writeFrustumPlanes(c);

		writeCullData(c);

		writeMatrices(c);

		c.putIVec3(renderOrigin.getX(), renderOrigin.getY(), renderOrigin.getZ());

		writeCamera(c);

		var window = Minecraft.getInstance()
				.getWindow();
		c.putVec2(window.getWidth(), window.getHeight());
		c.putFloat((float) window.getWidth() / (float) window.getHeight());
		// default line width: net.minecraft.client.renderer.RenderStateShard.LineStateShard
		c.putFloat(Math.max(2.5F, (float) window.getWidth() / 1920.0F * 2.5F));
		c.putFloat(Minecraft.getInstance().gameRenderer.getGameRenderState().levelRenderState.cameraRenderState.depthFar);

		writeTime(c, context);

		writeCameraIn(c, camera);

		c.putInt(DebugMode.OFF.ordinal());

		// OIT noise factor
		c.putFloat(0.07f);

		firstWrite = false;
		BUFFER.markDirty();
	}

	private static void setPrev() {
		VIEW_PREV.set(VIEW);
		PROJECTION_PREV.set(PROJECTION);
		VIEW_PROJECTION_PREV.set(VIEW_PROJECTION);
		CAMERA_POS_PREV.set(CAMERA_POS);
		CAMERA_LOOK_PREV.set(CAMERA_LOOK);
		CAMERA_ROT_PREV.set(CAMERA_ROT);
	}

	private static void writeMatrices(UniformWriterCursor c) {
		c.putMat4(VIEW);
		c.putMat4(VIEW.invert(VIEW_INVERSE));
		c.putMat4(VIEW_PREV);
		c.putMat4(PROJECTION);
		c.putMat4(PROJECTION.invert(PROJECTION_INVERSE));
		c.putMat4(PROJECTION_PREV);
		c.putMat4(VIEW_PROJECTION);
		c.putMat4(VIEW_PROJECTION.invert(VIEW_PROJECTION_INVERSE));
		c.putMat4(VIEW_PROJECTION_PREV);
	}

	private static void writeCamera(UniformWriterCursor c) {
		c.putVec3(CAMERA_POS.x, CAMERA_POS.y, CAMERA_POS.z);
		c.putVec3(CAMERA_POS_PREV.x, CAMERA_POS_PREV.y, CAMERA_POS_PREV.z);
		c.putVec3(CAMERA_LOOK.x, CAMERA_LOOK.y, CAMERA_LOOK.z);
		c.putVec3(CAMERA_LOOK_PREV.x, CAMERA_LOOK_PREV.y, CAMERA_LOOK_PREV.z);
		c.putVec2(CAMERA_ROT.x, CAMERA_ROT.y);
		c.putVec2(CAMERA_ROT_PREV.x, CAMERA_ROT_PREV.y);
	}

	private static void writeTime(UniformWriterCursor c, ShadowRenderContext context) {
		int ticks = ((dev.engine_room.flywheel.backend.mixin.LevelRendererAccessor) context.renderer()).flywheel$getTicks();
		float partialTick = context.partialTick();
		float renderTicks = ticks + partialTick;
		float renderSeconds = renderTicks / 20f;
		float systemSeconds = net.minecraft.util.Util.getMillis() / 1000f;
		int systemMillis = (int) (net.minecraft.util.Util.getMillis() % Integer.MAX_VALUE);

		c.putInt(ticks);
		c.putFloat(partialTick);
		c.putFloat(renderTicks);
		c.putFloat(renderSeconds);
		c.putFloat(systemSeconds);
		c.putInt(systemMillis);
	}

	private static void writeCameraIn(UniformWriterCursor c, Camera camera) {
		if (!camera.isInitialized()) {
			c.putInt(0);
			c.putInt(0);
			return;
		}

		var level = Minecraft.getInstance().level;
		c.putInFluidAndBlock(level, camera.blockPosition(), camera.position());
	}

	private static void writeCullData(UniformWriterCursor c) {
		var mc = Minecraft.getInstance();
		var mainRenderTarget = mc.getMainRenderTarget();

		int pyramidWidth = dev.engine_room.flywheel.backend.engine.indirect.DepthPyramid.mip0Size(mainRenderTarget.width);
		int pyramidHeight = dev.engine_room.flywheel.backend.engine.indirect.DepthPyramid.mip0Size(mainRenderTarget.height);
		int pyramidDepth = dev.engine_room.flywheel.backend.engine.indirect.DepthPyramid.getImageMipLevels(pyramidWidth, pyramidHeight);

		c.putFloat(Camera.PROJECTION_Z_NEAR); // zNear
		c.putFloat(mc.gameRenderer.getGameRenderState().levelRenderState.cameraRenderState.depthFar); // zFar
		c.putFloat(PROJECTION.m00()); // P00（阴影投影）
		c.putFloat(PROJECTION.m11()); // P11（阴影投影）
		c.putFloat(pyramidWidth); // pyramidWidth
		c.putFloat(pyramidHeight); // pyramidHeight
		c.putInt(pyramidDepth - 1); // pyramidLevels
		c.putInt(0); // useMin
	}

	/**
	 * 计算 24 个裁剪平面（布局同 {@link FrameUniforms}，格式见 frame.glsl），
	 * 数据来自阴影 viewProjection。
	 */
	private static void computeFrustumPlanes(Matrix4f m) {
		float nxX, nxY, nxZ, nxW;
		float pxX, pxY, pxZ, pxW;
		float nyX, nyY, nyZ, nyW;
		float pyX, pyY, pyZ, pyW;
		float nzX, nzY, nzZ, nzW;
		float pzX, pzY, pzZ, pzW;

		float invl;
		nxX = m.m03() + m.m00();
		nxY = m.m13() + m.m10();
		nxZ = m.m23() + m.m20();
		nxW = m.m33() + m.m30();
		invl = Math.invsqrt(nxX * nxX + nxY * nxY + nxZ * nxZ);
		nxX *= invl;
		nxY *= invl;
		nxZ *= invl;
		nxW *= invl;

		pxX = m.m03() - m.m00();
		pxY = m.m13() - m.m10();
		pxZ = m.m23() - m.m20();
		pxW = m.m33() - m.m30();
		invl = Math.invsqrt(pxX * pxX + pxY * pxY + pxZ * pxZ);
		pxX *= invl;
		pxY *= invl;
		pxZ *= invl;
		pxW *= invl;

		nyX = m.m03() + m.m01();
		nyY = m.m13() + m.m11();
		nyZ = m.m23() + m.m21();
		nyW = m.m33() + m.m31();
		invl = Math.invsqrt(nyX * nyX + nyY * nyY + nyZ * nyZ);
		nyX *= invl;
		nyY *= invl;
		nyZ *= invl;
		nyW *= invl;

		pyX = m.m03() - m.m01();
		pyY = m.m13() - m.m11();
		pyZ = m.m23() - m.m21();
		pyW = m.m33() - m.m31();
		invl = Math.invsqrt(pyX * pyX + pyY * pyY + pyZ * pyZ);
		pyX *= invl;
		pyY *= invl;
		pyZ *= invl;
		pyW *= invl;

		nzX = m.m03() + m.m02();
		nzY = m.m13() + m.m12();
		nzZ = m.m23() + m.m22();
		nzW = m.m33() + m.m32();
		invl = Math.invsqrt(nzX * nzX + nzY * nzY + nzZ * nzZ);
		nzX *= invl;
		nzY *= invl;
		nzZ *= invl;
		nzW *= invl;

		pzX = m.m03() - m.m02();
		pzY = m.m13() - m.m12();
		pzZ = m.m23() - m.m22();
		pzW = m.m33() - m.m32();
		invl = Math.invsqrt(pzX * pzX + pzY * pzY + pzZ * pzZ);
		pzX *= invl;
		pzY *= invl;
		pzZ *= invl;
		pzW *= invl;

		FRUSTUM_PLANES[0] = nxX;
		FRUSTUM_PLANES[1] = pxX;
		FRUSTUM_PLANES[2] = nyX;
		FRUSTUM_PLANES[3] = pyX;
		FRUSTUM_PLANES[4] = nxY;
		FRUSTUM_PLANES[5] = pxY;
		FRUSTUM_PLANES[6] = nyY;
		FRUSTUM_PLANES[7] = pyY;
		FRUSTUM_PLANES[8] = nxZ;
		FRUSTUM_PLANES[9] = pxZ;
		FRUSTUM_PLANES[10] = nyZ;
		FRUSTUM_PLANES[11] = pyZ;
		FRUSTUM_PLANES[12] = nxW;
		FRUSTUM_PLANES[13] = pxW;
		FRUSTUM_PLANES[14] = nyW;
		FRUSTUM_PLANES[15] = pyW;
		FRUSTUM_PLANES[16] = nzX;
		FRUSTUM_PLANES[17] = pzX;
		FRUSTUM_PLANES[18] = nzY;
		FRUSTUM_PLANES[19] = pzY;
		FRUSTUM_PLANES[20] = nzZ;
		FRUSTUM_PLANES[21] = pzZ;
		FRUSTUM_PLANES[22] = nzW;
		FRUSTUM_PLANES[23] = pzW;
	}

	private static void writeFrustumPlanes(UniformWriterCursor c) {
		for (float f : FRUSTUM_PLANES) {
			c.putFloat(f);
		}
	}
}
