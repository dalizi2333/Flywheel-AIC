package dev.engine_room.flywheel.protectedprobe;

import static org.lwjgl.opengl.GL33C.*;

import java.nio.ByteOrder;
import java.util.Arrays;

import org.joml.Vector3f;
import org.lwjgl.system.MemoryStack;

import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import com.mojang.logging.LogUtils;
import com.tacz.guns.compat.iris.IrisCompat;
import cn.sh1rocu.tacz.compat.meshloader.render.PolyMeshGpuRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;

/** Only observes the public fixture's three cuboid attachments and the host's glass. */
public final class PartCheck {
	private static final int[] COUNTS = {48, 72, 96, 24, 24};
	private static final String[] NAMES = {"muzzle", "grip", "scope"};
	private static final Vector3f[] CENTERS = new Vector3f[4];
	private static final int[] PASSED = new int[4];
	private static final Frame HAND = new Frame(), WORLD = new Frame();
	private static boolean equipped;
	private static RenderType glass;
	private static int panelMask;

	private PartCheck() {}

	public static long clock() {
		return Probe.PARTS ? 0L : System.currentTimeMillis();
	}

	private static final class Frame {
		int mask, glassSamples, lenses, culled, brakes;
		final int[] pieces = new int[3];
		boolean opaque, late;

		void reset() {
			Arrays.fill(pieces, 0);
			mask = glassSamples = lenses = culled = brakes = 0;
			opaque = late = false;
		}

		boolean matches(int expected, int glassCount) {
			if (mask != expected || late || opaque != (expected != 0) || lenses != glassCount || brakes != (expected >> 4)) return false;
			for (int i = 0; i < pieces.length; i++)
				if (pieces[i] != ((expected >> i) & 1)) return false;
			return true;
		}

		@Override public String toString() {
			return mask + "/" + glassSamples + "/" + (late ? "glassFirst" : "opaqueFirst")
					+ Arrays.toString(pieces) + " lenses=" + lenses + " culled=" + culled;
		}
	}

	static void beginFrame() {
		HAND.reset();
		WORLD.reset();
	}

	static void opaque(boolean hand) {
		var frame = hand ? HAND : WORLD;
		frame.late |= (frame.mask & 8) != 0;
		frame.opaque = true;
	}

	static String layers() {
		return "handLayers=" + HAND + " worldLayers=" + WORLD;
	}

	static boolean shaderLayers() {
		return HAND.matches(8, 1) && WORLD.matches(15, 1) && HAND.glassSamples > 0;
	}

	static boolean irisHandLayers() {
		return HAND.matches(15, 1) && HAND.glassSamples > 0;
	}

	static int worldGlassSamples() {
		return WORLD.glassSamples;
	}

	static void worldLensCommand(int vertices) {
		if (vertices <= 0 || vertices % COUNTS[3] != 0) throw new AssertionError("Unexpected indirect lens " + vertices);
		WORLD.mask |= 8;
		WORLD.lenses += vertices / COUNTS[3];
		WORLD.culled += vertices / COUNTS[3];
	}

	static void worldLens(int vertices, int samples) {
		WORLD.culled -= vertices / COUNTS[3];
		if (vertices <= 0 || vertices % COUNTS[3] != 0 || WORLD.culled < 0) throw new AssertionError("Duplicate lens draw");
		WORLD.glassSamples += samples;
	}

	static boolean markedHand() {
		return (HAND.mask & 7) != 0;
	}

	static boolean refit(boolean observer, int mask) {
		return HAND.matches(observer ? 8 : mask, 1) && WORLD.matches(observer ? mask : 8, 1);
	}

	static boolean scopeOrder() {
		return HAND.opaque && !HAND.late && HAND.lenses == 1;
	}

	static void report(String role, int phase) {
		LogUtils.getLogger().info("PART_FRAME {} phase={} hand={} world={}", role, phase, HAND, WORLD);
		boolean a = Probe.A.equals(role);
		boolean markedA = !Probe.COMBINED && (phase <= 1 || phase == 3);
		boolean markedB = Probe.COMBINED || phase >= 5 && phase != 6;
		boolean away = Probe.COMBINED && phase == Combined.AWAY;
		boolean dropped = !Probe.COMBINED && phase == 4;
		int hand = (a ? markedA : markedB) ? 15 : 8;
		int world = away ? 0 : (dropped || (a ? markedB : markedA) ? 15 : 8);
		if (!HAND.matches(hand, 1) || !WORLD.matches(world, away ? 0 : dropped ? 2 : 1))
			throw new AssertionError("Unexpected hand or world layers at " + role + " phase " + phase);
	}

	static void panel(RenderType translucent, boolean marked) {
		panelMask = 0;
		glass = translucent;
		equipped = marked;
		Arrays.fill(PASSED, 0);
		Arrays.fill(CENTERS, null);
	}

	private static int part(RenderType type, boolean panel) {
		if (type == (panel ? glass : RenderTypes.entityTranslucent(texture("gear")))) return 3;
		if (!panel && Probe.REFIT && type == RenderTypes.entityCutout(texture("brake"))) return 4;
		for (int i = 0; i < NAMES.length; i++)
			if (type == RenderTypes.entityCutout(texture(NAMES[i]))) return i;
		return -1;
	}

	private static Identifier texture(String name) {
		return Identifier.fromNamespaceAndPath("fwprobe", "textures/" + name + ".png");
	}

	public static boolean draw(RenderType type, RenderPass pass, int base, int first, int count, int instances, MeshData mesh) {
		if (!Probe.PARTS) return false;
		if (OpticCheck.narrow()) return false;
		if (OpticCheck.running() && OpticCheck.reticle(type, pass, base, first, count, instances)) return true;
		boolean panel = WorkbenchCheck.drawing();
		if (!panel && GunCheck.transfer != null && type == RenderTypes.entityCutout(texture("gear"))
				&& !IrisCompat.isRenderShadow()) GunCheck.transfer.collector();
		int id = part(type, panel);
		if (id < 0 || !panel && IrisCompat.isRenderShadow()) return false;
		int vertices = mesh.drawState().vertexCount();
		// During a slot/drop transition the client can batch two stacks in one draw.
		// Count every copy and check the exact multiplicity once hand and world have settled.
		if (instances != 1 || vertices <= 0 || vertices % COUNTS[id] != 0 || panel && vertices != COUNTS[id]
				|| count != vertices / 4 * 6)
			throw new AssertionError("Unexpected part draw " + id + " vertices=" + vertices + " indices=" + count);
		int query = glGenQueries();
		int samples;
		try {
			glBeginQuery(GL_SAMPLES_PASSED, query);
			try {
				pass.drawIndexed(base, first, count, instances);
			} finally {
				glEndQuery(GL_SAMPLES_PASSED);
			}
			samples = glGetQueryObjecti(query, GL_QUERY_RESULT);
		} finally {
			glDeleteQueries(query);
		}
		if (panel) {
			if ((panelMask & 1 << id) != 0) throw new AssertionError("Duplicate preview part " + id);
			panelMask |= 1 << id;
			PASSED[id] = samples;
			CENTERS[id] = center(mesh);
			if (id == 3 && equipped) {
				if (!WorkbenchCheck.bodyReady()) throw new AssertionError("Workbench drew glass before gun");
				inspectGlass();
			}
		} else {
			var frame = PolyMeshGpuRenderer.isInHandPass() || IrisCompat.isHandRendererActive() ? HAND : WORLD;
			frame.mask |= 1 << id;
			if (id == 3) {
				frame.glassSamples += samples;
				frame.lenses += vertices / COUNTS[3];
			} else if (id == 4) frame.brakes += vertices / COUNTS[id];
			else frame.pieces[id] += vertices / COUNTS[id];
		}
		return true;
	}

	private static Vector3f center(MeshData mesh) {
		var data = mesh.vertexBuffer().duplicate().order(ByteOrder.nativeOrder());
		var state = mesh.drawState();
		int offset = state.format().getOffset(VertexFormatElement.POSITION);
		var sum = new Vector3f();
		for (int i = 0; i < state.vertexCount(); i++) {
			int p = offset + i * state.format().getVertexSize();
			sum.add(data.getFloat(p), data.getFloat(p + 4), data.getFloat(p + 8));
		}
		return sum.div(state.vertexCount());
	}

	private static void inspectGlass() {
		if (!glIsEnabled(GL_BLEND)) throw new AssertionError("Lens is missing blending");
		int active = glGetInteger(GL_ACTIVE_TEXTURE);
		try (var stack = MemoryStack.stackPush()) {
			glActiveTexture(GL_TEXTURE0);
			if (glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_WIDTH) != 64
					|| glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_HEIGHT) != 8)
				throw new AssertionError("Expected the public 64x8 lens texture");
			var data = stack.malloc(64 * 8 * 4);
			glGetTexImage(GL_TEXTURE_2D, 0, GL_RGBA, GL_UNSIGNED_BYTE, data);
			if ((data.get((4 * 64 + 48) * 4 + 3) & 255) != 128) throw new AssertionError("Lens alpha lost");
		} finally {
			glActiveTexture(active);
		}
	}

	static void panelEnd(String step, int zoom, int scale) {
		LogUtils.getLogger().info("PART_PANEL step={} mask={} samples={} centers={}", step, panelMask,
				Arrays.toString(PASSED), Arrays.toString(CENTERS));
		if (panelMask != (equipped ? 15 : 8)) throw new AssertionError("Unexpected preview part set " + panelMask);
		if (!equipped) return;
		for (int n : PASSED) if (n <= 0) throw new AssertionError("Invisible part in " + step);
		float unit = zoom * scale / 16f;
		// Pairwise distances in the offscreen 3D vertex stream survive the preview rotation.
		check(0, 2, 7.25f, 3.5f, unit);
		check(1, 2, 2f, 7.5f, unit);
		check(0, 1, 5.25f, 4f, unit);
		check(2, 3, 0, 0, unit);
	}

	private static void check(int a, int b, float x, float y, float unit) {
		float actual = CENTERS[a].distance(CENTERS[b]) / unit;
		if (!(Math.abs(actual - Math.hypot(x, y)) < 0.002))
			throw new AssertionError("Wrong part spacing " + a + "/" + b + " distance=" + actual);
	}
}
