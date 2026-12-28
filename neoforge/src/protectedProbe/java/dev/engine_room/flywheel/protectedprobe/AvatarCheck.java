package dev.engine_room.flywheel.protectedprobe;

import static org.lwjgl.opengl.GL33C.*;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import com.mojang.logging.LogUtils;

import dev.engine_room.flywheel.backend.gl.buffer.GlBuffer;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Test-only observations of a client-only YSM jar. Never select a local skin or retain model data. */
public final class AvatarCheck {
	private static final String MODELS = "com.elfmcys.ysm.client.render.gpu.PlayerModels";
	private static final List<Integer> buffers = new ArrayList<>();
	private static int vanilla, query, draws, samples, texture;
	private static long revision, closedRevision;
	private static int armFrames;
	private static boolean checkingArm, checkingSelector;
	private static CompletableFuture<Void> reload;
	private static String closeFailure;

	static void install() {
		NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Pre.class, event -> vanilla = draws = samples = 0);
	}

	public static void vanilla(int id) {
		if (!Probe.AVATAR) return;
		var player = Minecraft.getInstance().player;
		if (player != null && player.getId() == id) vanilla++;
	}

	public static void beginDraw() {
		if (!Probe.AVATAR) return;
		query = glGenQueries();
		glBeginQuery(GL_SAMPLES_PASSED, query);
	}

	public static void endDraw(boolean success) {
		if (!Probe.AVATAR) return;
		try {
			glEndQuery(GL_SAMPLES_PASSED);
			if (success) {
				samples += glGetQueryObjecti(query, GL_QUERY_RESULT);
				draws++;
			}
		} finally {
			glDeleteQueries(query);
			query = 0;
		}
	}

	private static Object state(String method) {
		try {
			return Class.forName(MODELS).getMethod(method).invoke(null);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("Missing YSM diagnostic " + method, e);
		}
	}

	private static Object field(Object owner, String name) {
		try {
			var member = (owner == null ? Class.forName(MODELS) : owner.getClass()).getDeclaredField(name);
			if (!member.trySetAccessible()) throw new AssertionError("Inaccessible YSM field " + name);
			return member.get(owner);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("Unexpected YSM field " + name, e);
		}
	}

	private static Object avatar() {
		var active = field(null, "active");
		if (field(active, "pack") != null) throw new AssertionError("Unexpected local YSM model");
		return field(field(active, "variants"), "avatar");
	}

	private static int buffer(Object part) {
		return ((GlBuffer) field(field(part, "mesh"), "vertices")).handle();
	}

	static boolean matches(Minecraft mc, boolean expected) {
		if (mc.player == null || mc.level == null || mc.getOverlay() != null) return false;
		if (checkingSelector) {
			if (mc.screen == null || !mc.screen.getClass().getName().equals("com.elfmcys.ysm.client.render.gpu.SkinSelector"))
				throw new AssertionError("Session-only selector unavailable");
			int redraws = (int) field(mc.screen, "redraws");
			if (redraws < 3) return false;
			var cards = (Object[]) field(mc.screen, "cards");
			if (cards[0] != null || cards[1] == null || (long) field(mc.screen, "revision") != revision)
				throw new AssertionError("Unexpected session preview");
			mc.screen.onClose();
			if (cards[1] != null) throw new AssertionError("Avatar preview retained after close");
			checkingSelector = false;
			LogUtils.getLogger().info("AVATAR_SELECTOR revision={} redraws={} released=true", revision, redraws);
			return false;
		}
		if (mc.screen != null) return false;
		if (checkingArm) {
			if (mc.options.getCameraType() != CameraType.FIRST_PERSON || !mc.player.getMainHandItem().isEmpty())
				throw new AssertionError("Expected first-person empty hand");
			if (draws != 1 || samples <= 0 || (boolean) state("sessionBodyDrawn")) {
				armFrames = 0;
				return false;
			}
			if (++armFrames < 30) return false;
			LogUtils.getLogger().info("AVATAR_ARM revision={} frames={} samples={}", revision, armFrames, samples);
			checkingArm = false;
			mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
			state("openSelector");
			checkingSelector = true;
			return false;
		}
		if (reload != null) {
			if (!reload.isDone()) return false;
			reload.join();
			reload = null;
			LogUtils.getLogger().info("AVATAR_RELOAD revision={} complete=true", revision);
		}
		if (ModList.get().isLoaded("tacz") || !ModList.get().isLoaded("ysm"))
			throw new AssertionError("Expected a YSM-only fixture");
		if (mc.options.getCameraType() != CameraType.THIRD_PERSON_FRONT) {
			mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
			return false;
		}
		if (!expected) {
			if ((boolean) state("sessionModelActive")) return false;
			released();
			return vanilla > 0 && draws == 0;
		}
		if (!(boolean) state("sessionBodyDrawn") || !(boolean) state("sessionModelActive")
				|| !"@session".equals(state("currentSkin")) || (long) state("sessionRevision") != Receipt.avatarRevision()
				|| vanilla != 0 || draws != 1 || samples <= 0) return false;
		var model = avatar();
		if (model == null || Receipt.avatarRevision() <= 0) throw new AssertionError("Missing live avatar");
		if (texture == 0) {
			if (Receipt.avatarRevision() <= revision) throw new AssertionError("Replayed avatar revision");
			revision = Receipt.avatarRevision();
			texture = (int) field(model, "texture");
			buffers.add(buffer(model));
			for (String name : List.of("leftArm", "rightArm")) {
				var arm = field(model, name);
				if (arm == null) throw new AssertionError("Missing Mare-io arm " + name);
				buffers.add(buffer(arm));
			}
			if (closedRevision == 0) {
				checkingArm = true;
				mc.options.setCameraType(CameraType.FIRST_PERSON);
			} else {
				// Keep the second grant installed through reload, then check identical resource handles.
				reload = mc.reloadResourcePacks();
			}
			return false;
		}
		if (revision != Receipt.avatarRevision() || texture != (int) field(model, "texture")
				|| buffers.getFirst() != buffer(model) || !glIsTexture(texture)
				|| buffers.stream().anyMatch(id -> !glIsBuffer(id)))
			throw new AssertionError("Missing or replaced live avatar resource");
		return true;
	}

	static void denied() {
		if (Minecraft.getInstance().player != null && (draws != 0 || (boolean) state("sessionModelActive")))
			throw new AssertionError("Unauthorized YSM installation");
	}

	public static void closed(Object model) {
		if (!Probe.AVATAR) return;
		int id = (int) field(model, "texture");
		boolean alive = glIsTexture(id);
		var liveBuffers = buffers.stream().filter(handle -> glIsBuffer(handle)).toList();
		if (id != texture || texture == 0 || closedRevision == revision || alive || !liveBuffers.isEmpty()) {
			closeFailure = "Unexpected close at revision " + revision + " previous=" + closedRevision
					+ " expectedTexture=" + texture + " actualTexture=" + id + " alive=" + alive + " buffers=" + liveBuffers;
		}
		closedRevision = revision;
	}

	static void released() {
		if (closeFailure != null) throw new AssertionError(closeFailure);
		if (revision != closedRevision) throw new AssertionError("Missing ModelPack.close for revision " + revision);
		if (avatar() != null || (boolean) state("sessionModelActive") || (long) state("sessionRevision") != 0
				|| !"".equals(state("currentSkin")))
			throw new AssertionError("YSM state survived clear or disconnect " + status() + " active="
					+ state("sessionModelActive") + " current=" + state("currentSkin") + " pack=" + (avatar() != null));
		if (texture != 0) {
			// Rendering the disconnect screen can already have reused names proven dead in closed().
			long reused = buffers.stream().filter(handle -> glIsBuffer(handle)).count();
			LogUtils.getLogger().info("AVATAR_RELEASE revision={} closedBuffers={} reusedBuffers={} reusedTexture={}",
					closedRevision, buffers.size(), reused, glIsTexture(texture));
		}
		texture = 0;
		buffers.clear();
	}

	static String status() {
		return "Avatar[revision=" + state("sessionRevision") + ",closed=" + closedRevision + ",vanilla=" + vanilla + ",draws=" + draws
				+ ",samples=" + samples + ",buffers=" + buffers.size() + "]";
	}
}
