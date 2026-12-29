package dev.engine_room.flywheel.s0;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.mojang.blaze3d.systems.RenderSystem;

import dev.engine_room.flywheel.backend.item.GpuItemRenderer;
import dev.engine_room.flywheel.s0.FrameStats.Scene;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.GameShuttingDownEvent;

/** Development-only clients. S3 uses only the hooks and assets, never the benchmark workload. */
@Mod("flywheel_s0")
public final class S0Benchmark {
	private static final Logger LOGGER = LoggerFactory.getLogger("Flywheel S0");
	private static final boolean GPU = Boolean.getBoolean("flywheel.experimental.gpuItems");
	private static final String PATH = GPU ? "gpu" : "vanilla";
	private static final int[] DIVISIONS = {1, 4, 16, 16, 4, 1};
	private static final Scene[] SCENES = Scene.values();
	private static final int WARMUP = 120;
	private static final int SAMPLES = 360;

	private final List<String> rows = new ArrayList<>();
	private final long[] cpu = new long[SAMPLES];
	private final long[] gpu = new long[SAMPLES];
	private int retired;
	private final FrameTimer timer = new FrameTimer(ns -> gpu[retired++] = ns);
	private final String world = "flywheel-s0-" + System.currentTimeMillis();
	private final EntitySkinProbe entitySkins = Boolean.getBoolean("flywheel.test.entitySkins") ? new EntitySkinProbe() : null;
	private final LocalLibraryCheck library = System.getProperty("flywheel.test.library") == null ? null : new LocalLibraryCheck();
	private boolean started;
	private int ticks;
	private boolean running;
	private int tier;
	private int scene;
	private int frame;
	private int coldBytes;
	private int transformBytes;
	private FrameStats sample;
	private List<BakedQuad> mesh;

	public S0Benchmark() {
		if (System.getProperty("flywheel.test.s3") != null) {
			new CompatibilityCheck(System.getProperty("flywheel.test.s3"));
			return;
		}
		if (!Boolean.getBoolean("flywheel.test.s0")) {
			return;
		}
		var bus = NeoForge.EVENT_BUS;
		bus.addListener(ClientTickEvent.Post.class, this::tick);
		bus.addListener(EventPriority.LOWEST, RenderFrameEvent.Pre.class, this::begin);
		bus.addListener(EventPriority.HIGHEST, RenderFrameEvent.Post.class, this::end);
		bus.addListener(RenderHandEvent.class, event -> {
			if (running && SCENES[scene] != Scene.HAND) {
				event.setCanceled(true);
			}
		});
		bus.addListener(GameShuttingDownEvent.class, event -> timer.close());
	}

	private void tick(ClientTickEvent.Post event) {
		var mc = Minecraft.getInstance();
		if (!mc.isGameLoadFinished() || mc.getOverlay() != null) {
			return;
		}
		if (!started && mc.screen instanceof TitleScreen) {
			started = true;
			var settings = new LevelSettings(world, GameType.CREATIVE, new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false),
					true, WorldDataConfiguration.DEFAULT);
			mc.createWorldOpenFlows().createFreshLevel(world, settings, new WorldOptions(811L, false, false),
					WorldPresets::createFlatWorldDimensions, mc.screen);
			return;
		}
		if (!started || mc.player == null || mc.screen != null || running) {
			return;
		}
		if (library != null) {
			library.tick(mc);
			return;
		}
		if (entitySkins != null) {
			entitySkins.tick(mc);
			return;
		}
		if (tier == DIVISIONS.length) {
			save(mc.gameDirectory.toPath());
			mc.disconnectWithSavingScreen();
			mc.stop();
			return;
		}
		if (++ticks == 20) {
			var server = mc.getSingleplayerServer();
			var id = mc.player.getUUID();
			server.execute(() -> {
				var gear = Items.STICK.getDefaultInstance();
				gear.set(DataComponents.ITEM_MODEL, FrameStats.GEAR);
				server.getPlayerList().getPlayer(id).setItemInHand(InteractionHand.MAIN_HAND, gear);
				server.tickRateManager().setFrozen(true);
			});
		} else if (ticks == 140) {
			LOGGER.info("S0 {} {}x{} warmup={} samples={} adapter={} driver={}", PATH, mc.getWindow().getWidth(), mc.getWindow().getHeight(),
					WARMUP, SAMPLES, RenderSystem.getDevice().getRenderer(), RenderSystem.getDevice().getVersion());
			// The hotbar may have drawn the original 264 vertices while the world was loading.
			mc.getToastManager().clear();
			GpuItemRenderer.clearForReload();
			running = true;
		}
	}

	private void begin(RenderFrameEvent.Pre event) {
		if (!running) {
			return;
		}
		var mc = Minecraft.getInstance();
		if (mc.screen != null || mc.getOverlay() != null || mc.getFramerateLimitTracker().getFramerateLimit() < 260 || mc.options.enableVsync().get()) {
			throw new IllegalStateException("S0 requires an unobscured in-game view with VSync and the frame limiter disabled");
		}
		timer.poll();
		if (frame == WARMUP + SAMPLES) {
			if (timer.pending()) {
				return;
			}
			report();
			if (++scene == SCENES.length) {
				scene = 0;
				if (++tier == DIVISIONS.length) {
					running = false;
					return;
				}
				GpuItemRenderer.clearForReload();
				mesh = null;
			}
			frame = retired = coldBytes = transformBytes = 0;
		}
		FrameStats.current = new FrameStats(SCENES[scene], DIVISIONS[tier], mesh);
		if (frame >= WARMUP) {
			timer.begin();
		}
	}

	private void end(RenderFrameEvent.Post event) {
		var stats = FrameStats.current;
		if (stats == null) {
			return;
		}
		FrameStats.current = null;
		mesh = stats.mesh();
		if (frame < WARMUP) {
			coldBytes += stats.staticBytes;
		} else {
			cpu[frame - WARMUP] = timer.end();
			stats.check(GPU);
			sample = stats;
			transformBytes += stats.uniformBytes;
		}
		frame++;
	}

	private void report() {
		var mode = SCENES[scene];
		int vertices = mesh.size() * 4;
		int expectedCold = GPU && mode == Scene.REDRAW ? vertices * 28 : 0;
		if (coldBytes != expectedCold || retired != SAMPLES) {
			throw new IllegalStateException("S0 unexpected warmup upload or missing GPU samples: " + coldBytes + ", " + retired);
		}
		Arrays.sort(cpu);
		Arrays.sort(gpu);
		// check() enforces identical counters on every measured frame except for transform deduplication.
		String row = String.format(Locale.ROOT, "%s,%d,%s,%d,%d,%d,%d,%d,%d,%.2f,%d,%d,%d,%d,%d,%d,%d,%d",
				PATH, tier < DIVISIONS.length / 2 ? 1 : 2, mode, vertices, SAMPLES, sample.cpuVertices, sample.streamedBytes, coldBytes, sample.staticBytes,
				(double) transformBytes / SAMPLES, sample.draws, sample.indices, sample.lookups, sample.redraws, percentile(cpu, 50), percentile(cpu, 95),
				percentile(gpu, 50), percentile(gpu, 95));
		LOGGER.info("S0 {}", row);
		rows.add(row);
	}

	private static long percentile(long[] sorted, int p) {
		return sorted[(sorted.length * p + 99) / 100 - 1];
	}

	private void save(Path directory) {
		rows.addFirst("path,round,scene,vertices,samples,cpu_vertices,stream_bytes,cold_static_bytes,hot_static_bytes,transform_bytes,draws,indices,atlas_lookups,atlas_redraws,cpu_p50_ns,cpu_p95_ns,gpu_p50_ns,gpu_p95_ns");
		try {
			Files.write(directory.resolve(world + "-" + PATH + ".csv"), rows);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		LOGGER.info("S0 complete: {}", PATH);
	}
}
