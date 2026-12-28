package dev.engine_room.flywheel.protectedprobe;

import static dev.engine_room.flywheel.protectedprobe.AvatarCheck.field;
import static dev.engine_room.flywheel.protectedprobe.Probe.*;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import com.mojang.logging.LogUtils;
import dev.engine_room.flywheel.api.skin.SkinAsset;
import dev.engine_room.flywheel.api.skin.SkinUpdate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.Connection;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Keep the same YSM worker and client ledger through A's disconnect and login. */
final class HotSwapClient {
	private final int port = Integer.parseInt(read("primary.port"));
	private String role;
	private Connection connection;
	private int phase, frames, lastReleased = -1;
	private long started, lastLog;
	private boolean busy, acknowledged, detached, finished;

	HotSwapClient() {
		NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Post.class, event -> {
			if (busy || finished) return;
			busy = true;
			var mc = Minecraft.getInstance();
			try {
				step(mc);
			} catch (Exception | AssertionError e) {
				finished = true;
				BakeGate.abort();
				fail(role == null ? "client" : role, e);
				mc.stop();
			} finally {
				busy = false;
			}
		});
	}

	private void step(Minecraft mc) throws IOException {
		if (role == null) {
			role = mc.getUser().getName();
			if (!A.equals(role) && !B.equals(role) && !C.equals(role)) throw new AssertionError("Unknown client");
			if (System.getenv("FW_PG_HOST") != null || System.getenv("FW_PG_PASSWORD") != null)
				throw new AssertionError("Non-isolated client");
			Receipt.observeAs(role);
		}
		BakeGate.check();
		HotAvatarCheck.afterFrame(mc, role);
		if (C.equals(role)) Receipt.assertEmpty();
		if (detached) {
			if (mc.level != null || mc.player != null || mc.getConnection() != null || connection.isConnected()
					|| !BakeGate.blocked(phase - 1)) throw new AssertionError("Invalid state between sessions");
			HotAvatarCheck.released();
			SharedResidency.verify(0);
			if (mc.getOverlay() != null || !(mc.screen instanceof TitleScreen parent) || !has("connect" + phase)) return;
			detached = false;
			connection = null;
			var data = new ServerData("Flywheel probe", "127.0.0.1:" + port, ServerData.Type.OTHER);
			ConnectScreen.startConnecting(parent, mc, new ServerAddress("127.0.0.1", port), data, false, null);
			return;
		}
		if (acknowledged) {
			if (!has("next" + phase)) return;
			if (phase == LAST || A.equals(role) && phase + 1 == HotSwap.REJOIN) {
				if (phase != LAST && !has("leave" + phase)) return;
				if (C.equals(role) && (!has(A + ".pass") || !has(B + ".pass"))) return;
				mc.level.disconnect(ClientLevel.DEFAULT_QUIT_MESSAGE);
				mc.disconnectWithProgressScreen();
				HotAvatarCheck.released();
				SharedResidency.verify(0);
				if (connection.isConnected() || !received()) throw new AssertionError("Late delivery on departure");
				LogUtils.getLogger().info("HOT_RELEASE {} phase={} {} {}", role, phase, HotAvatarCheck.status(), BakeGate.status());
				if (phase == LAST) {
					finished = true;
					mark(role + ".pass");
					mc.stop();
					return;
				}
				mc.setScreen(new TitleScreen());
				detached = true;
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
				|| !peer.getAddress().isLoopbackAddress() || peer.getPort() != port)
			throw new AssertionError("Wrong connection at phase " + phase);
		long now = System.nanoTime();
		if (!received() || !settled() || !HotAvatarCheck.matches(mc, role, phase)) {
			frames = 0;
			if (now - lastLog > TimeUnit.SECONDS.toNanos(5)) {
				lastLog = now;
				LogUtils.getLogger().info("HOT_WAIT {} phase={} {} {} {} screen={}", role, phase, Receipt.hotTraffic(null),
						HotAvatarCheck.status(), BakeGate.status(), mc.screen);
			}
			return;
		}
		if (frames++ == 0) started = now;
		if (frames < 12 || now - started < TimeUnit.SECONDS.toNanos(2)) return;
		SharedResidency.verify(HotSwap.selected(role, phase) == '-' ? 0 : 1);
		HotAvatarCheck.reportSwap(role, phase);
		var observed = Receipt.hotTraffic(null);
		String report = observed.x() + " " + observed.y() + " " + Receipt.bytes() + " " + observed.clears();
		LogUtils.getLogger().info("HOT_PHASE {} phase={} traffic={} swaps={} {} {} {}", role, phase, report, Receipt.verifySwaps(role, phase, false),
				HotAvatarCheck.status(), BakeGate.status(), Receipt.codecStats());
		if (A.equals(role) && HotSwap.held(phase + 1))
			BakeGate.arm(phase + 1, HotSwap.digest(HotSwap.selected(role, phase + 1)));
		Files.writeString(DIR.resolve(role + ".receipt" + phase), report);
		mark(role + ".ack" + phase);
		acknowledged = true;
	}

	private boolean received() {
		var observed = Receipt.hotTraffic(null);
		var expected = HotSwap.traffic(role, phase);
		if (observed.x() > expected.x() || observed.y() > expected.y() || observed.clears() > expected.clears())
			throw new AssertionError("Unexpected deliveries at " + phase + " for " + role + ": " + observed);
		String digest = HotSwap.digest(HotSwap.selected(role, phase));
		return observed.equals(expected) && (digest == null || digest.equals(Receipt.digest()));
	}

	private boolean settled() {
		if (!A.equals(role)) return true;
		if (HotSwap.held(phase)) return BakeGate.blocked(phase);
		int previous = phase - 1;
		if (!HotSwap.held(previous)) return true;
		// Wait for the renderer to consume the replacement or revoke. Network decode alone is too early.
		if (lastReleased != previous) {
			var entries = (Map<?, ?>) field(SplitAvatarCheck.others(), "entries");
			String digest = HotSwap.digest(HotSwap.selected(role, phase));
			if (digest == null) {
				if (!entries.isEmpty()) return false;
				SharedResidency.verify(0);
			} else {
				var entry = entries.get(SplitViews.C_ID);
				if (entry == null || !digest.equals(((SkinAsset) field(entry, "asset")).digest())
						|| ((SkinUpdate) field(entry, "update")).revision() != Receipt.avatarRevision()) return false;
				if (field(entry, "model") != null) throw new AssertionError("New upload before retiring bake");
			}
			if (!BakeGate.blocked(previous)) throw new AssertionError("Lost stale bake before replacement");
			BakeGate.release(previous);
			lastReleased = previous;
		}
		return BakeGate.discarded(previous);
	}
}
