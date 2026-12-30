package dev.engine_room.flywheel.protectedprobe;

import static org.lwjgl.opengl.GL33C.*;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.logging.LogUtils;

import dev.engine_room.flywheel.api.asset.RenderAssets;
import dev.engine_room.flywheel.backend.gl.buffer.GlBuffer;
import dev.engine_room.flywheel.lib.util.ShadersModHelper;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.world.entity.player.Player;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Test-only observations of a client-only YSM jar. Never select a local skin or retain model data. */
public final class AvatarCheck {
	private static final String MODELS = "com.elfmcys.ysm.client.render.gpu.PlayerModels";
	private static final List<Integer> buffers = new ArrayList<>();
	private static int vanilla, query, draws, samples, texture;
	private static long revision, closedRevision;
	private static int armFrames;
	private static boolean checkingArm, checkingSelector, pack;
	private static CompletableFuture<Void> reload;
	private static String closeFailure;

	static void install() {
		if (Probe.HANDOFF_AVATAR && Probe.SHADERS)
			NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.AfterLevel.class, event -> AvatarFrame.composited());
		NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Pre.class, event -> {
			vanilla = draws = samples = 0;
			if (Probe.SHARED) SharedAvatarCheck.beginFrame();
		});
	}

	public static void vanilla(int id) {
		// Count the colour pass separately. Iris can also submit the host for a shadow map.
		if (Probe.SHADERS && ShadersModHelper.isRenderingShadowPass()) return;
		if (Probe.SPLIT || Probe.HOT) {
			int bit = SplitAvatarCheck.vanillaBit(id);
			if (Probe.HOT && bit == 4 && (vanilla & bit) == 0) HotAvatarCheck.vanillaFrame();
			vanilla |= bit;
			return;
		}
		if (Probe.SHARED) {
			SharedAvatarCheck.vanilla(id);
			return;
		}
		if (Probe.REMOTE_PAIR) {
			var mc = Minecraft.getInstance();
			if (mc.level != null && mc.level.getEntity(id) instanceof Player player
					&& player != mc.player && peer().equals(player.getUUID())) vanilla++;
			return;
		}
		if (!Probe.AVATAR) return;
		var player = Minecraft.getInstance().player;
		if (player != null && player.getId() == id) vanilla++;
	}

	public static void beginPack() {
		if (!Probe.SHADERS || !Probe.REMOTE_PAIR || ShadersModHelper.isRenderingShadowPass()) return;
		pack = true;
		beginDraw();
	}

	public static void endPack(AbstractTexture texture, int buffer, int count, int palette, ByteBuffer cpu) {
		if (!pack) return;
		try {
			var model = remote("remoteModel");
			if (model == null || buffer(model) != buffer || field(model, "palette") != cpu
					|| (int) field(field(model, "mesh"), "solidCount") != count
					|| (int) field(model, "texture") != ((GlTexture) texture.getTexture()).glId())
				throw new AssertionError("Wrong remote avatar mesh or material in entity pass");
			if (Probe.HANDOFF_AVATAR) HandoffAvatarCheck.bound(null);
			endDraw(true, field(model, "mesh"), cpu, null, palette);
		} finally {
			pack = false;
		}
	}

	public static void beginDraw() {
		if (!Probe.AVATAR && !Probe.REMOTE_PAIR) return;
		if (Probe.HANDOFF_AVATAR && Probe.SHADERS) {
			if (!pack) throw new AssertionError("Shader handoff took the post-composite fallback");
			AvatarFrame.begin();
		}
		query = glGenQueries();
		glBeginQuery(GL_SAMPLES_PASSED, query);
	}

	public static void endDraw(boolean success, Object mesh, ByteBuffer bones, Object inputs, int gpuPalette) {
		if (!Probe.AVATAR && !Probe.REMOTE_PAIR) return;
		try {
			glEndQuery(GL_SAMPLES_PASSED);
			if (success) {
				int passed = glGetQueryObjecti(query, GL_QUERY_RESULT);
				if (Probe.SELECTOR) SelectorCheck.drawn(mesh, bones, inputs, gpuPalette, passed);
				if (Probe.HANDOFF_AVATAR) HandoffAvatarCheck.drawn(mesh, bones, gpuPalette);
				if (Probe.HANDOFF_AVATAR && Probe.SHADERS) AvatarFrame.end();
				if (Probe.SHARED) SharedAvatarCheck.drawn(mesh, bones, gpuPalette, passed);
				if (Probe.SPLIT || Probe.HOT) SplitAvatarCheck.drawn(mesh, bones, inputs, gpuPalette);
				samples += passed;
				draws++;
			}
		} finally {
			glDeleteQueries(query);
			query = 0;
		}
	}

	static Object state(String method) {
		try {
			return Class.forName(MODELS).getMethod(method).invoke(null);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("Missing YSM diagnostic " + method, e);
		}
	}

	private static UUID peer() {
		return Probe.A.equals(Minecraft.getInstance().getUser().getName()) ? Combined.HOLDER : Combined.VIEWER;
	}

	private static Object remote(String name) {
		return remote(name, peer());
	}

	static Object remote(String name, UUID player) {
		try {
			var method = Class.forName(MODELS).getDeclaredMethod(name, UUID.class);
			if (!method.trySetAccessible()) throw new AssertionError("Inaccessible remote YSM method " + name);
			return method.invoke(null, player);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("Missing remote YSM diagnostic " + name, e);
		}
	}

	static Object field(Object owner, String name) {
		try {
			var member = (owner == null ? Class.forName(MODELS) : owner.getClass()).getDeclaredField(name);
			if (!member.trySetAccessible()) throw new AssertionError("Inaccessible YSM field " + name);
			return member.get(owner);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("Unexpected YSM field " + name, e);
		}
	}

	@SuppressWarnings("unchecked")
	static RenderAssets<String, ?> pool(Object others) {
		return (RenderAssets<String, ?>) field(others, "uploads");
	}

	static RenderAssets<?, ?>.Asset sharedAsset(Object model) {
		return (RenderAssets<?, ?>.Asset) field(model, "shared");
	}

	static Object avatar() {
		var active = field(null, "active");
		if (field(active, "pack") != null) throw new AssertionError("Unexpected local YSM model");
		return field(field(active, "variants"), "avatar");
	}

	static int buffer(Object part) {
		return ((GlBuffer) field(field(part, "mesh"), "vertices")).handle();
	}

	static void checkLocal() {
		if (avatar() != null || (boolean) state("sessionModelActive") || (long) state("sessionRevision") != 0
				|| !"".equals(state("currentSkin")) || (boolean) state("sessionBodyDrawn"))
			throw new AssertionError("Remote model leaked to the local player");
	}

	static boolean splitFrame(int required, int forbidden, boolean expected) {
		return (vanilla & required) == required && (vanilla & forbidden) == 0
				&& (expected ? draws == 1 && samples > 0 : draws == 0);
	}

	static boolean remoteMatches(boolean first, int phase) {
		return remoteMatches(first && Combined.BODY.active(phase), phase == Combined.AWAY);
	}

	static boolean remoteMatches(boolean active, boolean away) {
		if (!ModList.get().isLoaded("ysm_aic") || !ModList.get().isLoaded("tacz"))
			throw new AssertionError("Expected both YSM and TaCZ");
		checkLocal();
		if (!active) {
			// Losing tracking can hide the old entry before its next render-thread prune.
			if ((boolean) remote("remoteModelActive") || (boolean) remote("remoteBodyDrawn") || revision != closedRevision)
				return false;
			released();
			return draws == 0 && (away ? vanilla == 0 : vanilla > 0);
		}
		if (!(boolean) remote("remoteModelActive") || !(boolean) remote("remoteBodyDrawn")
				|| (long) remote("remoteRevision") != Receipt.avatarRevision() || vanilla != 0 || draws != 1 || samples <= 0)
			return false;
		return remoteLive(remote("remoteModel"), Receipt.avatarRevision());
	}

	static boolean remoteLive(Object model, long applied) {
		if (closeFailure != null) throw new AssertionError(closeFailure);
		if (model == null || field(model, "leftArm") != null || field(model, "rightArm") != null)
			throw new AssertionError("Expected a remote body without first-person arms");
		if (texture == 0) {
			if (applied <= revision) throw new AssertionError("Replayed remote revision");
			revision = applied;
			texture = (int) field(model, "texture");
			buffers.add(buffer(model));
		}
		return live(model, applied);
	}

	static boolean matches(Minecraft mc, boolean expected) {
		if (mc.player == null || mc.level == null || mc.getOverlay() != null) return false;
		if (Probe.SELECTOR) {
			Boolean verdict = SelectorCheck.step(mc, expected, checkingSelector);
			if (verdict != null) return verdict;
		}
		if (checkingSelector) {
			if (mc.screen == null || !mc.screen.getClass().getName().equals("com.elfmcys.ysm.client.render.gpu.SkinSelector"))
				throw new AssertionError("Session-only selector unavailable");
			int redraws = (int) field(mc.screen, "redraws");
			if (redraws < 3) return false;
			var cards = (Object[]) field(mc.screen, "cards");
			if (cards[0] != null || cards[1] == null || (long) field(mc.screen, "revision") != revision)
				throw new AssertionError("Unexpected session preview");
			mc.screen.onClose();
			if (Probe.SELECTOR) SelectorCheck.returned(mc);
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
		if (ModList.get().isLoaded("tacz") != Probe.ACTIONS || !ModList.get().isLoaded("ysm_aic"))
			throw new AssertionError("Wrong avatar fixture. Expected TaCZ=" + Probe.ACTIONS);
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
		return live(model, Receipt.avatarRevision());
	}

	private static boolean live(Object model, long applied) {
		if (revision != applied || texture != (int) field(model, "texture")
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
		if (Probe.SELECTOR) SelectorCheck.closed(model);
		if (Probe.HANDOFF_AVATAR) HandoffAvatarCheck.closed(model);
		if (Probe.SHARED) {
			SharedAvatarCheck.closed(model);
			return;
		}
		if (!Probe.AVATAR && !Probe.REMOTE_PAIR) return;
		if (Probe.SPLIT || Probe.HOT) SplitAvatarCheck.closed(model);
		int id = (int) field(model, "texture");
		boolean alive = glIsTexture(id);
		var liveBuffers = buffers.stream().filter(handle -> glIsBuffer(handle)).toList();
		if (id != texture || texture == 0 || closedRevision == revision || alive || !liveBuffers.isEmpty()) {
			closeFailure = "Unexpected close at revision " + revision + " previous=" + closedRevision
					+ " expectedTexture=" + texture + " actualTexture=" + id + " alive=" + alive + " buffers=" + liveBuffers;
		}
		closedRevision = revision;
		if (Probe.HOT) {
			// Direct replacement has no intervening clear or stable frame to reset these names.
			texture = 0;
			buffers.clear();
			HotAvatarCheck.closed();
		}
	}

	static void disconnected() {
		released();
		HandoffAvatarCheck.check(false);
		// A new server connection starts its own revision sequence.
		revision = closedRevision = 0;
	}

	static void released() {
		if (Probe.SELECTOR) SelectorCheck.released();
		if (closeFailure != null) throw new AssertionError(closeFailure);
		if (revision != closedRevision) throw new AssertionError("Missing ModelPack.close for revision " + revision);
		if (Probe.REMOTE_PAIR && (remote("remoteModel") != null || (long) remote("remoteRevision") != 0
				|| (boolean) remote("remoteModelActive") || (boolean) remote("remoteBodyDrawn")))
			throw new AssertionError("Remote YSM state survived release");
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
		var current = Probe.SPLIT || Probe.HOT ? remote("remoteRevision", SplitViews.C_ID)
				: Probe.REMOTE_PAIR ? remote("remoteRevision") : state("sessionRevision");
		return "Avatar[revision=" + current + ",closed=" + closedRevision + ",vanilla=" + vanilla + ",draws=" + draws
				+ ",samples=" + samples + ",buffers=" + buffers.size() + "]";
	}
}
