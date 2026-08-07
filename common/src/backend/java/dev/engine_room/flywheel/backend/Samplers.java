package dev.engine_room.flywheel.backend;

import dev.engine_room.flywheel.backend.gl.GlTextureUnit;

public class Samplers {
	public static final GlTextureUnit DIFFUSE = GlTextureUnit.T0;
	public static final GlTextureUnit OVERLAY = GlTextureUnit.T1;
	public static final GlTextureUnit LIGHT = GlTextureUnit.T2;
	public static final GlTextureUnit CRUMBLING = GlTextureUnit.T3;
	public static final GlTextureUnit INSTANCE_BUFFER = GlTextureUnit.T4;
	public static final GlTextureUnit LIGHT_LUT = GlTextureUnit.T5;
	public static final GlTextureUnit LIGHT_SECTIONS = GlTextureUnit.T6;

	public static final GlTextureUnit DEPTH_RANGE = GlTextureUnit.T7;
	// 4×2D 系数纹理（替代 2D_ARRAY：RenderPass 采样要求——createRenderPass 拒绝 depthOrLayers>1 附件 + MC 采样器绑定硬编码 GL_TEXTURE_2D）
	public static final GlTextureUnit COEFFICIENTS0 = GlTextureUnit.T8;
	public static final GlTextureUnit COEFFICIENTS1 = GlTextureUnit.T9;
	public static final GlTextureUnit COEFFICIENTS2 = GlTextureUnit.T10;
	public static final GlTextureUnit COEFFICIENTS3 = GlTextureUnit.T11;
	// 原 T9 被系数占用，噪声后移
	public static final GlTextureUnit NOISE = GlTextureUnit.T12;

	/**
	 * P3：系数秩采样器单元（T8 起，Bliss 双秩用 T8/T9）。
	 */
	public static GlTextureUnit getCoefficient(int idx) {
		return GlTextureUnit.fromGlEnum(COEFFICIENTS0.glEnum + idx);
	}
}
