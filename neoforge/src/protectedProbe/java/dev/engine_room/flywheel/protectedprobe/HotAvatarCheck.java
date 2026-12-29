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
	private static int installedPhase, expectedInstalls;
	private static int watchedSwap, gapFrames, oldFrames, newFrames;
	private static int watchedHold, retainedFrames, fallbackFrames;
	private static long firstRetained, lastRetained;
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
		replacing = watchedSwap != 0;
	}

	// Only count frames with a real vanilla submission of C, at most once per frame.
	static void vanillaFrame() {
		if (watchedSwap != 0) gapFrames++;
	}

	// Called on every Post before the client checks receipts or phase barriers. Watch from the
	// previous stable view through the first new draw and settling, even if close and upload coincide.
	static void afterFrame(Minecraft mc, String role) {
		if (!Probe.A.equals(role) || watchedSwap == 0 && watchedHold == 0) return;
		if (failure != null) throw failure;
		if (gapFrames != 0) throw new AssertionError("Vanilla C submitted during swap " + watchedSwap);
		if (mc.level == null || mc.player == null || mc.screen != null || mc.getOverlay() != null
				|| mc.level.getEntity(C_ID) == null) return;
		if (watchedHold != 0) {
			heldFrame(mc, watchedHold);
			return;
		}
		if (!splitFrame(0, 4, true) || !(boolean) remote("remoteBodyDrawn", C_ID))
			throw new AssertionError("Expected one visible C draw during swap " + watchedSwap + " " + status());
		if (installedPhase == watchedSwap) newFrames++;
		else if (installedPhase == watchedSwap - 1 && newFrames == 0) oldFrames++;
		else throw new AssertionError("Unexpected C installation during swap " + watchedSwap + " " + status());
	}

	// A decoded packet can arrive mid-frame. Start at the first render with the new Flywheel binding,
	// even if YSM still reports the old visible entry while the replacement is being prepared.
	private static void heldFrame(Minecraft mc, int phase) {
		var active = SharedResidency.activeAvatar(SplitViews.TARGET);
		if (retainedFrames == 0 && fallbackFrames == 0 && active.digest().equals(digest(selected(Probe.A, phase - 1)))) return;
		var working = field(SplitAvatarCheck.others(), "working");
		if (!active.digest().equals(digest(selected(Probe.A, phase))) || working == null || field(working, "asset") != active
				|| field(working, "player") != mc.level.getEntity(C_ID) || field(working, "model") != null)
			throw new AssertionError("Expected the published avatar in the bake queue at " + phase);
		var update = (SkinUpdate) field(working, "update");
		if (!SplitViews.TARGET.equals(update.target()) || update.base() != active.palette()
				|| update.revision() != Receipt.avatarRevision())
			throw new AssertionError("Pending revision does not match the delivered model at " + phase);
		if ((boolean) remote("remoteModelActive", C_ID)) {
			if (phase == 4 || fallbackFrames != 0 || ++retainedFrames > 3)
				throw new AssertionError("Ineligible old avatar retained at " + phase + " " + status());
			if (installedPhase != phase - 1 || (long) remote("remoteRevision", C_ID) >= update.revision()
					|| !splitFrame(0, 4, true) || !(boolean) remote("remoteBodyDrawn", C_ID))
				throw new AssertionError("Expected one visible previous body at " + phase + " " + status());
			lastRetained = System.nanoTime();
			if (retainedFrames == 1) firstRetained = lastRetained;
		} else {
			if (!splitFrame(4, 0, false) || (boolean) remote("remoteBodyDrawn", C_ID)
					|| (long) remote("remoteRevision", C_ID) != 0 || !pending(mc, phase))
				throw new AssertionError("Expected vanilla C while the replacement is pending at " + phase + " " + status());
			fallbackFrames++;
		}
	}

	static void reportSwap(String role, int phase) {
		if (!Probe.A.equals(role)) return;
		if (watchedSwap != 0) {
			if (watchedSwap != phase || installedPhase != phase || replacing || gapFrames != 0 || newFrames == 0)
				throw new AssertionError("Missing or interrupted swap at " + phase + " " + status());
			LogUtils.getLogger().info("HOT_SWAP_FRAME phase={} from={} to={} vanillaFrames={} oldFrames={} newFrames={}",
					phase, visible(role, phase - 1), visible(role, phase), gapFrames, oldFrames, newFrames);
		}
		if (watchedHold != 0) {
			if (watchedHold != phase || fallbackFrames == 0 || (phase == 4 ? retainedFrames != 0 : retainedFrames < 1))
				throw new AssertionError("Unexpected held frames at " + phase + " retained=" + retainedFrames + " fallback=" + fallbackFrames);
			LogUtils.getLogger().info("HOT_HELD_FRAME phase={} previousAuthorized={} retainedFrames={} retainedSpanMs={} vanillaFrames={}",
					phase, phase != 4, retainedFrames, (lastRetained - firstRetained) / 1e6, fallbackFrames);
		}
		watchedSwap = phase < END && visible(role, phase) != '-' && starts(role, phase + 1) ? phase + 1 : 0;
		watchedHold = held(phase + 1) ? phase + 1 : 0;
		retainedFrames = fallbackFrames = 0;
		firstRetained = lastRetained = 0;
		gapFrames = oldFrames = newFrames = 0;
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
				|| pool(others).uploads() != 0 || pool(others).instances() != 0 || pool(others).bytes() != 0)
			throw new AssertionError("Expected a pending bake without uploaded resources at " + phase);
		blockedRevision = update.revision();
		return true;
	}

	static boolean matches(Minecraft mc, String role, int phase) {
		if (failure != null) throw failure;
		if (mc.player == null || mc.level == null || mc.screen != null || mc.getOverlay() != null) return false;
		if (mc.options.getCameraType() != CameraType.FIRST_PERSON || ModList.get().isLoaded("tacz") || !ModList.get().isLoaded("ysm_aic"))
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
