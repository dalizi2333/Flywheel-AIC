package dev.engine_room.flywheel.protectedprobe;

import static dev.engine_room.flywheel.protectedprobe.AvatarCheck.*;
import static dev.engine_room.flywheel.protectedprobe.SplitViews.*;
import static org.lwjgl.opengl.GL33C.glIsBuffer;

import java.lang.ref.WeakReference;
import java.nio.ByteBuffer;
import java.util.Map;

import dev.engine_room.flywheel.api.skin.SkinAsset;
import dev.engine_room.flywheel.api.skin.SkinUpdate;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.neoforged.fml.ModList;

/** Two authorized views of C. Observe the upload actually submitted, without retaining model or pixel data. */
final class SplitAvatarCheck {
	private static WeakReference<Object> live;
	private static int installs, closes, solid, translucent, palette;
	private static long resident;
	private static String failure;

	static int vanillaBit(int id) {
		var mc = Minecraft.getInstance();
		if (mc.level == null || !(mc.level.getEntity(id) instanceof Player player) || player == mc.player) return 0;
		if (C_ID.equals(player.getUUID())) return 4;
		if (SharedAvatars.A_ID.equals(player.getUUID())) return 1;
		if (SharedAvatars.B_ID.equals(player.getUUID())) return 2;
		return 0;
	}

	static void drawn(Object mesh, ByteBuffer bones, Object inputs, int gpuPalette) {
		var model = remote("remoteModel", C_ID);
		if (model == null || field(model, "mesh") != mesh || field(model, "palette") != bones
				|| (int) field(inputs, "baseTexture") != (int) field(model, "texture")
				|| (int) field(field(model, "driver"), "palette") != gpuPalette || gpuPalette != 0 && !glIsBuffer(gpuPalette)) {
			failure = "Submission did not use C's mesh, texture and private pose";
			return;
		}
		if (live == null) {
			installs++;
			live = new WeakReference<>(model);
			palette = gpuPalette;
			solid = (int) field(mesh, "solidCount");
			translucent = (int) field(mesh, "translucentCount");
		} else if (live.get() != model || palette != gpuPalette) {
			failure = "Rebuilt C's model or pose without a new grant";
		}
		if (Probe.HOT) HotAvatarCheck.drawn(model, installs);
	}

	// AvatarCheck.closed also checks the GL texture and vertex buffer before their names can be reused.
	static void closed(Object model) {
		if (live == null || model != live.get() || (int) field(field(model, "shared"), "references") != 0
				|| palette != 0 && glIsBuffer(palette))
			failure = "Unexpected avatar close or leaked pose buffer";
		closes++;
		live = null;
		palette = 0;
		if (Probe.HOT) {
			solid = translucent = 0;
			resident = (long) field(others(), "resident");
		}
	}

	static Object others() {
		return field(field(field(null, "active"), "variants"), "others");
	}

	static void checkUpload(Object model, String expectedDigest, boolean mare, long applied) {
		var others = others();
		var entries = (Map<?, ?>) field(others, "entries");
		var uploads = (Map<?, ?>) field(others, "uploads");
		var entry = entries.get(C_ID);
		if (entry == null || entries.size() != 1 || uploads.size() != 1 || field(entry, "model") != model
				|| field(entry, "player") != Minecraft.getInstance().level.getEntity(C_ID))
			throw new AssertionError("Expected exactly one tracked installation for C");
		var asset = (SkinAsset) field(entry, "asset");
		var update = (SkinUpdate) field(entry, "update");
		var shared = field(model, "shared");
		var body = field(shared, "data");
		resident = (long) field(others, "resident");
		if (!asset.isAvatar() || !expectedDigest.equals(asset.digest()) || !TARGET.equals(update.target())
				|| update.revision() != applied || update.base() != asset.palette()
				|| update.base().width() != 128 || update.base().height() != 64
				|| uploads.get(asset.digest()) != shared || (int) field(shared, "references") != 1
				|| resident != (long) field(shared, "staticBytes") + (long) field(shared, "poseBytes")
				|| field(body, "mesh") != field(model, "mesh") || (int) field(body, "texture") != (int) field(model, "texture")
				|| (int) field(body, "textureWidth") != 128 || (int) field(body, "textureHeight") != 64
				|| (mare ? solid != 1596 || translucent != 96 : solid != 864 || translucent != 0))
			throw new AssertionError("Wrong avatar, geometry or material " + status());
	}

	static boolean lifetime(int expectedInstalls, int expectedCloses) {
		if (failure != null) throw new AssertionError(failure);
		if (installs > expectedInstalls || closes > expectedCloses) throw new AssertionError("Unexpected model lifetime " + status());
		return installs == expectedInstalls && closes == expectedCloses;
	}

	static boolean matches(Minecraft mc, String role, int phase) {
		if (mc.player == null || mc.level == null || mc.screen != null || mc.getOverlay() != null) return false;
		if (mc.options.getCameraType() != CameraType.FIRST_PERSON || ModList.get().isLoaded("tacz") || !ModList.get().isLoaded("ysm"))
			throw new AssertionError("Expected first person and YSM only");
		checkLocal();
		boolean expected = active(role, phase);
		var traffic = traffic(role, phase, false);
		if (!lifetime(traffic.models(), traffic.clears())) return false;
		if (Probe.C.equals(role)) {
			released();
			return splitFrame(phase == OFFLINE ? 1 : 3, phase == OFFLINE ? 2 : 0, false);
		}
		if (mc.level.getEntity(C_ID) == null || !splitFrame(expected ? 0 : 4, expected ? 4 : 0, expected)) return false;
		if (!expected) {
			released();
			return true;
		}
		var model = remote("remoteModel", C_ID);
		if (model == null || !(boolean) remote("remoteBodyDrawn", C_ID) || !(boolean) remote("remoteModelActive", C_ID)
				|| (long) remote("remoteRevision", C_ID) != Receipt.avatarRevision()) return false;
		checkUpload(model, digest(role), Probe.A.equals(role), Receipt.avatarRevision());
		return remoteLive(model, Receipt.avatarRevision());
	}

	static void released() {
		released(Receipt.models());
	}

	static void released(int expectedInstalls) {
		if (failure != null) throw new AssertionError(failure);
		AvatarCheck.released();
		var others = others();
		resident = (long) field(others, "resident");
		if (live != null || closes != installs || installs != expectedInstalls || resident != 0
				|| !((Map<?, ?>) field(others, "entries")).isEmpty() || !((Map<?, ?>) field(others, "uploads")).isEmpty()
				|| remote("remoteModel", C_ID) != null || (long) remote("remoteRevision", C_ID) != 0)
			throw new AssertionError("Retained unauthorized YSM state " + status());
	}

	static String status() {
		return AvatarCheck.status() + " Split[solid=" + solid + ",translucent=" + translucent + ",palette=" + palette
				+ ",bytes=" + resident + ",installs=" + installs + ",closes=" + closes + "]";
	}
}
