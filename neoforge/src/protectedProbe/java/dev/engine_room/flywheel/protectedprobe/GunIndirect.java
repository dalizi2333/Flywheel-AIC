package dev.engine_room.flywheel.protectedprobe;

import static org.lwjgl.opengl.GL43C.GL_ACTIVE_TEXTURE;
import static org.lwjgl.opengl.GL43C.GL_BUFFER_UPDATE_BARRIER_BIT;
import static org.lwjgl.opengl.GL43C.GL_CURRENT_PROGRAM;
import static org.lwjgl.opengl.GL43C.GL_CURRENT_QUERY;
import static org.lwjgl.opengl.GL43C.GL_DRAW_INDIRECT_BUFFER;
import static org.lwjgl.opengl.GL43C.GL_QUERY_RESULT;
import static org.lwjgl.opengl.GL43C.GL_SAMPLES_PASSED;
import static org.lwjgl.opengl.GL43C.GL_TEXTURE_BINDING_2D;
import static org.lwjgl.opengl.GL43C.glActiveTexture;
import static org.lwjgl.opengl.GL43C.glBeginQuery;
import static org.lwjgl.opengl.GL43C.glDeleteQueries;
import static org.lwjgl.opengl.GL43C.glEndQuery;
import static org.lwjgl.opengl.GL43C.glGenQueries;
import static org.lwjgl.opengl.GL43C.glGetBufferSubData;
import static org.lwjgl.opengl.GL43C.glGetInteger;
import static org.lwjgl.opengl.GL43C.glGetIntegeri;
import static org.lwjgl.opengl.GL43C.glGetQueryObjecti;
import static org.lwjgl.opengl.GL43C.glGetQueryi;
import static org.lwjgl.opengl.GL43C.glMemoryBarrier;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.logging.LogUtils;
import com.tacz.guns.client.renderer.item.ItemSkins;

import dev.engine_room.flywheel.api.backend.Backend;
import dev.engine_room.flywheel.api.backend.BackendManager;
import dev.engine_room.flywheel.backend.actor.ActorGeometry;
import dev.engine_room.flywheel.lib.util.ShadersModHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;

/** Test only. Match real indirect commands to the exact submission and check samples without capturing any pixels. */
final class GunIndirect {
	private record Key(boolean shadow, int texture, int indices) {}
	private record Offer(ItemDisplayContext context, boolean replacement, boolean glass) {}
	private static final Map<Key, Offer> current = new HashMap<>();
	private static final Map<Key, Integer> lenses = new HashMap<>();
	private static final Set<String> reported = new HashSet<>();
	private static final Set<ActorGeometry> replacements = new HashSet<>();
	private static int query, vertices;
	private static int groundShadow, heldShadow;
	private static boolean shadow;
	private static Offer selected;

	static void frame() {
		current.clear();
		lenses.clear();
		groundShadow = heldShadow = 0;
	}

	static void checkShadow(int phase) {
		// Iris can render the local player's third-person shadow even in first person.
		// Check the stable peer checkpoint separately from that earlier local shadow.
		int samples = phase == 4 ? groundShadow : heldShadow;
		if (samples <= 0) throw new AssertionError("Missing replacement shadow at phase " + phase);
		LogUtils.getLogger().info("GUN_SHADOW_PASS phase={} samples={}", phase, samples);
	}

	static void offer(ItemDisplayContext context, Identifier key, Identifier texture, ActorGeometry mesh, boolean replacement,
			int count, boolean dark, boolean glass) {
		if (!Probe.SHADERS || !ShadersModHelper.isShaderPackInUse()
				|| !Backend.REGISTRY.getIdOrThrow(BackendManager.currentBackend()).toString().equals("colorwheel:indirect"))
			throw new AssertionError("Indirect gun outside Colorwheel");
		if (replacement) {
			var grant = ItemSkins.model(key);
			if (glass || !Probe.TARGET.equals(key) || grant == null || !grant.texture.equals(texture) || count != GunCheck.MARE)
				throw new AssertionError("Indirect model without its matching grant");
			replacements.add(mesh);
		}
		int image = ((GlTexture) Minecraft.getInstance().getTextureManager().getTexture(texture).getTexture()).glId();
		var id = new Key(dark, image, count / 4 * 6);
		var previous = current.put(id, new Offer(context, replacement, glass));
		if (previous != null && (previous.glass != glass || previous.replacement != replacement))
			throw new AssertionError("Ambiguous gun mesh");
		if (glass && !dark) lenses.merge(id, count, Integer::sum);
	}

	static void begin(int start, int end, long stride) {
		if (current.isEmpty() || end <= start || glGetQueryi(GL_SAMPLES_PASSED, GL_CURRENT_QUERY) != 0) return;
		shadow = ShadersModHelper.isRenderingShadowPass();
		int image = glGetIntegeri(GL_TEXTURE_BINDING_2D, 0);
		if (current.keySet().stream().noneMatch(key -> key.shadow == shadow && key.texture == image)) return;
		vertices = 0;
		selected = null;
		glMemoryBarrier(GL_BUFFER_UPDATE_BARRIER_BIT);
		var cmd = new int[5];
		for (int i = start; i < end; i++) {
			glGetBufferSubData(GL_DRAW_INDIRECT_BUFFER, i * stride, cmd);
			if (cmd[0] == 0) continue;
			var id = new Key(shadow, image, cmd[0]);
			var offer = current.get(id);
			// An occluded lens still has to reach the translucent command list. Several
			// stacks can share one mesh and early/late culling can revisit its command.
			var offered = lenses.remove(id);
			if (offered != null) PartCheck.worldLensCommand(offered);
			if (cmd[1] == 0) continue;
			if (offer == null || selected != null && !offer.equals(selected)) throw new AssertionError("Unmatched indirect gun command");
			if (offer.replacement && (cmd[1] != 1 || vertices != 0)) throw new AssertionError("Duplicate protected command");
			selected = offer;
			vertices += cmd[0] / 6 * 4 * cmd[1];
		}
		if (selected == null) return;
		if (selected.replacement && !shadow) {
			int active = glGetInteger(GL_ACTIVE_TEXTURE);
			try {
				MaterialCheck.range(glGetInteger(GL_CURRENT_PROGRAM), selected.context.name());
			} finally {
				glActiveTexture(active);
			}
		}
		query = glGenQueries();
		glBeginQuery(GL_SAMPLES_PASSED, query);
	}

	static void end() {
		if (query == 0) return;
		glEndQuery(GL_SAMPLES_PASSED);
		int samples = glGetQueryObjecti(query, GL_QUERY_RESULT);
		glDeleteQueries(query);
		query = 0;
		if (!shadow) {
			if (selected.glass) PartCheck.worldLens(vertices, samples);
			else if (selected.replacement) GunCheck.indirectDraw(selected.context, vertices, samples);
		} else if (selected.replacement) {
			if (selected.context == ItemDisplayContext.GROUND) groundShadow += samples;
			if (selected.context == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND) heldShadow += samples;
		}
		if (selected.glass) {
			if (!shadow && samples > 0 && reported.add("lens"))
				LogUtils.getLogger().info("GUN_INDIRECT_LENS visible=true vertices={} samples={}", vertices, samples);
			return;
		}
		if (samples > 0 && reported.add(selected.toString() + shadow))
			LogUtils.getLogger().info("GUN_INDIRECT view={} replacement={} glass={} shadow={} vertices={} samples={}",
					selected.context, selected.replacement, selected.glass, shadow, vertices, samples);
	}

	static boolean live() {
		try {
			Method retired = ActorGeometry.class.getDeclaredMethod("retired");
			retired.setAccessible(true);
			for (var mesh : replacements) if (!((boolean) retired.invoke(mesh))) return true;
			return false;
		} catch (ReflectiveOperationException failure) {
			throw new AssertionError(failure);
		}
	}

	static void released() {
		if (live()) throw new AssertionError("Session world mesh still retained");
		if (!replacements.isEmpty()) LogUtils.getLogger().info("GUN_INDIRECT_RELEASE retired={}", replacements.size());
		replacements.clear();
	}
}
