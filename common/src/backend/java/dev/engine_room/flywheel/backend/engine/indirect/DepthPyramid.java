package dev.engine_room.flywheel.backend.engine.indirect;

/**
 * 26.1.2 C5 + indirect 清理：原 indirect 后端的深度金字塔（compute cull 用）已随
 * IndirectDrawManager 移除。仅保留 FrameUniforms 等启用的静态尺寸工具方法。
 */
public final class DepthPyramid {
	private DepthPyramid() {
	}

	public static int mip0Size(int screenSize) {
		return Integer.highestOneBit(screenSize);
	}

	public static int getImageMipLevels(int width, int height) {
		int result = 1;

		while (width > 1 && height > 1) {
			result++;
			width >>= 1;
			height >>= 1;
		}

		return result;
	}
}