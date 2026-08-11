package dev.engine_room.flywheel.impl;

import java.util.Locale;

import org.apache.commons.lang3.tuple.Pair;
import org.jetbrains.annotations.Nullable;

import dev.engine_room.flywheel.api.backend.Backend;
import dev.engine_room.flywheel.api.backend.BackendManager;
import dev.engine_room.flywheel.backend.BackendConfig;
import dev.engine_room.flywheel.backend.compile.LightSmoothness;
import dev.engine_room.flywheel.lib.util.ResourceUtil;
import net.minecraft.IdentifierException;
import net.minecraft.resources.Identifier;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;

public class NeoForgeFlwConfig implements FlwConfig {
	public static final NeoForgeFlwConfig INSTANCE = new NeoForgeFlwConfig();

	public final ClientConfig client;
	private final ModConfigSpec clientSpec;

	private NeoForgeFlwConfig() {
		Pair<ClientConfig, ModConfigSpec> clientPair = new ModConfigSpec.Builder().configure(ClientConfig::new);
		this.client = clientPair.getLeft();
		clientSpec = clientPair.getRight();
	}

	@Override
	public Backend backend() {
		Backend backend = parseBackend(client.backend.get());
		if (backend == null) {
			client.backend.set(DEFAULT_BACKEND_STR);
			backend = BackendManager.defaultBackend();
		}

		return backend;
	}

	@Nullable
	private static Backend parseBackend(String value) {
		if (value.equalsIgnoreCase(DEFAULT_BACKEND_STR)) {
			return BackendManager.defaultBackend();
		}

		Identifier backendId;
		try {
			// 与 /flywheel backend 命令一致（BackendArgument 用 readFlywheelDefault）：
			// 无命名空间默认 flywheel 命名空间——否则配置里写 "OFF" 会被 Identifier.parse
			// 解析成 minecraft:off，查不到注册表而静默回退 DEFAULT（导致 backend=off
			// 测试实际跑的是 DEFAULT）；大小写宽容处理。
			backendId = ResourceUtil.parseFlywheelDefault(value.toLowerCase(Locale.ROOT));
		} catch (IdentifierException e) {
			FlwImpl.CONFIG_LOGGER.warn("'backend' value '{}' is not a valid resource location", value);
			return null;
		}

		Backend backend = Backend.REGISTRY.get(backendId);
		if (backend == null) {
			FlwImpl.CONFIG_LOGGER.warn("Backend with ID '{}' is not registered", backendId);
			return null;
		}

		return backend;
	}

	@Override
	public boolean limitUpdates() {
		return client.limitUpdates.get();
	}

	@Override
	public int workerThreads() {
		return client.workerThreads.get();
	}

	@Override
	public BackendConfig backendConfig() {
		return client.backendConfig;
	}

	public void registerSpecs(ModContainer context) {
		context.registerConfig(ModConfig.Type.CLIENT, clientSpec);
	}

	public static class ClientConfig {
		public final ModConfigSpec.ConfigValue<String> backend;
		public final ModConfigSpec.BooleanValue limitUpdates;
		public final ModConfigSpec.IntValue workerThreads;

		public final NeoForgeBackendConfig backendConfig;

		private ClientConfig(ModConfigSpec.Builder builder) {
			backend = builder.comment("Select the backend to use. Set to \"DEFAULT\" to let Flywheel decide.")
					.define("backend", DEFAULT_BACKEND_STR);

			limitUpdates = builder.comment("Enable or disable instance update limiting with distance.")
					.define("limitUpdates", true);

			workerThreads = builder.comment("The number of worker threads to use. Set to -1 to let Flywheel decide. Set to 0 to disable parallelism. Requires a game restart to take effect.")
					.defineInRange("workerThreads", -1, -1, Runtime.getRuntime()
							.availableProcessors());

			builder.comment("Config options for Flywheel's built-in backends.")
					.push("flw_backends");

			backendConfig = new NeoForgeBackendConfig(builder);
		}
	}

	public static class NeoForgeBackendConfig implements BackendConfig {
		public final ModConfigSpec.EnumValue<LightSmoothness> lightSmoothness;
		public final ModConfigSpec.EnumValue<BackendConfig.MaterialUploadMode> materialUploadMode;
		public final ModConfigSpec.EnumValue<BackendConfig.UniformWriterMode> uniformWriterMode;
		public final ModConfigSpec.EnumValue<BackendConfig.UploadTiming> uploadTiming;
		public final ModConfigSpec.BooleanValue enableOit;
		public final ModConfigSpec.EnumValue<BackendConfig.OitBackend> oitBackend;

		public NeoForgeBackendConfig(ModConfigSpec.Builder builder) {
			lightSmoothness = builder.comment("How smooth Flywheel's shader-based lighting should be. May have a large performance impact.")
					.defineEnum("lightSmoothness", LightSmoothness.SMOOTH);

			materialUploadMode = builder.comment("How per-draw material blocks are uploaded. BUFFER = single persistent buffer + mapBuffer (no fence sync, better low-frame time, default). RING_BUFFER = MC DynamicUniformStorage ring UBO (reuses MC native mechanism, but has a per-frame GPU fence sync point).")
					.defineEnum("materialUploadMode", BackendConfig.MaterialUploadMode.BUFFER);

			uniformWriterMode = builder.comment("How global UBOs are written. RAW = raw pointer writes (no allocation, no alignment arithmetic, better low-frame time, default). STD140 = MC Std140Builder (reuses MC native std140 mechanism, small per-frame overhead).")
					.defineEnum("uniformWriterMode", BackendConfig.UniformWriterMode.RAW);

			uploadTiming = builder.comment("When instance data is uploaded. AFTER_OPAQUE = upload+draw together in AfterOpaqueFeatures (default, avoids ~4% fps drop). FRAME_START = upload before frame.execute (C12, uploads instance data early).")
					.defineEnum("uploadTiming", BackendConfig.UploadTiming.AFTER_OPAQUE);

			enableOit = builder.comment("Whether to render ORDER_INDEPENDENT materials with true OIT (raw GL four-pass pipeline). Default false: they are rendered as fully opaque through the delegated RenderPipeline path (zero extra GPU cost; opaque fallback is the sanctioned degrade strategy per the 2026-08-10 decision and the Transparency.ORDER_INDEPENDENT contract). True OIT has a ~0.5ms full-screen GPU cost and requires frame sync (tearing) on this branch.")
					.define("enableOit", false);

			oitBackend = builder.comment("Which OIT backend to use when enableOit is true. AUTO = pick by environment (no Iris: NATIVE; Iris + compatible shaderpack: EMBEDDED). NATIVE = Flywheel's own OitFramebuffer: native OIT only — with Iris + shaderpack the embedded backend is not enabled, so ORDER_INDEPENDENT degrades to fully opaque (this is the explicit NATIVE choice, not a bug). EMBEDDED = embedded-point OIT (P3: IrisOitFramebuffers four-pass, mellow single-rank 4-layer + Bliss dual-rank extension; packs without an oit declaration are skipped and ORDER_INDEPENDENT degrades to fully opaque, same contract as enableOit=false; ignored on the native path when Iris is not present). Only takes effect when enableOit is true.")
					.defineEnum("oitBackend", BackendConfig.OitBackend.AUTO);
		}

		@Override
		public LightSmoothness lightSmoothness() {
			return lightSmoothness.get();
		}

		@Override
		public BackendConfig.MaterialUploadMode materialUploadMode() {
			return materialUploadMode.get();
		}

		@Override
		public BackendConfig.UniformWriterMode uniformWriterMode() {
			return uniformWriterMode.get();
		}

		@Override
		public BackendConfig.UploadTiming uploadTiming() {
			return uploadTiming.get();
		}

		@Override
		public boolean oitEnabled() {
			return enableOit.get();
		}

		@Override
		public BackendConfig.OitBackend oitBackend() {
			return oitBackend.get();
		}
	}
}
