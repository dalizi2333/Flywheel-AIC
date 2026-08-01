package dev.engine_room.flywheel.impl.mixin;

import java.util.Optional;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.engine_room.flywheel.api.event.EndClientResourceReloadEvent;
import dev.engine_room.flywheel.impl.FlwImpl;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.resources.ReloadableResourceManager;
import net.neoforged.fml.ModLoader;

@Mixin(Minecraft.class)
abstract class MinecraftMixin {
	@Shadow
	@Final
	private ReloadableResourceManager resourceManager;

	@Shadow
	private boolean gameLoadFinished;

	@Inject(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/packs/resources/ReloadableResourceManager;createReload(Ljava/util/concurrent/Executor;Ljava/util/concurrent/Executor;Ljava/util/concurrent/CompletableFuture;Ljava/util/List;)Lnet/minecraft/server/packs/resources/ReloadInstance;"))
	private void flywheel$onBeginInitialResourceReload(CallbackInfo ci) {
		FlwImpl.freezeRegistries();
	}

	// 失败路径兜底：官方 ClientResourceLoadFinishedEvent 只在资源加载成功时触发，
	// 失败（回滚）路径经 rollbackResourcePacks 注入补发 EndClientResourceReloadEvent，
	// 保留 error 语义（此时 resourceManager 处于回滚前状态）。
	@Inject(method = "rollbackResourcePacks", at = @At("HEAD"))
	private void flywheel$onResourceReloadFailed(Throwable t, @Coerce Object gameLoadCookie, CallbackInfo ci) {
		ModLoader.postEvent(new EndClientResourceReloadEvent((Minecraft) (Object) this, resourceManager, !gameLoadFinished, Optional.of(t)));
	}
}
