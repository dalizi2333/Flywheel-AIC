package dev.engine_room.flywheel.impl;

import java.util.ArrayList;

import dev.engine_room.flywheel.api.backend.Backend;
import dev.engine_room.flywheel.impl.visualization.VisualizationManagerImpl;
import dev.engine_room.flywheel.lib.backend.SimpleBackend;
import dev.engine_room.flywheel.lib.util.ResourceUtil;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.Identifier;

public final class BackendManagerImpl {
	public static final Backend OFF_BACKEND = SimpleBackend.builder()
			.engineFactory(level -> {
				throw new UnsupportedOperationException("Cannot create engine when backend is off.");
			})
			.supported(() -> true)
			.register(ResourceUtil.rl("off"));

	private static Backend backend = OFF_BACKEND;

	/** R8: flywheel:indirect 别名告警只打一次。 */
	private static boolean indirectAliasWarned = false;

	private BackendManagerImpl() {
	}

	public static Backend currentBackend() {
		return backend;
	}

	public static boolean isBackendOn() {
		return backend != OFF_BACKEND;
	}

	// Don't store this statically because backends can theoretically change their priorities at runtime.
	private static ArrayList<Backend> backendsByPriority() {
		var backends = new ArrayList<>(Backend.REGISTRY.getAll());

		// Sort with keys backwards so that the highest priority is first.
		backends.sort((a, b) -> Integer.compare(b.priority(), a.priority()));
		return backends;
	}

	public static Backend defaultBackend() {
		var backendsByPriority = backendsByPriority();
		if (backendsByPriority.isEmpty()) {
			// This probably shouldn't happen, but fail gracefully.
			FlwImpl.LOGGER.warn("No backends registered, defaulting to 'flywheel:off'");
			return OFF_BACKEND;
		}

		return backendsByPriority.get(0);
	}

	private static void chooseBackend() {
		var preferred = FlwConfig.INSTANCE.backend();
		if (preferred.isSupported()) {
			backend = preferred;
			warnIfIndirectAlias(preferred);
			return;
		}

		var backendsByPriority = backendsByPriority();

		var startIndex = backendsByPriority.indexOf(preferred) + 1;

		// For safety in case we don't find anything
		backend = OFF_BACKEND;
		for (int i = startIndex; i < backendsByPriority.size(); i++) {
			var candidate = backendsByPriority.get(i);
			if (candidate.isSupported()) {
				backend = candidate;
				break;
			}
		}

		FlwImpl.LOGGER.warn("Flywheel backend fell back from '{}' to '{}'", Backend.REGISTRY.getIdOrThrow(preferred), Backend.REGISTRY.getIdOrThrow(backend));
	}

	public static String getBackendString() {
		Identifier backendId = Backend.REGISTRY.getId(backend);
		if (backendId == null) {
			return "[unregistered]";
		}
		return backendId.toString();
	}

	/**
	 * R8: {@code flywheel:indirect} 已移除，现是 {@code flywheel:instancing} 的等价别名（C5 决策）；
	 * 显式配置 indirect 时一次性告警，避免排障时误判后端行为。
	 */
	private static void warnIfIndirectAlias(Backend chosen) {
		if (!indirectAliasWarned && ResourceUtil.rl("indirect")
				.equals(Backend.REGISTRY.getId(chosen))) {
			indirectAliasWarned = true;
			FlwImpl.LOGGER.warn("'flywheel:indirect' 后端已移除，当前等价于 'flywheel:instancing'（见 MIGRATION_26.1.2.md INDIRECT 决策注记）");
		}
	}

	public static void init() {
	}

	public static void onEndClientResourceReload(boolean didError) {
		if (didError) {
			return;
		}

		chooseBackend();
		VisualizationManagerImpl.resetAll();
	}

	/**
	 * 26.1.2 黑屏修复：程序按需重建完成后调用（渲染帧内），
	 * 若此前因程序未加载而回退到 off，则重新选择 backend。
	 */
	public static void onProgramsReady() {
		if (backend == OFF_BACKEND) {
			chooseBackend();
		}
	}

	public static void onReloadLevelRenderer(ClientLevel level) {
		chooseBackend();
		VisualizationManagerImpl.reset(level);
	}
}
