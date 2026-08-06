package dev.engine_room.flywheel.backend.engine.uniform;

import org.joml.Math;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector3f;

import com.mojang.blaze3d.buffers.Std140SizeCalculator;

import dev.engine_room.flywheel.api.backend.RenderContext;
import dev.engine_room.flywheel.api.visualization.VisualizationManager;
import dev.engine_room.flywheel.backend.engine.indirect.DepthPyramid;
import dev.engine_room.flywheel.backend.mixin.LevelRendererAccessor;
import net.minecraft.util.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class FrameUniforms extends UniformWriter {
	/**
	 * 布局与 {@code _FlwFrameUniforms} 块一致；public 供 {@link IrisShadowFrameUniforms}
	 * 复用（P2 shadow pass 写同布局缓冲，数据为阴影矩阵）。
	 */
	public static final int SIZE = new Std140SizeCalculator()
			.putFloat()
			.putFloat()
			.putFloat()
			.putFloat()
			.putFloat()
			.putFloat()
			.putFloat()
			.putFloat()
			.putFloat()
			.putFloat()
			.putFloat()
			.putFloat()
			.putFloat()
			.putFloat()
			.putFloat()
			.putFloat()
			.putFloat()
			.putFloat()
			.putFloat()
			.putFloat()
			.putFloat()
			.putFloat()
			.putFloat()
			.putFloat()
			.putFloat()
			.putFloat()
			.putFloat()
			.putFloat()
			.putFloat()
			.putFloat()
			.putInt()
			.putInt()
			.putMat4f()
			.putMat4f()
			.putMat4f()
			.putMat4f()
			.putMat4f()
			.putMat4f()
			.putMat4f()
			.putMat4f()
			.putMat4f()
			.putIVec3()
			.putVec3()
			.putVec3()
			.putVec3()
			.putVec3()
			.putVec2()
			.putVec2()
			.putVec2()
			.putFloat()
			.putFloat()
			.putFloat()
			.putInt()
			.putInt()
			.putFloat()
			.putFloat()
			.putFloat()
			.putFloat()
			.putIVec2()
			.putInt()
			.putFloat()
			.get();
	static final UniformBuffer BUFFER = new UniformBuffer(Uniforms.FRAME_INDEX, SIZE);

	private static final Matrix4f VIEW = new Matrix4f();
	private static final Matrix4f VIEW_INVERSE = new Matrix4f();
	private static final Matrix4f VIEW_PREV = new Matrix4f();
	private static final Matrix4f PROJECTION = new Matrix4f();
	private static final Matrix4f PROJECTION_INVERSE = new Matrix4f();
	private static final Matrix4f PROJECTION_PREV = new Matrix4f();
	private static final Matrix4f VIEW_PROJECTION = new Matrix4f();
	private static final Matrix4f VIEW_PROJECTION_INVERSE = new Matrix4f();
	private static final Matrix4f VIEW_PROJECTION_PREV = new Matrix4f();

	private static final Vector3f CAMERA_POS = new Vector3f();
	private static final Vector3f CAMERA_POS_PREV = new Vector3f();
	private static final Vector3f CAMERA_LOOK = new Vector3f();
	private static final Vector3f CAMERA_LOOK_PREV = new Vector3f();
	private static final Vector2f CAMERA_ROT = new Vector2f();
	private static final Vector2f CAMERA_ROT_PREV = new Vector2f();

	/** 已写入的裁剪平面（24 个 float），供 frustum 暂停调试时冻结复用。 */
	private static final float[] FRUSTUM_PLANES = new float[24];

	private static boolean firstWrite = true;

	private static int debugMode = DebugMode.OFF.ordinal();
	private static boolean frustumPaused = false;
	private static boolean frustumCapture = false;

	private FrameUniforms() {
	}

	public static void debugMode(DebugMode mode) {
		debugMode = mode.ordinal();
	}

	public static void captureFrustum() {
		frustumPaused = true;
		frustumCapture = true;
	}

	public static void unpauseFrustum() {
		frustumPaused = false;
	}

	public static void update(RenderContext context) {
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
		// 26.1.2: Camera.getLookVector 已删除，从 rotation() 四元数推导
		CAMERA_LOOK.set(camera.rotation().transform(0, 0, -1, new Vector3f()));
		CAMERA_ROT.set(camera.xRot(), camera.yRot());

		if (firstWrite) {
			setPrev();
		}

		if (firstWrite || !frustumPaused || frustumCapture) {
			computeFrustumPlanes(VIEW_PROJECTION);
			frustumCapture = false;
		}
		writeFrustumPlanes(c);

		writeCullData(c);

		writeMatrices(c);

		writeRenderOrigin(c, renderOrigin);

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

		c.putInt(debugMode);

		// OIT noise factor
		c.putFloat(0.07f);

		firstWrite = false;
		BUFFER.markDirty();
	}

	private static void writeRenderOrigin(UniformWriterCursor c, Vec3i renderOrigin) {
		c.putIVec3(renderOrigin.getX(), renderOrigin.getY(), renderOrigin.getZ());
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

	private static void writeTime(UniformWriterCursor c, RenderContext context) {
		int ticks = ((LevelRendererAccessor) context.renderer()).flywheel$getTicks();
		float partialTick = context.partialTick();
		float renderTicks = ticks + partialTick;
		float renderSeconds = renderTicks / 20f;
		float systemSeconds = Util.getMillis() / 1000f;
		int systemMillis = (int) (Util.getMillis() % Integer.MAX_VALUE);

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

		Level level = Minecraft.getInstance().level;
		BlockPos blockPos = camera.blockPosition();
		Vec3 cameraPos = camera.position();
		c.putInFluidAndBlock(level, blockPos, cameraPos);
	}

	private static void writeCullData(UniformWriterCursor c) {
		var mc = Minecraft.getInstance();
		var mainRenderTarget = mc.getMainRenderTarget();

		int pyramidWidth = DepthPyramid.mip0Size(mainRenderTarget.width);
		int pyramidHeight = DepthPyramid.mip0Size(mainRenderTarget.height);
		int pyramidDepth = DepthPyramid.getImageMipLevels(pyramidWidth, pyramidHeight);

		c.putFloat(Camera.PROJECTION_Z_NEAR); // zNear
		c.putFloat(mc.gameRenderer.getGameRenderState().levelRenderState.cameraRenderState.depthFar); // zFar
		c.putFloat(PROJECTION.m00()); // P00
		c.putFloat(PROJECTION.m11()); // P11
		c.putFloat(pyramidWidth); // pyramidWidth
		c.putFloat(pyramidHeight); // pyramidHeight
		c.putInt(pyramidDepth - 1); // pyramidLevels
		c.putInt(0); // useMin
	}

	/**
	 * 计算 24 个裁剪平面（对应 {@link #FRUSTUM_PLANES}），供写入或暂停冻结复用。
	 * 使用对球-视锥相交的指令级友好格式。
	 * {@code vec4(nxX, pxX, nyX, pyX)} … {@code vec2(nzW, pzW)}，共 96 字节。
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

	public static boolean debugOn() {
		return debugMode != DebugMode.OFF.ordinal();
	}
}