package dev.engine_room.flywheel.protectedprobe;

import static dev.engine_room.flywheel.protectedprobe.Probe.*;

import java.io.IOException;
import java.nio.file.Files;
import java.util.concurrent.TimeUnit;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Receipts are per JVM. B stays connected throughout both A restarts. */
@Mod(value = "flywheel_protected_probe", dist = Dist.CLIENT)
public final class ProtectedClient {
	private String role;
	private int phase, frames;
	private long started, lastLog;
	private boolean acknowledged, finished;

	public ProtectedClient() {
		GunCheck.install();
		NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Post.class, event -> {
			if (finished) return;
			var mc = Minecraft.getInstance();
			try {
				step(mc);
			} catch (Exception | AssertionError e) {
				finished = true;
				fail(role == null ? "client" : role, e);
				mc.stop();
			}
		});
	}

	private int expectedModels() {
		if (TRANSFER) return MODELS[phase];
		return phase == 0 || phase == REVOKED_LOGIN ? 0 : 1;
	}

	private int expectedClears() {
		if (TRANSFER) return CLEARS[phase];
		return expectedModels() > 0 && !active(phase) ? 1 : 0;
	}

	private void step(Minecraft mc) throws IOException {
		if (role == null) {
			role = mc.getUser().getName();
			if (!A.equals(role) && !B.equals(role)) throw new AssertionError("Unknown client");
			if (System.getenv("FW_PG_PASSWORD") != null || System.getenv("FW_PG_HOST") != null)
				throw new AssertionError("Client inherited database configuration");
			if (!TRANSFER && A.equals(role)) phase = has("detached" + GRANTED_LOGIN) ? GRANTED_LOGIN :
					has("detached" + REVOKED_LOGIN) ? REVOKED_LOGIN : 0;
		}
		boolean first = A.equals(role);
		if (!first) {
			Receipt.assertEmpty();
			GunCheck.neverMounted();
		}
		if (acknowledged) {
			if (!has("next" + phase)) return;
			boolean restart = !TRANSFER && first && (phase + 1 == REVOKED_LOGIN || phase + 1 == GRANTED_LOGIN);
			if (restart || phase == LAST) {
				// A hand mesh can be rebuilt during the disk scan. Capture the last live buffer.
				if (restart && phase + 1 == GRANTED_LOGIN && !GunCheck.matches(true, true)) return;
				if (first && (Receipt.models() != expectedModels() || Receipt.clears() != expectedClears()))
					throw new AssertionError("A received a late packet before exit");
				finished = true;
				mc.disconnectWithProgressScreen();
				GunCheck.released();
				if (!first) Receipt.assertEmpty();
				LogUtils.getLogger().info("PROTECTED_RELEASE_PASS {} phase={} {}", role, phase, GunCheck.status());
				mark(role + (restart ? ".restart" + (phase + 1) : ".pass"));
				mc.stop();
				return;
			}
			phase++;
			frames = 0;
			acknowledged = false;
		}
		if (first && (phase == 0 || !TRANSFER && phase == REVOKED_LOGIN)) GunCheck.neverMounted();
		if (!has("phase" + phase)) return;
		boolean installed = first && active(phase);
		boolean holding = installed && (!TRANSFER || phase == 1 || phase == 3);
		int models = first ? expectedModels() : 0;
		int clears = first ? expectedClears() : 0;
		if (Receipt.models() > models || Receipt.clears() > clears)
			throw new AssertionError("Unexpected payload at " + role + " phase " + phase);
		long now = System.nanoTime();
		if (Receipt.models() != models || Receipt.clears() != clears || !GunCheck.matches(holding, installed) ||
				(TRANSFER && !SlotCheck.matches(role, phase, TARGET)) ||
				(OBSERVERS && !GunCheck.worldMatches(first, phase, installed))) {
			frames = 0;
			if (now - lastLog > TimeUnit.SECONDS.toNanos(5)) {
				lastLog = now;
				LogUtils.getLogger().info("PROTECTED_WAIT {} phase={} models={} clears={} {} screen={}",
						role, phase, Receipt.models(), Receipt.clears(), GunCheck.status(), mc.screen);
			}
			return;
		}
		if (frames++ == 0) started = now;
		// Hold stable frames long enough for the server to check a fresh registry page.
		if (frames < 12 || now - started < TimeUnit.SECONDS.toNanos(2)) return;
		if (!installed) GunCheck.released();
		LogUtils.getLogger().info("PROTECTED_PHASE {} phase={} models={} bytes={} clears={} {}",
				role, phase, models, Receipt.bytes(), clears, GunCheck.status());
		Files.writeString(DIR.resolve(role + ".receipt" + phase), Receipt.bytes() + " " + Receipt.digest());
		mark(role + ".ack" + phase);
		acknowledged = true;
	}
}
