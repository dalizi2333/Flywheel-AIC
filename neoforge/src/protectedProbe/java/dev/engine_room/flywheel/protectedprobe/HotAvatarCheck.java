package dev.engine_room.flywheel.protectedprobe;

import static dev.engine_room.flywheel.protectedprobe.AvatarCheck.*;
import static dev.engine_room.flywheel.protectedprobe.HotSwap.*;
import static dev.engine_room.flywheel.protectedprobe.SplitViews.C_ID;

import java.util.Map;

import com.mojang.logging.LogUtils;
import dev.engine_room.flywheel.api.skin.SkinAsset;
import dev.engine_room.flywheel.api.skin.SkinUpdate;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.neoforged.fml.ModList;

/** Audit every successful submission, including frames between the stable phase barriers. */
final class HotAvatarCheck {
	private static int installedPhase, expectedInstalls, gapFrames;
	private static long blockedRevision;
	private static boolean replacing;
	private static AssertionError failure;

	private static boolean starts(String role, int phase) {
		return visible(role, phase) != '-' && visible(role, phase) != visible(role, phase - 1);
	}

	private static int phaseOf(String role, int install) {
		for (int i = 1; i <= END; i++)
			if (starts(role, i) && --install == 0) return i;
		throw new AssertionError("Unexpected upload for " + role);
	}

	static void drawn(Object model, int installs) {
		if (failure != null) return;
		try {
			var role = Minecraft.getInstance().getUser().getName();
			int phase = phaseOf(role, installs);
			char expected = visible(role, phase);
			// A packet can arrive during a draw. Validate the revision published to YSM on this thread.
			long applied = (long) remote("remoteRevision", C_ID);
			if (applied <= blockedRevision) throw new AssertionError("Drawn expired bake " + applied);
			SplitAvatarCheck.checkUpload(model, digest(expected), expected == 'X', applied);
			remoteLive(model, applied);
			replacing = false;
			installedPhase = phase;
		} catch (AssertionError invalid) {
			// Preserve even a single stale frame if the renderer subsequently recovers.
			failure = invalid;
		}
	}

	static void closed() {
		replacing = installedPhase > 0 && installedPhase < END && starts(Probe.A, installedPhase + 1)
				&& Probe.A.equals(Minecraft.getInstance().getUser().getName());
		gapFrames = 0;
	}

	// Only count frames with a real vanilla submission of C, at most once per frame.
	static void vanillaFrame() {
		if (replacing) gapFrames++;
	}

	// Report only after the frame, outside YSM's audited submission stack.
	static void reportSwap(String role, int phase) {
		if (phase < 2 || visible(role, phase - 1) == '-' || !starts(role, phase)) return;
		if (installedPhase != phase || replacing) throw new AssertionError("Missing swap at " + phase);
		LogUtils.getLogger().info("HOT_SWAP_FRAME phase={} from={} to={} vanillaFrames={}",
				phase, visible(role, phase - 1), visible(role, phase), gapFrames);
	}

	private static boolean pending(Minecraft mc, int phase) {
		var others = SplitAvatarCheck.others();
		var entries = (Map<?, ?>) field(others, "entries");
		var entry = entries.get(C_ID);
		if (entry == null || entry != field(others, "working")) return false;
		var update = (SkinUpdate) field(entry, "update");
		var asset = (SkinAsset) field(entry, "asset");
		if (entries.size() != 1 || field(entry, "player") != mc.level.getEntity(C_ID) || field(entry, "model") != null
				|| !asset.digest().equals(digest(selected(Probe.A, phase))) || update.base() != asset.palette()
				|| !SplitViews.TARGET.equals(update.target()) || update.revision() != Receipt.avatarRevision()
				|| !((Map<?, ?>) field(others, "uploads")).isEmpty() || (long) field(others, "resident") != 0)
			throw new AssertionError("Expected a pending bake without uploaded resources at " + phase);
		blockedRevision = update.revision();
		return true;
	}

	static boolean matches(Minecraft mc, String role, int phase) {
		if (failure != null) throw failure;
		if (mc.player == null || mc.level == null || mc.screen != null || mc.getOverlay() != null) return false;
		if (mc.options.getCameraType() != CameraType.FIRST_PERSON || ModList.get().isLoaded("tacz") || !ModList.get().isLoaded("ysm"))
			throw new AssertionError("Expected first person and YSM only");
		checkLocal();
		boolean expected = visible(role, phase) != '-';
		expectedInstalls = 0;
		for (int i = 1; i <= phase; i++) if (starts(role, i)) expectedInstalls++;
		if (!SplitAvatarCheck.lifetime(expectedInstalls, expectedInstalls - (expected ? 1 : 0))) return false;
		if (Probe.C.equals(role)) {
			released();
			return splitFrame(3, 0, false);
		}
		if (mc.level.getEntity(C_ID) == null || !splitFrame(expected ? 0 : 4, expected ? 4 : 0, expected)) return false;
		if (expected)
			return visible(role, installedPhase) == visible(role, phase) && (boolean) remote("remoteBodyDrawn", C_ID)
					&& (boolean) remote("remoteModelActive", C_ID) && (long) remote("remoteRevision", C_ID) == Receipt.avatarRevision();
		if ((boolean) remote("remoteModelActive", C_ID) || (long) remote("remoteRevision", C_ID) != 0) return false;
		if (Probe.A.equals(role) && held(phase)) {
			AvatarCheck.released();
			return pending(mc, phase);
		}
		// Network decode may precede the queued removal of a still-pending entry.
		if (!((Map<?, ?>) field(SplitAvatarCheck.others(), "entries")).isEmpty()) return false;
		released();
		return true;
	}

	static void released() {
		if (failure != null) throw failure;
		SplitAvatarCheck.released(expectedInstalls);
	}

	static String status() {
		return SplitAvatarCheck.status() + " Hot[installedAt=" + installedPhase + ",blockedThrough=" + blockedRevision + "]";
	}
}
