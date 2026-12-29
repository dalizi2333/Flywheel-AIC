package dev.engine_room.flywheel.protectedprobe;

import static dev.engine_room.flywheel.protectedprobe.AvatarCheck.*;
import static dev.engine_room.flywheel.protectedprobe.SharedAvatars.*;
import static org.lwjgl.opengl.GL33C.*;

import java.nio.ByteBuffer;
import java.util.Map;
import java.util.UUID;

import dev.engine_room.flywheel.backend.pose.GpuPose;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.neoforged.fml.ModList;

/** Test-only. Match each actual submission by its private palette, independent of draw and upload order. */
final class SharedAvatarCheck {
	private static final Actor B = new Actor(B_ID), C = new Actor(C_ID);
	private static final float[] sample = new float[1];
	private static int vanilla, texture, vertices, head, closes, retired;
	private static long resident;
	private static String failure;

	private static final class Actor {
		final UUID id;
		int samples, draws, palette;
		float pitchSin;

		Actor(UUID id) {
			this.id = id;
		}

		void reset() {
			draws = samples = palette = 0;
			pitchSin = Float.NaN;
		}

		boolean draw(Object mesh, ByteBuffer bones, int gpu, int passed) {
			var pack = remote("remoteModel", id);
			if (pack == null || field(pack, "palette") != bones) return false;
			var driver = field(pack, "driver");
			if (mesh != field(pack, "mesh") || gpu != (int) field(driver, "palette")
					|| gpu == 0 && GpuPose.supported() && !"cpu".equals(System.getProperty("ysm.gpu.pose")))
				throw new AssertionError("Unexpected YSM mesh or pose backend for " + id);
			int image = (int) field(pack, "texture");
			int vbo = buffer(pack);
			if (texture == 0) {
				texture = image;
				vertices = vbo;
				head = headIndex(pack);
			}
			if (image != texture || vbo != vertices || !glIsTexture(image) || !glIsBuffer(vbo))
				throw new AssertionError("Missing or duplicated static upload");
			draws++;
			samples += passed;
			palette = gpu;
			// A neutral Mare-io head has matrix column 2, row 1 equal to sin(host pitch).
			int offset = head * GpuPose.PALETTE_STRIDE + 9 * Float.BYTES;
			pitchSin = gpu == 0 ? bones.getFloat(offset) : readPose(gpu, offset);
			return true;
		}

		boolean matches(boolean expected, int count, float pitch) {
			var model = remote("remoteModel", id);
			if (expected != (model != null) || expected != (boolean) remote("remoteModelActive", id)
					|| expected != (boolean) remote("remoteBodyDrawn", id)
					|| expected != ((long) remote("remoteRevision", id) > 0)) return false;
			if (!expected) return draws == 0;
			return draws == 1 && samples > 0 && Math.abs(pitchSin - Math.sin(Math.toRadians(pitch))) < 0.06
					&& field(model, "leftArm") == null && field(model, "rightArm") == null
					&& sharedAsset(model).references() == count;
		}

		@Override
		public String toString() {
			return "[draws=" + draws + ",samples=" + samples + ",palette=" + palette + ",pitchSin=" + pitchSin + "]";
		}
	}

	private static int headIndex(Object pack) {
		var bones = (Object[]) field(field(pack, "model"), "bones");
		for (int i = 0; i < bones.length; i++)
			if ("HEAD".equals(((Enum<?>) field(bones[i], "joint")).name())) return i;
		throw new AssertionError("Missing Mare-io head");
	}

	// The compute dispatch includes GL_BUFFER_UPDATE_BARRIER_BIT. Read only this scalar during the draw borrow.
	private static float readPose(int palette, int offset) {
		if (!glIsBuffer(palette)) throw new AssertionError("Missing GPU pose palette");
		int previous = glGetInteger(GL_COPY_READ_BUFFER);
		try {
			glBindBuffer(GL_COPY_READ_BUFFER, palette);
			glGetBufferSubData(GL_COPY_READ_BUFFER, offset, sample);
			return sample[0];
		} finally {
			glBindBuffer(GL_COPY_READ_BUFFER, previous);
		}
	}

	static void beginFrame() {
		vanilla = 0;
		B.reset();
		C.reset();
	}

	static void vanilla(int id) {
		var mc = Minecraft.getInstance();
		if (mc.level == null || !(mc.level.getEntity(id) instanceof Player p) || p == mc.player) return;
		if (B_ID.equals(p.getUUID())) vanilla |= 1;
		if (C_ID.equals(p.getUUID())) vanilla |= 2;
		if (A_ID.equals(p.getUUID())) vanilla |= 4;
	}

	static void drawn(Object mesh, ByteBuffer bones, int gpu, int passed) {
		if (!B.draw(mesh, bones, gpu, passed) && !C.draw(mesh, bones, gpu, passed))
			failure = "Unattributed YSM submission";
	}

	// Inspect GL names immediately. The next allocation may recycle them, including on disconnect.
	static void closed(Object model) {
		int refs = sharedAsset(model).references();
		int pose = (int) field(field(model, "driver"), "palette");
		if (refs < 0 || refs > 1 || texture == 0 || texture != (int) field(model, "texture")
				|| glIsTexture(texture) != (refs == 1) || glIsBuffer(vertices) != (refs == 1)
				|| pose != 0 && glIsBuffer(pose))
			failure = "Wrong GL lifetime at close " + closes + " with " + refs + " static references";
		closes++;
		if (refs == 0) {
			retired++;
			texture = vertices = 0;
		}
	}

	private static void checkSharing() {
		var left = remote("remoteModel", B_ID);
		var right = remote("remoteModel", C_ID);
		var l = field(left, "driver");
		var r = field(right, "driver");
		if (left == right || field(left, "shared") != field(right, "shared")
				|| field(left, "mesh") != field(right, "mesh") || field(left, "model") != field(right, "model")
				|| field(left, "palette") == field(right, "palette") || l == r || field(l, "host") == field(r, "host")
				|| B.palette != 0 && (B.palette == C.palette || field(l, "solver") == field(r, "solver")))
			throw new AssertionError("Expected shared static resources and independent animation state");
	}

	private static int entries() {
		var others = field(field(field(null, "active"), "variants"), "others");
		var uploads = pool(others);
		resident = uploads.bytes();
		if (uploads.uploads() > 1) throw new AssertionError("Multiple uploads for the same avatar");
		long expected = 0;
		int active = 0;
		for (var entry : ((Map<?, ?>) field(others, "entries")).values()) {
			var model = field(entry, "model");
			if (model == null) continue;
			var shared = sharedAsset(model);
			if (active++ == 0) expected += shared.bytes();
			expected += (long) field(shared.gpu(), "poseBytes");
		}
		if (resident != expected || (uploads.uploads() == 0) != (resident == 0) || uploads.instances() != active)
			throw new AssertionError("Incorrect YSM GPU budget accounting");
		return ((Map<?, ?>) field(others, "entries")).size();
	}

	private static void checkLocal() {
		if (failure != null) throw new AssertionError(failure);
		if (avatar() != null || (boolean) state("sessionModelActive") || (long) state("sessionRevision") != 0
				|| !"".equals(state("currentSkin")) || (boolean) state("sessionBodyDrawn"))
			throw new AssertionError("Unexpected local avatar");
	}

	static boolean matches(Minecraft mc, String role, int phase) {
		if (mc.player == null || mc.level == null || mc.screen != null || mc.getOverlay() != null) return false;
		if (mc.options.getCameraType() != CameraType.FIRST_PERSON || ModList.get().isLoaded("tacz") || !ModList.get().isLoaded("ysm_aic"))
			throw new AssertionError("Expected first person and YSM only");
		checkLocal();
		boolean first = Probe.A.equals(role);
		int mask = first ? mask(phase) : 0;
		int count = Integer.bitCount(mask);
		if (!first && (entries() != 0 || B.draws != 0 || C.draws != 0 || closes != 0))
			throw new AssertionError("Unauthorized remote model on " + role);
		boolean away = phase == NETHER || phase == OFFLINE;
		if (first) {
			if (away == (mc.level.getEntity(B_ID) != null) || mc.level.getEntity(C_ID) == null) return false;
			if (vanilla != ((away ? 2 : 3) & ~mask)) return false;
		} else {
			boolean isolated = phase == NETHER && Probe.B.equals(role);
			if (isolated == (mc.level.getEntity(A_ID) != null) || isolated == ((vanilla & 4) != 0)) return false;
		}
		float pitch = phase == 4 || phase == 5 || phase == 9 || phase == OFFLINE ? 15 : -15;
		if (entries() != count || !B.matches((mask & 1) != 0, count, pitch)
				|| !C.matches((mask & 2) != 0, count, -pitch)) return false;
		if (mask == 3) checkSharing();
		var traffic = traffic(first ? phase : 0);
		return closes == traffic.clears() && retired == traffic.full() - (count > 0 ? 1 : 0)
				&& (texture != 0) == (count > 0);
	}

	static void released() {
		checkLocal();
		var traffic = traffic(Probe.A.equals(Minecraft.getInstance().getUser().getName()) ? END : 0);
		if (entries() != 0 || resident != 0 || texture != 0 || vertices != 0 || retired != traffic.full() || closes != traffic.full() + traffic.refs())
			throw new AssertionError("Shared avatar state survived disconnect " + status());
	}

	static String status() {
		return "Shared[vanilla=" + vanilla + ",texture=" + texture + ",vertices=" + vertices + ",bytes=" + resident + ",closes=" + closes
				+ ",retired=" + retired + ",B=" + B + ",C=" + C + "]";
	}
}
