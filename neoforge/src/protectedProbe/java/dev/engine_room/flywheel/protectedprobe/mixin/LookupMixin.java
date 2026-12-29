package dev.engine_room.flywheel.protectedprobe.mixin;

import java.util.Map;
import java.util.concurrent.CompletableFuture;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import dev.engine_room.flywheel.api.skin.SkinRegistry;
import dev.engine_room.flywheel.protectedprobe.ProtectedServer;

/** An absent B in the lookup would also produce zero packets. Verify actual completed pages. */
@Mixin(value = SkinRegistry.class, remap = false)
abstract class LookupMixin {
	@Inject(method = "resolveTargets(Ljava/lang/String;Ljava/util/Map;Ljava/util/Map;)Ljava/util/concurrent/CompletableFuture;", at = @At("RETURN"))
	private void protectedProbe$lookup(String adapter, Map<SkinRegistry.Target, String> installed,
			Map<SkinRegistry.Target, dev.engine_room.flywheel.api.skin.SkinChoices.Option> options,
			CallbackInfoReturnable<CompletableFuture<Map<SkinRegistry.Target, SkinRegistry.Resolved>>> result) {
		result.getReturnValue().thenAccept(ProtectedServer::resolved);
	}
}
