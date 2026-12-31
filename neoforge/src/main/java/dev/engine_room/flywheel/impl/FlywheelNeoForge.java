package dev.engine_room.flywheel.impl;

import java.util.Optional;

import org.apache.maven.artifact.versioning.ArtifactVersion;
import org.jetbrains.annotations.UnknownNullability;

import dev.engine_room.flywheel.api.Flywheel;
import dev.engine_room.flywheel.api.event.EndClientResourceReloadEvent;
import dev.engine_room.flywheel.api.event.ReloadLevelRendererEvent;
import dev.engine_room.flywheel.api.gui.BundledPage;
import dev.engine_room.flywheel.backend.BackendConfig;
import dev.engine_room.flywheel.backend.compile.FlwPrograms;
import dev.engine_room.flywheel.backend.compile.FlwProgramsReloader;
import dev.engine_room.flywheel.backend.engine.uniform.Uniforms;
import dev.engine_room.flywheel.impl.LevelRendererDuck;
import dev.engine_room.flywheel.impl.compat.iris.IrisEmbedCompat;
import dev.engine_room.flywheel.impl.event.RenderContextImpl;
import dev.engine_room.flywheel.impl.visualization.VisualizationEventHandler;
import dev.engine_room.flywheel.impl.visualization.VisualizationManagerImpl;
import dev.engine_room.flywheel.lib.model.baked.PartialModelEventHandler;
import dev.engine_room.flywheel.lib.util.RendererReloadCache;
import dev.engine_room.flywheel.lib.util.ResourceReloadHolder;
import dev.engine_room.flywheel.lib.util.ResourceUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.debug.DebugScreenEntryStatus;
import net.minecraft.client.gui.components.debug.DebugScreenProfile;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.commands.synchronization.ArgumentTypeInfos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.CrashReportCallables;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModLoader;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.client.event.AddClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.ClientResourceLoadFinishedEvent;
import net.neoforged.neoforge.client.event.lifecycle.ClientStoppedEvent;
import net.neoforged.neoforge.client.event.FrameGraphSetupEvent;
import net.neoforged.neoforge.client.event.RegisterDebugEntriesEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

@Mod(value = Flywheel.ID, dist = Dist.CLIENT)
public final class FlywheelNeoForge {
	@UnknownNullability
	private static ArtifactVersion version;

	/**
	 * C11: 存储 VisualizationManagerImpl 的 level 附件类型（NeoForge AttachmentHolder）。
	 */
	private static final DeferredRegister<AttachmentType<?>> ATTACHMENT_TYPES = DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, Flywheel.ID);
	private static final DeferredHolder<AttachmentType<?>, AttachmentType<VisualizationManagerImpl>> VISUALIZATION_MANAGER = ATTACHMENT_TYPES.register("visualization_manager", () -> AttachmentType.builder(holder -> VisualizationManagerImpl.create((Level) holder))
			.build());

	/** C11: 返回存储 VisualizationManagerImpl 的 level 附件类型。 */
	public static AttachmentType<VisualizationManagerImpl> visualizationManagerAttachment() {
		return VISUALIZATION_MANAGER.get();
	}

	public FlywheelNeoForge(IEventBus modEventBus, ModContainer modContainer) {
		version = modContainer
				.getModInfo()
				.getVersion();

		IEventBus gameEventBus = NeoForge.EVENT_BUS;
		gameEventBus.addListener((ClientStoppedEvent event) -> BundledPage.shutdown());

		NeoForgeFlwConfig.INSTANCE.registerSpecs(modContainer);

		ATTACHMENT_TYPES.register(modEventBus);

		registerImplEventListeners(gameEventBus, modEventBus);
		registerLibEventListeners(gameEventBus, modEventBus);
		registerBackendEventListeners(gameEventBus, modEventBus);

		CrashReportCallables.registerCrashCallable("Flywheel Backend", BackendManagerImpl::getBackendString);
		FlwImpl.init();
	}

	private static void registerImplEventListeners(IEventBus gameEventBus, IEventBus modEventBus) {
		gameEventBus.addListener((ReloadLevelRendererEvent e) -> BackendManagerImpl.onReloadLevelRenderer(e.level()));

		gameEventBus.addListener((LevelTickEvent.Post e) -> {
			// Make sure we don't tick on the server somehow.
			if (e.getLevel().isClientSide()) {
				VisualizationEventHandler.onClientTick(Minecraft.getInstance(), e.getLevel());
			}
		});
		gameEventBus.addListener((EntityJoinLevelEvent e) -> VisualizationEventHandler.onEntityJoinLevel(e.getLevel(), e.getEntity()));
		gameEventBus.addListener((EntityLeaveLevelEvent e) -> VisualizationEventHandler.onEntityLeaveLevel(e.getLevel(), e.getEntity()));

		// 26.1.2 黑屏修复：程序重建延迟到渲染帧内执行（LoadingOverlay 完成瞬间
		// 执行 FlwPrograms.reload 与 MC 过渡竞争，概率性黑屏：主渲染目标全黑）。
		gameEventBus.addListener((RenderFrameEvent.Post e) -> {
			FlwPrograms.reloadIfNeeded();
			BackendManagerImpl.onProgramsReady();
		});
		
		// C12: 上传时机由配置项 uploadTiming 控制。
		// FRAME_START：上传提前到 FrameGraphSetupEvent（frame.execute 前，有约 4% fps 劣化，可选）。
		// AFTER_OPAQUE（默认）：此监听不做事，上传+绘制一起在 AfterOpaqueFeatures，避开劣化。
		gameEventBus.addListener((FrameGraphSetupEvent e) -> {
			if (BackendConfig.INSTANCE.uploadTiming() != BackendConfig.UploadTiming.FRAME_START) {
				return;
			}
			LevelRenderer levelRenderer = Minecraft.getInstance().levelRenderer;
			if (levelRenderer instanceof LevelRendererDuck duck) {
				RenderContextImpl ctx = duck.flywheel$getRenderContext();
				if (ctx != null) {
					VisualizationManagerImpl manager = VisualizationManagerImpl.get(ctx.level());
					if (manager != null) {
						// 上传（frame.execute 前；CommandEncoder 在 RenderPass 内拒绝 writeToBuffer/mapBuffer）
						manager.beginFrameUpload(ctx);
					}
				}
			}
		});

		// 26.1.2: renderLevel 重构后 popPush "destroyProgress" 锚点消失，
		// crumbling 经官方 RenderLevelStageEvent.AfterOpaqueFeatures 重挂
		// （C12-eq-revert：恢复基线入口——上传+绘制经 afterEntities→engine.render 多态分发，
		// AFTER_OPAQUE 默认模式下在 engine 内一起完成，严格等价 dev-aic；FRAME_START 上传已提前）
		gameEventBus.addListener((RenderLevelStageEvent.AfterOpaqueFeatures e) -> {
			LevelRenderer levelRenderer = e.getLevelRenderer();
			if (levelRenderer instanceof LevelRendererDuck duck) {
				RenderContextImpl ctx = duck.flywheel$getRenderContext();
				if (ctx != null) {
					VisualizationManagerImpl manager = VisualizationManagerImpl.get(ctx.level());
					if (manager != null) {
						manager.renderDispatcher().afterEntities(ctx);
						manager.renderDispatcher().beforeCrumbling(ctx, duck.flywheel$getDestructionProgress());
					}
				}
			}
		});

		gameEventBus.addListener(FlwCommands::registerClientCommands);

		// PLAN_IRIS_EMBEDDING.md S6：嵌入点半透明时机（translucent 地形之前，
		// 与 Colorwheel 的 translucentTerrain 注入位置语义一致）；仅嵌入点引擎生效
		gameEventBus.addListener((RenderLevelStageEvent.AfterTranslucentFeatures e) -> {
			IrisEmbedCompat.renderTranslucent(e.getLevelRenderer());
		});

		// 26.1.2: CustomizeGuiOverlayEvent.DebugText 已随 debug overlay 重构删除，
		// F3 调试文本改用 RegisterDebugEntriesEvent + DebugScreenEntry 体系
		modEventBus.addListener((RegisterDebugEntriesEvent e) -> {
			var id = Identifier.fromNamespaceAndPath(Flywheel.ID, "debug_info");
			e.register(id, FlywheelDebugEntry.INSTANCE);
			// register 只加入 entries 表，必须 includeInProfile 才能在默认 F3 profile 中显示
			e.includeInProfile(id, DebugScreenProfile.DEFAULT, DebugScreenEntryStatus.IN_OVERLAY);
		});

		// 26.1.2: 资源加载成功路径改由官方 ClientResourceLoadFinishedEvent 转发（复用 MC 原生事件），
		// 失败（回滚）路径由 MinecraftMixin 在 rollbackResourcePacks 注入兜底，保留 error 语义。
		gameEventBus.addListener((ClientResourceLoadFinishedEvent e) -> {
			Minecraft mc = Minecraft.getInstance();
			ModLoader.postEvent(new EndClientResourceReloadEvent(mc, mc.getResourceManager(), e.isInitial(), Optional.empty()));
		});

		modEventBus.addListener((EndClientResourceReloadEvent e) -> BackendManagerImpl.onEndClientResourceReload(e.error().isPresent()));

		modEventBus.addListener((FMLCommonSetupEvent e) -> {
			// We can't register anything to Registries.COMMAND_ARGUMENT_TYPE because it is a synced registry but
			// Flywheel is a client-side only mod.
			ArgumentTypeInfos.registerByClass(BackendArgument.class, BackendArgument.INFO);
			ArgumentTypeInfos.registerByClass(DebugModeArgument.class, DebugModeArgument.INFO);
			ArgumentTypeInfos.registerByClass(LightSmoothnessArgument.class, LightSmoothnessArgument.INFO);
		});
	}

	private static void registerLibEventListeners(IEventBus gameEventBus, IEventBus modEventBus) {
		// C11: level 卸载时显式清理 manager（AttachmentHolder 无 removal 回调）
		gameEventBus.addListener((LevelEvent.Unload e) -> {
			if (e.getLevel() instanceof Level level) {
				var manager = level.getExistingDataOrNull(VISUALIZATION_MANAGER.get());
				if (manager != null) {
					manager.delete();
					level.removeData(VISUALIZATION_MANAGER.get());
				}
			}
		});

		modEventBus.addListener((EndClientResourceReloadEvent e) -> RendererReloadCache.onReloadLevelRenderer());
		modEventBus.addListener((EndClientResourceReloadEvent e) -> ResourceReloadHolder.onEndClientResourceReload());
		modEventBus.addListener(PartialModelEventHandler::onRegisterStandalone);
	}

	private static void registerBackendEventListeners(IEventBus gameEventBus, IEventBus modEventBus) {
		gameEventBus.addListener((ReloadLevelRendererEvent e) -> Uniforms.onReloadLevelRenderer());

		modEventBus.addListener((AddClientReloadListenersEvent e) -> {
			e.addListener(ResourceUtil.rl("programs_reloader"), FlwProgramsReloader.INSTANCE);
		});
	}

	public static ArtifactVersion version() {
		return version;
	}
}
