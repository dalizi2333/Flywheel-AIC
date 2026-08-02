package dev.engine_room.flywheel.backend.compile;

import dev.engine_room.flywheel.backend.NoiseTextures;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;

public final class FlwProgramsReloader implements ResourceManagerReloadListener {
	public static final FlwProgramsReloader INSTANCE = new FlwProgramsReloader();

	private FlwProgramsReloader() {
	}

	@Override
	public void onResourceManagerReload(ResourceManager manager) {
		// 26.1.2 黑屏修复：只标记，不在重载 apply 阶段执行程序重建/纹理重建
		// （与 MC 同期资源加载存在 GL 状态竞态，概率性黑屏）。
		FlwPrograms.markForReload();
		NoiseTextures.reload(manager);
	}
}
