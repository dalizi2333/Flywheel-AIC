package dev.engine_room.flywheel.impl;

import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

/**
 * 26.1.2: 缓存 {@code GameRenderer.renderLevel} 计算完成的最终投影矩阵
 * （含视角摇晃/传送门/晕眩等后处理，26.1.2 起不再随 renderLevel 参数传递）。
 * 渲染线程内每帧更新；主菜单等未渲染世界的帧为 null，调用方回退原始投影。
 */
public final class ProjectionMatrixCapture {
	private static volatile @Nullable Matrix4f projectionMatrix;

	private ProjectionMatrixCapture() {
	}

	public static void set(Matrix4f matrix) {
		projectionMatrix = matrix;
	}

	@Nullable
	public static Matrix4f get() {
		return projectionMatrix;
	}
}
