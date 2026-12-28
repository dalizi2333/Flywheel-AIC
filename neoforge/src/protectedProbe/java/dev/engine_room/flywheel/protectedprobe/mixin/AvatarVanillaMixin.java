package dev.engine_room.flywheel.protectedprobe.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.engine_room.flywheel.protectedprobe.AvatarCheck;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollection;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Count the vanilla body only after the host's conditional submission. */
@Mixin(value = SubmitNodeCollection.class, remap = false)
abstract class AvatarVanillaMixin {
	@Inject(method = "submitModel", at = @At("RETURN"))
	private void protectedProbe$body(Model<?> model, Object state, PoseStack pose, RenderType type,
			int light, int overlay, int color, TextureAtlasSprite sprite, int outline,
			ModelFeatureRenderer.CrumblingOverlay crumbling, CallbackInfo ci) {
		if (model instanceof PlayerModel && state instanceof AvatarRenderState avatar)
			AvatarCheck.vanilla(avatar.id);
	}
}
