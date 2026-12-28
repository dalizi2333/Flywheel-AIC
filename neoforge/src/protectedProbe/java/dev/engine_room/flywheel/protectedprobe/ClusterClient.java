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
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;

/** One JVM per viewer for the entire S1 -> S2 -> S1 trip, including all receipt counters. */
final class ClusterClient {
	private static final int[] INSTALL_X = REALMS ? new int[]{1, 1, 2, 2, 3, 3, 4, 4} : new int[]{1, 1, 2, 3, 3, 3, 3, 4};
	private static final int[] INSTALL_Y = REALMS ? new int[]{1, 1, 1, 1, 1, 1, 2, 2} : new int[]{1, 1, 1, 1, 2, 2, 3, 3};
	private static final int[] CLEAR_X = REALMS ? new int[]{0, 1, 1, 1, 1, 2, 2, 3} : new int[]{0, 1, 1, 1, 1, 2, 2, 2};
	private final int primary = Integer.parseInt(read("primary.port"));
	private final int secondary = Integer.parseInt(read("secondary.port"));
	private String role;
	private Connection connection;
	private int phase, frames;
	private long started, lastLog;
	private boolean busy, acknowledged, detached, finished;

	ClusterClient() {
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
			if (primary == secondary || System.getenv("FW_PG_HOST") != null || System.getenv("FW_PG_PASSWORD") != null)
				throw new AssertionError("Non-isolated cluster fixture");
		}
		boolean first = A.equals(role);
		if (!first) {
			Receipt.assertEmpty();
			GunCheck.neverMounted();
		}
		if (detached) {
			if (mc.level != null || mc.player != null || mc.getConnection() != null || connection.isConnected())
				throw new AssertionError("Previous session survived disconnect");
			GunCheck.clusterReleased();
			if (mc.getOverlay() != null || !(mc.screen instanceof TitleScreen parent)
					|| !has("connect" + phase)) return;
			detached = false;
			var data = new ServerData("Flywheel probe", "127.0.0.1:" + port(), ServerData.Type.OTHER);
			ConnectScreen.startConnecting(parent, mc, new ServerAddress("127.0.0.1", port()), data, false, null);
			connection = null;
			return;
		}
		if (acknowledged) {
			if (!has("next" + phase)) return;
			if (phase == 2 || phase == 5 || phase == LAST) {
				// Avoid a legitimate observer clear if the holder logs out first.
				if (!first && !has("leftA" + phase)) return;
				if (!received(first)) throw new AssertionError("Late payload before disconnect");
				mc.level.disconnect(ClientLevel.DEFAULT_QUIT_MESSAGE);
				mc.disconnectWithProgressScreen();
				GunCheck.clusterReleased();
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
		if (!received(first) || !GunCheck.clusterMatches(first, mask)) {
			frames = 0;
			if (now - lastLog > TimeUnit.SECONDS.toNanos(5)) {
				lastLog = now;
				LogUtils.getLogger().info("CLUSTER_WAIT {} phase={} X={} Y={} {} screen={}", role, phase,
						report(TARGET), report(OTHER), GunCheck.status(), mc.screen);
			}
			return;
		}
		if (frames++ == 0) started = now;
		if (frames < 12 || now - started < TimeUnit.SECONDS.toNanos(2)) return;
		String report = report(TARGET) + " " + report(OTHER);
		LogUtils.getLogger().info("CLUSTER_PHASE {} phase={} port={} mask={} X/Y={} {} {}", role, phase, port(), mask,
				report, GunCheck.status(), Receipt.codecStats());
		Files.writeString(DIR.resolve(role + ".receipt" + phase), report);
		mark(role + ".ack" + phase);
		acknowledged = true;
	}

	private boolean received(boolean first) {
		if (!first) {
			Receipt.assertEmpty();
			return true;
		}
		if (Receipt.models(TARGET) > INSTALL_X[phase] || Receipt.clears(TARGET) > CLEAR_X[phase]
				|| Receipt.models(OTHER) > INSTALL_Y[phase] || Receipt.clears(OTHER) != 0)
			throw new AssertionError("Unexpected per-instance delivery in phase " + phase);
		return Receipt.models(TARGET) == INSTALL_X[phase] && Receipt.clears(TARGET) == CLEAR_X[phase]
				&& Receipt.models(OTHER) == INSTALL_Y[phase];
	}

	private static String report(Identifier key) {
		return Receipt.bytes(key) + " " + Receipt.digest(key);
	}
}
