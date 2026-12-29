package dev.engine_room.flywheel.impl.mixin.neoforge;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import dev.engine_room.flywheel.impl.SessionMaterialLinkImpl.IrisMaps;

/** Iris' normal loader defers a cache miss until the next frame. Live pairs are already uploaded. */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.pbr.texture.PBRTextureManager", remap = false)
abstract class SessionMaterialMixin {
	// Resolve before Iris queues its deferred load. A retired GL id must never be looked up next frame.
	@ModifyExpressionValue(method = {"getOrLoadHolder", "getHolder"}, at = @At(value = "INVOKE",
			target = "Lit/unimi/dsi/fastutil/ints/Int2ObjectMap;get(I)Ljava/lang/Object;"), require = 0)
	private Object flywheel$sessionMaterial(Object original, int albedo) {
		return IrisMaps.resolve(albedo, original);
	}
}
