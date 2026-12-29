package dev.engine_room.flywheel.protectedprobe;

import static dev.engine_room.flywheel.protectedprobe.Probe.*;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.util.concurrent.TimeUnit;

import com.mojang.logging.LogUtils;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.Connection;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;

/** One JVM per viewer for the entire S1 -> S2 -> S1 trip, including all receipt counters. */
final class ClusterClient {
	private final int primary = Integer.parseInt(read("primary.port"));
	private final int secondary = Integer.parseInt(read("secondary.port"));
	private String role;
	private Connection connection;
	private int phase, frames;
	private long started, lastLog;
	private boolean busy, acknowledged, detached, finished;

	ClusterClient() {
		// These two windows are unattended. A key held across the reconnect screen must
		// not walk a player out of the calibrated hand / world view.
		NeoForge.EVENT_BUS.addListener(ClientTickEvent.Pre.class, event -> {
			var mc = Minecraft.getInstance();
			if (mc.player == null) return;
			var keys = mc.options;
			keys.keyUp.setDown(false);
			keys.keyDown.setDown(false);
			keys.keyLeft.setDown(false);
			keys.keyRight.setDown(false);
			keys.keyJump.setDown(false);
			keys.keyShift.setDown(false);
		});
		NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Post.class, event -> {
			// Disconnect and ConnectScreen can render nested frames.
			if (busy || finished) return;
			busy = true;
			var mc = Minecraft.getInstance();
			try {
				step(mc);
			} catch (Exception | AssertionError error) {
				finished = true;
				fail(role == null ? "client" : role, error);
				mc.stop();
			} finally {
				busy = false;
			}
		});
	}

	private int port() {
		return phase >= 3 && phase <= 5 ? secondary : primary;
	}

	private void step(Minecraft mc) throws IOException {
		if (role == null) {
			role = mc.getUser().getName();
			if (!A.equals(role) && !B.equals(role)) throw new AssertionError("Unknown client");
			if (primary == secondary || System.getenv("FW_PG_HOST") != null || System.getenv("FW_PG_PASSWORD") != null
					|| System.getenv("FW_PROBE_INVENTORY") != null || System.getenv("SETUP_WRITER") != null)
				throw new AssertionError("Non-isolated cluster fixture");
		}
		boolean first = A.equals(role);
		if (!first) {
			Receipt.assertEmpty();
			GunCheck.neverMounted();
			if (HANDOFF_AVATAR) AvatarCheck.denied();
		}
		if (detached) {
			if (mc.level != null || mc.player != null || mc.getConnection() != null || connection.isConnected())
				throw new AssertionError("Previous session survived disconnect");
			released();
			if (mc.getOverlay() != null || !(mc.screen instanceof TitleScreen parent)
					|| !has("connect" + phase)) return;
			detached = false;
			var data = new ServerData("Flywheel probe", "127.0.0.1:" + port(), ServerData.Type.OTHER);
			ConnectScreen.startConnecting(parent, mc, new ServerAddress("127.0.0.1", port()), data, false, null);
			connection = null;
			return;
		}
		// Only the shared realm grants the whole pickup interval. Include the frames
		// between server checkpoints. The isolated realm starts with a denied hand.
		boolean moving = HANDOFF && SHADERS && first && !REALMS && phase >= 3 && phase <= 5;
		if (moving && GunCheck.transfer != null && mc.level != null && mc.player != null) GunCheck.observeTransfer(mc);
		if (acknowledged) {
			if (!has("next" + phase)) return;
			if (phase == 2 || phase == 5 || phase == LAST) {
				// Avoid a legitimate observer clear if the holder logs out first.
				if (!first && !has("leftA" + phase)) return;
				if (!received(first)) throw new AssertionError("Late payload before disconnect");
				mc.level.disconnect(ClientLevel.DEFAULT_QUIT_MESSAGE);
				mc.disconnectWithProgressScreen();
				released();
				if (connection.isConnected() || !received(first))
					throw new AssertionError("Unexpected connection state on departure");
				LogUtils.getLogger().info("CLUSTER_RELEASE {} phase={} port={} models={} clears={}",
						role, phase, port(), Receipt.models(), Receipt.clears());
				if (phase == LAST) {
					finished = true;
					mark(role + ".pass");
					mc.stop();
					return;
				}
				mc.setScreen(new TitleScreen());
				detached = true;
				mark(role + ".left" + phase);
			}
			phase++;
			frames = 0;
			acknowledged = false;
			return;
		}
		if (mc.getConnection() == null || mc.level == null || mc.player == null || !has("phase" + phase)) return;
		var active = mc.getConnection().getConnection();
		if (connection == null) connection = active;
		if (connection != active || !active.isConnected() || !(active.getRemoteAddress() instanceof InetSocketAddress peer)
				|| !peer.getAddress().isLoopbackAddress() || peer.getPort() != port())
			throw new AssertionError("Wrong active connection in phase " + phase);

		int mask = first ? MASK[phase] : 0;
		long now = System.nanoTime();
		if (!received(first) || !drawn(first, mask)) {
			frames = 0;
			if (now - lastLog > TimeUnit.SECONDS.toNanos(5)) {
				lastLog = now;
				LogUtils.getLogger().info("CLUSTER_WAIT {} phase={} X={} Y={} {} screen={}", role, phase,
						report(TARGET), OTHER != null ? report(OTHER) : "-", GunCheck.status()
								+ (HANDOFF_AVATAR ? " " + AvatarCheck.status() : ""), mc.screen);
			}
			return;
		}
		if (frames++ == 0) started = now;
		if (frames < 12 || now - started < TimeUnit.SECONDS.toNanos(2)) return;
		if (HANDOFF) {
			ColorwheelCheck.check(phase, true);
			PartCheck.report(role, view());
			if (moving) GunCheck.transfer.checkpoint(phase, frames);
			if (SHADERS && first) LogUtils.getLogger().info("HANDOFF_IRIS phase={} installed={} pack={}", phase, (mask & 1) != 0, read("shaderpack"));
			if (HANDOFF_AVATAR) LogUtils.getLogger().info("HANDOFF_AVATAR {} phase={} enabled={} {}", role, phase,
					(mask & 2) != 0, AvatarCheck.status());
		}
		String report = report(TARGET) + (OTHER != null ? " " + report(OTHER) : "");
		LogUtils.getLogger().info("CLUSTER_PHASE {} phase={} port={} mask={} X/Y={} {} {}", role, phase, port(), mask,
				report, GunCheck.status(), Receipt.codecStats());
		Files.writeString(DIR.resolve(role + ".receipt" + phase), report);
		mark(role + ".ack" + phase);
		acknowledged = true;
	}

	// Reuse the single-server checkpoints for A's hand, the live drop, and B's hand.
	private int view() {
		return phase < 4 ? 3 : phase == 4 ? 4 : 5;
	}

	private boolean drawn(boolean first, int mask) {
		if (TWO_GUNS) return GunCheck.clusterMatches(first, mask);
		boolean installed = (mask & 1) != 0;
		if (!SlotCheck.matches(role, view(), TARGET, installed)) return false;
		if (HANDOFF_AVATAR) {
			boolean body = (mask & 2) != 0;
			HandoffAvatarCheck.healthy();
			if (!AvatarCheck.remoteMatches(body, false)) return false;
			HandoffAvatarCheck.check(body);
			if (body && SHADERS && !AvatarFrame.verify(phase)) return false;
		}
		if (first && SHADERS) {
			if (!GunCheck.handoffShader(view(), installed)) return false;
			if (!REALMS && phase >= 3 && phase <= 5 && !GunCheck.transfer.matches(phase)) return false;
		} else if (!GunCheck.matches(installed && view() == 3, installed)
				|| !GunCheck.worldMatches(first, view(), installed)) return false;
		if (!installed) GunCheck.released();
		return true;
	}

	private static void released() {
		if (TWO_GUNS) GunCheck.clusterReleased();
		else {
			GunCheck.released();
			SlotCheck.disconnect();
			if (HANDOFF_AVATAR) AvatarCheck.disconnected();
		}
	}

	private boolean received(boolean first) {
		if (!first) {
			Receipt.assertEmpty();
			return true;
		}
		return received(TARGET, 1) && (OTHER == null || received(OTHER, 2));
	}

	private boolean received(Identifier key, int bit) {
		int models = 0, clears = 0;
		for (int i = 0; i <= phase; i++) {
			int previous = i == 0 || i == 3 || i == 6 ? 0 : MASK[i - 1];
			if (((previous ^ MASK[i]) & bit) == 0) continue;
			if ((MASK[i] & bit) != 0) models++;
			else clears++;
		}
		if (Receipt.models(key) > models || Receipt.clears(key) > clears || Receipt.references(key) != 0)
			throw new AssertionError("Unexpected delivery for " + key + " in phase " + phase);
		return Receipt.models(key) == models && Receipt.clears(key) == clears;
	}

	private static String report(Identifier key) {
		return Receipt.bytes(key) + " " + Receipt.digest(key);
	}
}
