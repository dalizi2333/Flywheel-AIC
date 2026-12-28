package dev.engine_room.flywheel.protectedprobe.mixin;

import java.util.List;
import java.util.Map;
import java.util.UUID;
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
	@Inject(method = "resolve", at = @At("RETURN"))
	private void protectedProbe$lookup(String adapter, String target, Map<UUID, String> installed,
			CallbackInfoReturnable<CompletableFuture<List<SkinRegistry.Resolved>>> result) {
		result.getReturnValue().thenAccept(ProtectedServer::resolved);
	}
}
