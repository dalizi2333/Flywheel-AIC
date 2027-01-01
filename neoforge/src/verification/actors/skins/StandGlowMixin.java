package dev.engine_room.flywheel.actorcheck.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import dev.engine_room.flywheel.actorcheck.ActorViewer;
import dev.engine_room.flywheel.backend.actor.WorldActors;
import dev.engine_room.flywheel.lib.util.ShadersModHelper;
import mods.flammpfeil.slashblade.client.renderer.util.BladeGeometry;
import mods.flammpfeil.slashblade.event.client.RenderOverrideEvent;
import net.minecraft.client.Minecraft;

/** Test only. A hidden body otherwise leaves a bright, unobstructed host glow in the control image. */
@Mixin(value = BladeGeometry.class, remap = false)
abstract class StandGlowMixin {
	@Inject(method = "submitSkin", at = @At("HEAD"), cancellable = true)
	private static void actor$omitGlow(RenderOverrideEvent event, int color, CallbackInfoReturnable<Boolean> cir) {
		if (!event.getTarget().endsWith("_luminous") || ShadersModHelper.isRenderingShadowPass()) return;
		var pass = WorldActors.current(Minecraft.getInstance().level);
		if (pass == null || pass.entityType() == null || !pass.entityType().toString().equals("slashblade:blade_stand_entity")) return;
		if (ActorViewer.skipStandGlow()) cir.setReturnValue(true);
	}
}
