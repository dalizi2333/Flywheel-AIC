package dev.engine_room.flywheel;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.MixinEnvironment;

import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;

import dev.engine_room.flywheel.impl.BackendManagerImpl;

@Mod("flywheel_testmod")
public class FlywheelTestModClient {
	public static final String NAME = "Flywheel Test Mod";
	private static final Logger LOGGER = LoggerFactory.getLogger(NAME);

	// 26.1.2: 资源加载失败恢复路径（ShaderManager 编译失败 → triggerResourcePackRecovery）
	// 会绕过 onResourceLoadFinished → gameLoadFinished 永为 false → ClientTickEvent.Post
	// 永不发布（fireClientTickPost 有 gameLoadFinished 守卫），审计永不触发、runTest 挂起。
	// 故审计触发点改为渲染帧延迟触发：mixin 注入在类加载阶段即完成，审计与加载链解耦。
	// 2s 足够覆盖首帧后的稳定期；audit 本身耗时（冷加载目标类）是黑屏期的主要成分。
	private static final long AUDIT_DELAY_MS = 2000;
	private boolean audited;
	private long firstFrameMs = -1;

	public FlywheelTestModClient() {
		LOGGER.info("Starting {} on Dist: {}", NAME, FMLEnvironment.getDist());

		NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (RenderFrameEvent.Post e) -> {
			if (audited) {
				return;
			}
			if (firstFrameMs == -1) {
				firstFrameMs = Util.getMillis();
				return;
			}
			if (Util.getMillis() - firstFrameMs < AUDIT_DELAY_MS) {
				return;
			}
			audited = true;

			LOGGER.info("Running mixin audit");
			MixinEnvironment.getCurrentEnvironment()
					.audit();

			// 首个渲染帧后的延迟窗口内资源重载已结束，backend 已选定。
			LOGGER.info("Active backend: {}", BackendManagerImpl.getBackendString());

			LOGGER.info("Stopping client");
			Minecraft.getInstance()
					.stop();
		});
	}
}
