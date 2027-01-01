package dev.engine_room.flywheel.actorcheck;

import java.lang.reflect.Method;
import java.util.concurrent.CompletableFuture;

import com.github.tartaricacid.touhoulittlemaid.client.renderer.MaidGeometry;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import dev.engine_room.flywheel.backend.actor.SessionParts;
import mods.flammpfeil.slashblade.client.renderer.util.BladeGeometry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.util.ARGB;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;

import static dev.engine_room.flywheel.actorcheck.Control.*;

public final class ClientScene {
	private static final boolean A = "ViewerA".equals(ROLE);
	private static final boolean LEGACY = Boolean.getBoolean("actor.legacy");
	private static final boolean IRIS = System.getProperty("actor.expectedBackend") != null;
	private static final boolean INDIRECT = Boolean.getBoolean("actor.sessionIndirect");
	private static final boolean CROWD = Boolean.getBoolean("actor.sessionCrowd");
	private static final int BELLS = CROWD ? 4 : 2;
	private long lastShadow;
	private int stage, frames, stable, settled;
	private long began, lastBell, lastMaid, lastBlade;
	private CompletableFuture<Void> reload;
	private volatile String sample;
	private int left, right, center, steel;
	private int publicLeft, publicRight, publicCenter, publicSteel;
	private int hiddenSteel = -1, glowSteel = -1;
	private final int[][] captures = new int[4][5];
	private int captured;
	private boolean reading, seen;
	private Method read, drawn;
	private Method indirectCount, shadowCount;
	private long bodies, shadows, oldBellMismatch, oldMaidMismatch, oldBladeMismatch;
	private int port, beforeRejoin, beforeReferences, logouts, firstBytes, beforeBytes;
	private long reconnectAt;

	@SubscribeEvent
	public void reconnect(net.neoforged.neoforge.client.event.RenderFrameEvent.Pre event) {
		if (reconnectAt == 0 || System.nanoTime() < reconnectAt) return;
		var mc = Minecraft.getInstance();
		if (mc.getOverlay() != null || !(mc.screen instanceof TitleScreen parent)) return;
		nothing();
		check(logouts == 1 && mc.getConnection() == null, "First connection did not release its session");
		reconnectAt = 0;
		LOG.info("ACTOR_RECONNECT {}", ROLE);
		var data = new ServerData("Actor probe", "127.0.0.1:" + port, ServerData.Type.OTHER);
		ConnectScreen.startConnecting(parent, mc, new ServerAddress("127.0.0.1", port), data, false, null);
	}

	@SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
	public void living(net.neoforged.neoforge.client.event.RenderLivingEvent.Pre<?, ?, ?> event) {
		if (ActorViewer.shadowPass()) shadows++;
		else bodies++;
	}

	private record Stats(SessionParts.Stats residency, long gpu, long host, long incompatible, long indirect, long shadows) {}

	private Stats bell() {
		try {
			if (read == null) {
				read = Class.forName("io.github.tt432.dokimobs.DokiAic").getDeclaredMethod("skinStats");
				read.setAccessible(true);
				try {
					indirectCount = read.getReturnType().getMethod("indirect");
					shadowCount = read.getReturnType().getMethod("shadows");
				} catch (NoSuchMethodException oldDoki) {
					if (INDIRECT) throw oldDoki;
				}
			}
			var value = read.invoke(null);
			var c = value.getClass();
			return new Stats((SessionParts.Stats)c.getMethod("residency").invoke(value),
					(long)c.getMethod("gpu").invoke(value), (long)c.getMethod("host").invoke(value),
					(long)c.getMethod("incompatible").invoke(value),
					indirectCount == null ? 0L : (long)indirectCount.invoke(value),
					shadowCount == null ? 0L : (long)shadowCount.invoke(value));
		} catch (ReflectiveOperationException error) {
			throw new IllegalStateException(error);
		}
	}

	private static boolean empty(SessionParts.Stats stats) {
		return stats.targets() == 0 && stats.models() == 0 && stats.uploads() == stats.releases();
	}

	private void nothing() {
		check(empty(bell().residency) && empty(MaidGeometry.skinStats().residency())
				&& empty(BladeGeometry.skinStats().residency()), "Lingering actor material or mesh");
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public void logout(ClientPlayerNetworkEvent.LoggingOut event) {
		if (!seen || event.getConnection() == null) return;
		nothing();
		MaterialWitness.released();
		LOG.info("ACTOR_SESSION_EMPTY viewer={} stage={} logout={}", ROLE, stage, ++logouts);
	}

	private record Region(double x, double y, double w, double h) {
		boolean contains(double u, double v) {
			return Math.abs(x - u) <= w && Math.abs(y - v) <= h;
		}
	}

	private static Region region(Minecraft mc, double x, double height, double z, double width) {
		var mid = new net.minecraft.world.phys.Vec3(x, mc.player.getY() + height, z);
		var center = mc.gameRenderer.projectPointToScreen(mid);
		var upper = mc.gameRenderer.projectPointToScreen(mid.add(0, .84, 0));
		var side = mc.gameRenderer.projectPointToScreen(mid.add(width, 0, 0));
		return new Region(center.x, center.y, Math.abs(side.x - center.x), Math.abs(upper.y - center.y));
	}

	private void observe(Minecraft mc) {
		// Read a few regions, retaining only counts. Never save a screenshot of a session asset.
		reading = true;
		var a = region(mc, -1.5, .92, 4.8, .74);
		var bellB = region(mc, 2.5, .92, 4.8, .74);
		var c = region(mc, .5, .8, 4.8, .65);
		var stand = region(mc, .5, .49, 3.5, 1.6);
		Screenshot.takeScreenshot(mc.getMainRenderTarget(), image -> {
			try (image) {
				int cyan = 0, rose = 0, jade = 0;
				left = right = center = steel = 0;
				for (int y = 0; y < image.getHeight() * 9 / 10; ++y) {
					for (int x = 0; x < image.getWidth(); ++x) {
						int color = image.getPixel(x, y);
						int r = ARGB.red(color), g = ARGB.green(color), b = ARGB.blue(color);
						double u = (x + .5) * 2 / image.getWidth() - 1;
						double v = 1 - (y + .5) * 2 / image.getHeight();
						if (g > 60 && b > 75 && r * 3 < g * 2 && b * 10 > g * 8) {
							cyan++;
							if (a.contains(u, v)) left++;
							if (bellB.contains(u, v)) right++;
						}
						if (r > 75 && r > g*2 && b > g*1.55 && b < r*.92) {
							rose++;
							if (c.contains(u, v)) center++;
						}
						if (g > 65 && r * 3 < g * 2 && b * 10 > g * 5 && b * 10 < g * 9) {
							jade++;
							if (stand.contains(u, v)) steel++;
						}
					}
				}
				sample = "cyan=" + cyan + " rose=" + rose + " jade=" + jade + " regions=" + left + "/" + right + "/" + center + "/" + steel;
			}
		});
	}

	// YSM is optional in the basic two-viewer test. Query the actual draw for this maid,
	// not a global counter that can also include the player or a different entity.
	private boolean localMaid(Minecraft mc) {
		try {
			if (drawn == null) drawn = Class.forName("com.elfmcys.ysm.client.render.gpu.PlayerModels")
					.getMethod("localActorDrawn", java.util.UUID.class);
			var nearby = mc.level.getEntitiesOfClass(EntityMaid.class, mc.player.getBoundingBox().inflate(10));
			if (nearby.size() != 1 || !nearby.getFirst().isYsmModel()) return false;
			return (boolean) drawn.invoke(null, nearby.getFirst().getUUID());
		} catch (ReflectiveOperationException error) {
			throw new AssertionError("Expected YSM-AIC in this scenario", error);
		}
	}

	boolean frame(Minecraft mc) {
		if (!has("stage." + stage)) return false;
		seen = true;
		var bell = bell();
		var maid = MaidGeometry.skinStats();
		var blade = BladeGeometry.skinStats();
		long d = INDIRECT ? bell.indirect : IRIS ? bell.host : bell.gpu;
		if (INDIRECT) {
			if (bell.host != 0 || bell.gpu != 0) throw new AssertionError("Unexpected session fallback " + bell);
		} else check(bell.indirect == 0 && bell.shadows == 0, "Unexpected session indirect path");
		long maidWorld = MaidGeometry.worldStats().session();
		long bladeWorld = BladeGeometry.worldStats().session();
		long m = INDIRECT ? maidWorld : IRIS ? maid.host() : maid.gpu();
		// Stage 1 is the local first-person hand. Foil and glow remain separate at all stages.
		long b = INDIRECT && stage != 1 ? bladeWorld : IRIS ? blade.host() : blade.gpu();
		if (!INDIRECT) check(maidWorld == 0 && bladeWorld == 0, "Unexpected world submission");
		if (frames++ == 0) {
			// In the shared camera the local YSM maid also contributes green pixels to
			// the stand region. Isolate the blade with a second, same-rig control.
			if (A && stage == 13 && INDIRECT && Boolean.getBoolean("actor.checkWorld")) {
				ActorViewer.hiddenStandCommands = 0;
				ActorViewer.hiddenGlowLayers = 0;
				ActorViewer.hideStandGlow = true;
				ActorViewer.hideSessionStand = true;
			}
			began = System.nanoTime();
			lastBell = d;
			lastShadow = bell.shadows;
			lastMaid = m;
			lastBlade = b;
			oldBellMismatch = bell.incompatible;
			oldMaidMismatch = maid.incompatible();
			oldBladeMismatch = blade.unmatched();
			LOG.info("ACTOR_BEGIN {} {}", ROLE, stage);
		}
		if (System.nanoTime() - began > (stage == 8 ? 90_000_000_000L : 25_000_000_000L)) {
			throw new AssertionError("Timeout " + ROLE + " stage=" + stage + " bell=" + bell + " maid=" + maid
					+ " blade=" + blade + " bytes=" + Traffic.bytes + " references=" + Traffic.references);
		}
		if (!A) {
			check(d == 0 && bell.shadows == 0 && maidWorld == 0 && bladeWorld == 0
					&& maid.gpu() == 0 && blade.gpu() == 0 && maid.host() == 0 && blade.host() == 0, "B drew a protected actor");
			check(Traffic.models.get() == 0 && Traffic.references.get() == 0 && Traffic.bytes.get() == 0,
					"B received protected data");
			nothing();
		}
		boolean granted = A && stage != 0 && stage != 6 && stage != 9;
		boolean mismatch = stage == 12;
		if (stage == 8 && A) {
			if (reload == null) reload = mc.reloadResourcePacks();
			if (!reload.isDone()) return false;
			reload.join();
		}
		if (granted) {
			boolean ready = bell.residency.targets() == BELLS - (stage == 5 ? 1 : 0)
					&& bell.residency.models() == 1 && maid.residency().targets() == 1 && blade.residency().targets() == 1
					&& (mismatch
						? bell.incompatible > oldBellMismatch && maid.incompatible() > oldMaidMismatch && blade.unmatched() > oldBladeMismatch
						: d > lastBell && m > lastMaid && b > lastBlade && (!INDIRECT || !IRIS || bell.shadows > lastShadow));
			if (mismatch && ready) {
				if (stable == 0 || d != lastBell || m != lastMaid || b != lastBlade || bell.shadows != lastShadow) {
					lastBell = d;
					lastShadow = bell.shadows;
					lastMaid = m;
					lastBlade = b;
					stable = 0;
				}
			}
			if (!ready) {
				settled = captured = 0;
				if (frames % 120 == 0) {
					var p = mc.player;
					var entities = new java.util.ArrayList<String>();
					var camera = mc.gameRenderer.getMainCamera();
					for (var entity : mc.level.entitiesForRendering()) {
						if (entity.hasCustomName() || entity instanceof net.minecraft.world.entity.decoration.ItemFrame)
							entities.add(entity.getName().getString() + "@" + entity.position()
									+ "/" + mc.levelRenderer.isSectionCompiledAndVisible(entity.blockPosition())
									+ "/" + camera.getCullFrustum().isVisible(entity.getBoundingBox()));
					}
					LOG.info("ACTOR_VIEW camera={} sections={} living={} shadows={}", camera.position(), mc.levelRenderer.countRenderedSections(), bodies, shadows);
					LOG.info("ACTOR_WAIT stage={} camera={} yaw={} pitch={} bodies={} chunks={} progress={}/{}/{}",
							stage, p.position(), p.getYRot(), p.getXRot(), entities, mc.level.getChunkSource().getLoadedChunksCount(), d,m,b);
				}
				return false;
			}
			check(Traffic.materials.get() == (LEGACY ? 0 : Traffic.models.get()), "Unexpected material count on the wire");
			if (stage == 1) {
				check(Traffic.models.get() == 3 && Traffic.references.get() == BELLS - 1, "Expected shared bell references");
				firstBytes = Traffic.bytes.get();
				check(firstBytes > 0, "Missing full model data");
			}
			if (stage == 4) check(blade.glow() > 0 && blade.foil() > 0, "Missing blade glow or foil");
		} else {
			if (!empty(bell.residency) || !empty(maid.residency()) || !empty(blade.residency())) return false;
			if (stage == 0) check(Traffic.bytes.get() == 0, "Data before authorization");
		}
		if (++stable < 12 || System.nanoTime() - began < 850_000_000L) return false;
		if (INDIRECT && !granted) {
			check(bell.residency.uploads() == bell.residency.releases(), "Retained session geometry");
			check(maid.residency().uploads() == maid.residency().releases()
					&& blade.residency().uploads() == blade.residency().releases(), "Retained session equipment");
			MaterialWitness.released();
		}
		if (A && !MaterialWitness.ready(stage)) return false;
		boolean checkMaid = Boolean.getBoolean("actor.ysmMaid")
				&& (stage == 0 || stage == 1 || stage == 9 || stage == 10 || stage == 11 || stage == 12 || stage == 13);
		boolean local = !granted || mismatch;
		if (checkMaid) {
			boolean drawn = localMaid(mc);
			if (local && !drawn) return false;
			check(!drawn || local, "Maid submitted YSM and the authorized session body together");
		}
		// Keep both captures away from the first frame of an ownership change and shader TAA history.
		if (A && stage >= 12) {
			mc.options.hideGui = true;
			if (++settled < 24 || (!reading && settled % 4 != 0)) return false;
		}
		if (!reading) observe(mc);
		if (sample == null) return false;
		if (A && stage >= 12) {
			captures[0][captured] = left;
			captures[1][captured] = right;
			captures[2][captured] = center;
			captures[3][captured] = steel;
			if (++captured < captures[0].length) {
				reading = false;
				sample = null;
				return false;
			}
			for (int[] values : captures) java.util.Arrays.sort(values);
			left = captures[0][2];
			right = captures[1][2];
			center = captures[2][2];
			steel = captures[3][2];
			LOG.info("ACTOR_MEDIAN stage={} left={} right={} center={} stand={} n={}", stage, left, right, center, steel, captured);
			captured = 0;
			if (ActorViewer.hideSessionStand) {
				check(ActorViewer.hiddenStandCommands > 0, "No matching stand command to isolate");
				if (ActorViewer.hideStandGlow) {
					check(ActorViewer.hiddenGlowLayers > 0, "No host glow to isolate");
					ActorViewer.hideStandGlow = false;
					hiddenSteel = steel;
				} else {
					glowSteel = steel;
					ActorViewer.hideSessionStand = false;
				}
				settled = 0;
				reading = false;
				sample = null;
				return false;
			}
		}
		if (checkMaid) LOG.info("ACTOR_MAID_BODY viewer={} stage={} source={}", ROLE, stage, local ? "YSM" : "session");
		// Compare the same fixed camera with the wrong rig and the restored rig. The original
		// maid is also pink. Its area can grow or shrink depending on pack tonemapping.
		if (A && stage == 12) {
			publicLeft = left;
			publicRight = right;
			publicCenter = center;
			publicSteel = steel;
		}
		if (A && stage == 13) {
			int maidChange = Math.abs(center - publicCenter);
			LOG.info("ACTOR_REGION_DELTA sheep={}/{} maid={} stand={}",
					left - publicLeft, right - publicRight, maidChange, steel - publicSteel);
			if (hiddenSteel >= 0) {
				LOG.info("ACTOR_STAND_CONTROL omitted={} glowLayers={} hidden={} glowOnly={} visible={} delta={}",
						ActorViewer.hiddenStandCommands, ActorViewer.hiddenGlowLayers, hiddenSteel, glowSteel, steel, steel - hiddenSteel);
				// The opaque sheath can mask the bright stripe or contribute more diffuse jade.
				check(steel >= hiddenSteel + 8 && Math.abs(steel - glowSteel) >= 8, "Stand indistinguishable from control");
			}
			check(left > publicLeft && right > publicRight && maidChange > 0 && steel >= publicSteel + 8,
					"Session models missing on screen after rig recovery: " + sample);
		}
		if (CROWD && granted && !mismatch) {
			check(Traffic.nodes > 0, "No session layout");
			int matrices = BELLS * Traffic.parts * 112;
			int inputs = Traffic.layoutBytes + BELLS * (112 + Traffic.nodes * 40);
			boolean dense = Boolean.getBoolean("actor.sessionJoints");
			check((inputs < matrices) == dense, "Fixture no longer exercises the expected cost decision");
			boolean expectedLocal = stage != 5 && dense;
			LOG.info("ACTOR_ADAPTIVE stage={} nodes={} layout={} fourInputs={} fourMatrices={} main={} shadow={}",
					stage, Traffic.nodes, Traffic.layoutBytes, inputs, matrices, Traffic.mainLocal, Traffic.shadowLocal);
			check(Traffic.mainLocal == expectedLocal && Traffic.shadowLocal == expectedLocal, "Unexpected session rig choice");
		}
		if (INDIRECT) LOG.info("ACTOR_SESSION_WORLD role={} stage={} sheep={} maid={} blade={}", ROLE, stage, d, maidWorld, bladeWorld);
		LOG.info("ACTOR_WIRE role={} stage={} full={} ref={} clear={} bytes={} draws={}/{}/{} {}",
				ROLE, stage, Traffic.models, Traffic.references, Traffic.removals, Traffic.bytes, d, m, b, sample);
		try {
			// Positive controls for the file-write audit, unrelated to the model or its digest.
			java.nio.file.Files.writeString(java.nio.file.Path.of("..", ROLE + ".receipt" + stage), "stage " + stage);
		} catch (java.io.IOException failure) {
			throw new java.io.UncheckedIOException(failure);
		}
		if (stage == 11) {
			if (A) check(logouts == 1 && Traffic.models.get() == beforeRejoin + 3
					&& Traffic.references.get() == beforeReferences + BELLS - 1 && Traffic.bytes.get() == beforeBytes + firstBytes,
					"Rejoin must start with a fresh dictionary");
		}
		if (A && mismatch) {
			LOG.info("ACTOR_RIG_FALLBACK viewer={} bell={} maid={} blade={} stable={}", ROLE,
					bell.incompatible - oldBellMismatch, maid.incompatible() - oldMaidMismatch, blade.unmatched() - oldBladeMismatch, stable);
		}
		if (stage == 13) {
			if (Boolean.getBoolean("actor.sessionSolve")) {
				check(Traffic.computed > 0, "Public rig never dispatched");
				boolean solve = Boolean.getBoolean("actor.sessionRig");
				if (A) {
					check(Traffic.rigs > 0 && (!IRIS || Traffic.rigShadows > 0), "No live session rig");
					check(Traffic.rigReleases >= 3, "Session rig not retired");
				} else check(Traffic.rigs == 0 && Traffic.rigShadows == 0 && Traffic.rigReleases == 0, "Session binding on B");
				if (A && !solve && !CROWD) check(Traffic.mixed > 0 && (!IRIS || Traffic.mixedShadows > 0), "Missing mixed output");
				if (!A || solve) check(Traffic.mixed == 0 && Traffic.mixedShadows == 0, "Unexpected session matrices");
				LOG.info("ACTOR_MIXED_PASS viewer={} computed={} mixed={} shadows={} rig={} rigShadows={} nodes={} releases={}",
						ROLE, Traffic.computed, Traffic.mixed, Traffic.mixedShadows, Traffic.rigs, Traffic.rigShadows, Traffic.nodes, Traffic.rigReleases);
			}
			LOG.info("ACTOR_PROTECTED_PASS {} {} {} {}", ROLE, bell, maid, blade);
			stage++;
			return true;
		}
		if (A && stage == 10) {
			check(Traffic.removals.get() >= 8 && Traffic.models.get() >= 9, "No reacquisition after revocation");
			beforeBytes = Traffic.bytes.get();
			beforeRejoin = Traffic.models.get();
			beforeReferences = Traffic.references.get();
			var connection = mc.getConnection().getConnection();
			port = ((java.net.InetSocketAddress)connection.getRemoteAddress()).getPort();
			mc.level.disconnect(ClientLevel.DEFAULT_QUIT_MESSAGE);
			mc.disconnectWithProgressScreen();
			check(!connection.isConnected(), "Old connection still alive");
			nothing();
			mc.setScreen(new TitleScreen());
			reconnectAt = System.nanoTime() + 1_000_000_000L;
		}
		signal("ok." + stage++ + "." + ROLE);
		frames = stable = settled = 0;
		reading = false;
		sample = null;
		return false;
	}
}
