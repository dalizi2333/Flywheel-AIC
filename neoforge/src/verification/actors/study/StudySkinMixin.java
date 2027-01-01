package dev.engine_room.flywheel.actorcheck.mixin;

import java.nio.ByteBuffer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import dev.engine_room.flywheel.actorcheck.ActorStudy;

@Mixin(targets = "dev.engine_room.flywheel.backend.actor.SkinPalette", remap = false)
abstract class StudySkinMixin {
	@Shadow private int capacity;

	@Inject(method = "append", at = @At("RETURN"))
	private void study$palette(int bones, int gpu, ByteBuffer cpu, CallbackInfoReturnable<Integer> cir) {
		ActorStudy.skin(bones, gpu != 0, capacity);
	}
}

@Mixin(targets = "dev.engine_room.flywheel.backend.actor.SkinnedGeometry$Layer", remap = false)
abstract class StudySkinMeshMixin {
	@Inject(method = "write(Ldev/engine_room/flywheel/api/vertex/MutableVertexList;)V", at = @At("HEAD"))
	private void study$write(CallbackInfo ci) {
		ActorStudy.meshWrite();
	}
}
