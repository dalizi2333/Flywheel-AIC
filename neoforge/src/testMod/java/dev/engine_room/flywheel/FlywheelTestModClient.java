package dev.engine_room.flywheel;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.MixinEnvironment;

import net.minecraft.client.Minecraft;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

import dev.engine_room.flywheel.impl.BackendManagerImpl;

@Mod("flywheel_testmod")
public class FlywheelTestModClient {
	public static final String NAME = "Flywheel Test Mod";
	private static final Logger LOGGER = LoggerFactory.getLogger(NAME);

	// stop() only requests a graceful shutdown, so the client may tick a few more times before exiting.
	// Guard the audit so it only runs once.
	private boolean audited;

	public FlywheelTestModClient() {
		LOGGER.info("Starting {} on Dist: {}", NAME, FMLEnvironment.getDist());

		NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> {
			if (audited) {
				return;
			}
			audited = true;

			LOGGER.info("Running mixin audit");
			MixinEnvironment.getCurrentEnvironment()
					.audit();

			// By the first client tick the resource reload has finished, so the backend has been chosen.
			LOGGER.info("Active backend: {}", BackendManagerImpl.getBackendString());

			LOGGER.info("Stopping client");
			Minecraft.getInstance()
					.stop();
		});
	}
}
