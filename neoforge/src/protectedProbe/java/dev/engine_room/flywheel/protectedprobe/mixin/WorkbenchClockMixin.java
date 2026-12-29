package dev.engine_room.flywheel.protectedprobe.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import dev.engine_room.flywheel.protectedprobe.PartCheck;

/** Fix the test clock so the lens is side-on instead of edge-on or hidden by its rim. */
@Pseudo
@Mixin(targets = "com.tacz.guns.client.gui.GunSmithTableScreen", remap = false)
abstract class WorkbenchClockMixin {
	@Redirect(method = "renderLeftModel", at = @At(value = "INVOKE", target = "Lcom/tacz/guns/util/time/ClientGunTime;nowMillis()J"))
	private long protectedProbe$clock() {
		return PartCheck.clock();
	}
}
