package dev.engine_room.flywheel;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.MixinEnvironment;

import net.minecraft.client.Minecraft;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;

import dev.engine_room.flywheel.api.event.EndClientResourceReloadEvent;
import dev.engine_room.flywheel.impl.BackendManagerImpl;

@Mod("flywheel_testmod")
public class FlywheelTestModClient {
	public static final String NAME = "Flywheel Test Mod";
	private static final Logger LOGGER = LoggerFactory.getLogger(NAME);

	// Audit after Flywheel handles the initial resource reload.
	private boolean audited;

	public FlywheelTestModClient(IEventBus modEventBus) {
		LOGGER.info("Starting {} on Dist: {}", NAME, FMLEnvironment.getDist());

		modEventBus.addListener((EndClientResourceReloadEvent e) -> {
			if (audited) {
				return;
			}
			audited = true;

			e.error()
					.ifPresent(t -> LOGGER.warn("Resource reload failed, auditing anyway", t));

			// 事件在资源重载结束时发布，backend 已选定。
			LOGGER.info("Running mixin audit");
			MixinEnvironment.getCurrentEnvironment()
					.audit();

			LOGGER.info("Active backend: {}", BackendManagerImpl.getBackendString());

			LOGGER.info("Stopping client");
			Minecraft.getInstance()
					.stop();
		});
	}
}
