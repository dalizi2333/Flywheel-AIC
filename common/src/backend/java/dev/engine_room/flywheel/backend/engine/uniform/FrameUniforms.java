package dev.engine_room.flywheel.backend.engine.uniform;

import org.joml.Math;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector3f;

import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.buffers.Std140SizeCalculator;

import dev.engine_room.flywheel.api.backend.RenderContext;
import dev.engine_room.flywheel.api.visualization.VisualizationManager;
import dev.engine_room.flywheel.backend.engine.indirect.DepthPyramid;
import dev.engine_room.flywheel.backend.mixin.LevelRendererAccessor;
import net.minecraft.util.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class FrameUniforms extends UniformWriter {
	private static final int SIZE = new Std140SizeCalculator()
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
		Std140Builder b = BUFFER.builder();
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
		writeFrustumPlanes(b);

		b = writeCullData(b);

		b = writeMatrices(b);

		b = writeRenderOrigin(b, renderOrigin);

		b = writeCamera(b);

		var window = Minecraft.getInstance()
				.getWindow();
		b = writeVec2(b, window.getWidth(), window.getHeight());
		b = writeFloat(b, (float) window.getWidth() / (float) window.getHeight());
		// default line width: net.minecraft.client.renderer.RenderStateShard.LineStateShard
		b = writeFloat(b, Math.max(2.5F, (float) window.getWidth() / 1920.0F * 2.5F));
		b = writeFloat(b, Minecraft.getInstance().gameRenderer.getGameRenderState().levelRenderState.cameraRenderState.depthFar);

		b = writeTime(b, context);

		b = writeCameraIn(b, camera);

		b = writeInt(b, debugMode);

		// OIT noise factor
		b = writeFloat(b, 0.07f);

		firstWrite = false;
		BUFFER.markDirty();
	}

	private static Std140Builder writeRenderOrigin(Std140Builder b, Vec3i renderOrigin) {
		return writeIVec3(b, renderOrigin.getX(), renderOrigin.getY(), renderOrigin.getZ());
	}

	private static void setPrev() {
		VIEW_PREV.set(VIEW);
		PROJECTION_PREV.set(PROJECTION);
		VIEW_PROJECTION_PREV.set(VIEW_PROJECTION);
		CAMERA_POS_PREV.set(CAMERA_POS);
		CAMERA_LOOK_PREV.set(CAMERA_LOOK);
		CAMERA_ROT_PREV.set(CAMERA_ROT);
	}

	private static Std140Builder writeMatrices(Std140Builder b) {
		b = writeMat4(b, VIEW);
		b = writeMat4(b, VIEW.invert(VIEW_INVERSE));
		b = writeMat4(b, VIEW_PREV);
		b = writeMat4(b, PROJECTION);
		b = writeMat4(b, PROJECTION.invert(PROJECTION_INVERSE));
		b = writeMat4(b, PROJECTION_PREV);
		b = writeMat4(b, VIEW_PROJECTION);
		b = writeMat4(b, VIEW_PROJECTION.invert(VIEW_PROJECTION_INVERSE));
		b = writeMat4(b, VIEW_PROJECTION_PREV);
		return b;
	}

	private static Std140Builder writeCamera(Std140Builder b) {
		b = writeVec3(b, CAMERA_POS.x, CAMERA_POS.y, CAMERA_POS.z);
		b = writeVec3(b, CAMERA_POS_PREV.x, CAMERA_POS_PREV.y, CAMERA_POS_PREV.z);
		b = writeVec3(b, CAMERA_LOOK.x, CAMERA_LOOK.y, CAMERA_LOOK.z);
		b = writeVec3(b, CAMERA_LOOK_PREV.x, CAMERA_LOOK_PREV.y, CAMERA_LOOK_PREV.z);
		b = writeVec2(b, CAMERA_ROT.x, CAMERA_ROT.y);
		b = writeVec2(b, CAMERA_ROT_PREV.x, CAMERA_ROT_PREV.y);
		return b;
	}

	private static Std140Builder writeTime(Std140Builder b, RenderContext context) {
		int ticks = ((LevelRendererAccessor) context.renderer()).flywheel$getTicks();
		float partialTick = context.partialTick();
		float renderTicks = ticks + partialTick;
		float renderSeconds = renderTicks / 20f;
		float systemSeconds = Util.getMillis() / 1000f;
		int systemMillis = (int) (Util.getMillis() % Integer.MAX_VALUE);

		b = writeInt(b, ticks);
		b = writeFloat(b, partialTick);
		b = writeFloat(b, renderTicks);
		b = writeFloat(b, renderSeconds);
		b = writeFloat(b, systemSeconds);
		b = writeInt(b, systemMillis);
		return b;
	}

	private static Std140Builder writeCameraIn(Std140Builder b, Camera camera) {
		if (!camera.isInitialized()) {
			b = writeInt(b, 0);
			b = writeInt(b, 0);
			return b;
		}

		Level level = Minecraft.getInstance().level;
		BlockPos blockPos = camera.blockPosition();
		Vec3 cameraPos = camera.position();
		return writeInFluidAndBlock(b, level, blockPos, cameraPos);
	}

	private static Std140Builder writeCullData(Std140Builder b) {
		var mc = Minecraft.getInstance();
		var mainRenderTarget = mc.getMainRenderTarget();

		int pyramidWidth = DepthPyramid.mip0Size(mainRenderTarget.width);
		int pyramidHeight = DepthPyramid.mip0Size(mainRenderTarget.height);
		int pyramidDepth = DepthPyramid.getImageMipLevels(pyramidWidth, pyramidHeight);

		b = writeFloat(b, Camera.PROJECTION_Z_NEAR); // zNear
		b = writeFloat(b, mc.gameRenderer.getGameRenderState().levelRenderState.cameraRenderState.depthFar); // zFar
		b = writeFloat(b, PROJECTION.m00()); // P00
		b = writeFloat(b, PROJECTION.m11()); // P11
		b = writeFloat(b, pyramidWidth); // pyramidWidth
		b = writeFloat(b, pyramidHeight); // pyramidHeight
		b = writeInt(b, pyramidDepth - 1); // pyramidLevels
		b = writeInt(b, 0); // useMin

		return b;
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

	private static void writeFrustumPlanes(Std140Builder b) {
		for (float f : FRUSTUM_PLANES) {
			b.putFloat(f);
		}
	}

	public static boolean debugOn() {
		return debugMode != DebugMode.OFF.ordinal();
	}
}