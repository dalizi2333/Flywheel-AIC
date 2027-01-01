package dev.engine_room.flywheel.actorcheck.mixin;

import java.lang.reflect.Field;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.mojang.blaze3d.pipeline.RenderPipeline;

import dev.engine_room.flywheel.actorcheck.Traffic;
import dev.engine_room.flywheel.backend.actor.ActorLocalPose;
import dev.engine_room.flywheel.backend.actor.ActorPose;
import dev.engine_room.flywheel.backend.actor.SessionParts;
import dev.engine_room.flywheel.backend.actor.WorldActors;
import dev.engine_room.flywheel.lib.util.ShadersModHelper;
import net.minecraft.resources.Identifier;

/** Check only the live session submission, never infer its solver from another actor. */
@Mixin(value = SessionParts.Model.class, remap = false)
abstract class SessionRigMixin {
	@Shadow private Object bound;
	@Shadow private Object skeleton;
	@Shadow public abstract int size();
	@Unique private static Field check$locals;
	@Unique private boolean check$used;

	@Inject(method = "submit", at = @At("RETURN"))
	private void check$submitted(WorldActors actors, Identifier type, ActorPose pose, RenderPipeline pipeline,
			CallbackInfoReturnable<Boolean> cir) throws ReflectiveOperationException {
		if (!cir.getReturnValueZ()) return;
		if (check$locals == null) {
			check$locals = ActorPose.class.getDeclaredField("locals");
			check$locals.setAccessible(true);
		}
		var local = (ActorLocalPose) check$locals.get(pose);
		if (!Boolean.getBoolean("actor.sessionCrowd") && (local != null) != Boolean.getBoolean("actor.sessionRig")) {
			throw new AssertionError("Wrong session solver");
		}
		if (bound == null || skeleton == null) throw new AssertionError("Missing session binding");
		if (!check$used) {
			var field = bound.getClass().getDeclaredField("pose");
			field.setAccessible(true);
			var rig = (ActorLocalPose) field.get(bound);
			if (rig.size() < 4 || rig.size() >= 95) throw new AssertionError("Unpruned session hierarchy");
			Traffic.nodes = rig.size();
			Traffic.parts = size();
			var layout = ActorLocalPose.class.getDeclaredField("layout");
			layout.setAccessible(true);
			Traffic.layoutBytes = Float.BYTES * ((float[]) layout.get(rig)).length;
		}
		check$used = true;
		if (ShadersModHelper.isRenderingShadowPass()) {
			Traffic.rigShadows++;
			Traffic.shadowLocal = local != null;
		} else {
			Traffic.rigs++;
			Traffic.mainLocal = local != null;
		}
	}

	@Inject(method = "releaseMeshes", at = @At("RETURN"))
	private void check$released(CallbackInfo ci) {
		if (bound != null || skeleton != null) throw new AssertionError("Leaked session rig binding");
		if (check$used) Traffic.rigReleases++;
		check$used = false;
	}
}
