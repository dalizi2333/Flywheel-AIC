package dev.engine_room.flywheel.impl;

import java.nio.file.Path;
import java.util.TreeMap;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.mojang.logging.LogUtils;

import dev.engine_room.flywheel.api.asset.ServerAssetPacks;
import dev.engine_room.flywheel.api.database.PackIndex;
import dev.engine_room.flywheel.api.database.PackSource;
import dev.engine_room.flywheel.api.skin.SkinRegistry;
import net.minecraft.server.packs.resources.ResourceManager;

/** One serial scan worker per server. PackIndex separately bounds fingerprinting and compilation. */
final class ServerPackLoader implements AutoCloseable {
	private final java.util.concurrent.ExecutorService worker = Executors.newSingleThreadExecutor(
			Thread.ofVirtual().name("Flywheel-AIC server packs").factory());
	private final SkinRegistry registry;
	private final Path game;
	private Future<?> pending;
	private long epoch;

	ServerPackLoader(SkinRegistry registry, Path game) {
		this.registry = registry;
		this.game = game;
	}

	synchronized void refresh(ResourceManager resources) {
		long requested = ++epoch;
		if (pending != null) pending.cancel(true);
		pending = worker.submit(() -> load(resources, requested));
	}

	private void load(ResourceManager resources, long requested) {
		try {
			var index = new PackIndex(game, "server_compiled", registry.productGeneration().get());
			var selected = new TreeMap<String, PackSource.Input>();
			resources.listResources("flywheel", ignored -> true).forEach((id, resource) -> {
				String key = id.getNamespace() + ":" + id.getPath().substring("flywheel/".length());
				selected.put(key, resource::open);
			});
			if (Thread.currentThread().isInterrupted()) return;
			var snapshot = index.synchronize(ServerAssetPacks.sources(selected));
			synchronized (this) {
				if (requested != epoch) return;
				registry.products(index, snapshot);
			}
			LogUtils.getLogger().info("Flywheel-AIC server pack index {}", snapshot.summary());
		} catch (InterruptedException cancelled) {
			Thread.currentThread().interrupt();
		} catch (Exception | LinkageError failure) {
			synchronized (this) {
				if (requested != epoch) return;
			}
			// Print the qualified Minecraft key, never a compiler message containing pack text,
			// untrusted control characters, absolute paths or database connection parameters.
			String key = failure instanceof PackIndex.EntryFailure entry && entry.id().matches("[a-z0-9_.:/-]{1,256}")
					? entry.id() : "unknown";
			var problem = failure instanceof PackIndex.EntryFailure ? failure.getCause() : failure;
			LogUtils.getLogger().warn("Flywheel-AIC server pack scan failed (key={}, {}). Keeping the previous catalog and archived grants.",
					key, problem.getClass().getSimpleName());
		}
	}

	@Override
	public synchronized void close() {
		epoch++;
		if (pending != null) pending.cancel(true);
		worker.shutdownNow();
		if (registry.productLoads() > 0)
			LogUtils.getLogger().info("Flywheel-AIC authorized pack reads={}", registry.productLoads());
	}
}
