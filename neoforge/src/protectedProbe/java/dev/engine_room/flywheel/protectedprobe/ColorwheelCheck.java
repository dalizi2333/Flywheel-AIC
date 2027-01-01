package dev.engine_room.flywheel.protectedprobe;

import static org.lwjgl.opengl.GL43C.GL_BUFFER_UPDATE_BARRIER_BIT;
import static org.lwjgl.opengl.GL43C.GL_CURRENT_QUERY;
import static org.lwjgl.opengl.GL43C.GL_DRAW_INDIRECT_BUFFER;
import static org.lwjgl.opengl.GL43C.GL_QUERY_RESULT;
import static org.lwjgl.opengl.GL43C.GL_SAMPLES_PASSED;
import static org.lwjgl.opengl.GL43C.GL_TEXTURE_BINDING_2D;
import static org.lwjgl.opengl.GL43C.glBeginQuery;
import static org.lwjgl.opengl.GL43C.glDeleteQueries;
import static org.lwjgl.opengl.GL43C.glEndQuery;
import static org.lwjgl.opengl.GL43C.glGenQueries;
import static org.lwjgl.opengl.GL43C.glGetBufferSubData;
import static org.lwjgl.opengl.GL43C.glGetIntegeri;
import static org.lwjgl.opengl.GL43C.glGetQueryObjecti;
import static org.lwjgl.opengl.GL43C.glGetQueryi;
import static org.lwjgl.opengl.GL43C.glMemoryBarrier;

import java.util.concurrent.atomic.AtomicInteger;

import com.mojang.logging.LogUtils;
import com.mojang.blaze3d.opengl.GlTexture;

import dev.engine_room.flywheel.api.backend.Backend;
import dev.engine_room.flywheel.api.backend.BackendManager;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import dev.engine_room.flywheel.lib.instance.InstanceTypes;
import dev.engine_room.flywheel.lib.instance.TransformedInstance;
import dev.engine_room.flywheel.lib.model.Models;
import dev.engine_room.flywheel.lib.util.ShadersModHelper;
import dev.engine_room.flywheel.lib.visual.AbstractEntityVisual;
import dev.engine_room.flywheel.lib.visual.SimpleDynamicVisual;
import dev.engine_room.flywheel.lib.visualization.SimpleEntityVisualizer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;

/** A single ordinary world visual, independent of the item and avatar extension paths. */
public final class ColorwheelCheck {
	private static final AtomicInteger LIVE = new AtomicInteger();
	private static boolean installed;
	private static int calls, commands, pixels, query, shadows, visible, instances;

	static void install() {
		installed = true;
		SimpleEntityVisualizer.builder(EntityType.PLAYER).factory(Marker::new).neverSkipVanillaRender().apply();
		NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Pre.class, event -> calls = commands = pixels = shadows = visible = instances = 0);
	}

	public static void begin(int start, int end, long stride) {
		GunIndirect.begin(start, end, stride);
		if (!installed) return;
		int atlas = ((GlTexture) Minecraft.getInstance().getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS).getTexture()).glId();
		if (glGetIntegeri(GL_TEXTURE_BINDING_2D, 0) != atlas) return;
		int count = end - start;
		if (ShadersModHelper.isRenderingShadowPass()) {
			shadows += count;
			return;
		}
		calls++;
		commands += count;
		if (glGetQueryi(GL_SAMPLES_PASSED, GL_CURRENT_QUERY) != 0) return;
		query = glGenQueries();
		glBeginQuery(GL_SAMPLES_PASSED, query);
	}

	public static void end(int start, int end, long stride) {
		GunIndirect.end();
		if (query == 0) return;
		glEndQuery(GL_SAMPLES_PASSED);
		int samples = glGetQueryObjecti(query, GL_QUERY_RESULT);
		pixels += samples;
		if (samples > 0) visible++;
		// Early and late culling may each issue an MDI call. Count actual instances in the
		// DrawElementsIndirectCommand records, including duplicate submissions hidden by depth.
		glMemoryBarrier(GL_BUFFER_UPDATE_BARRIER_BIT);
		var record = new int[5];
		for (int draw = start; draw < end; draw++) {
			glGetBufferSubData(GL_DRAW_INDIRECT_BUFFER, draw * stride, record);
			if (record[0] != 36 || record[1] < 0 || record[1] > 1)
				throw new AssertionError("Unexpected marker command: " + java.util.Arrays.toString(record));
			instances += record[1];
		}
		glDeleteQueries(query);
		query = 0;
	}

	static void check(int phase, boolean shaders) {
		if (!installed) return;
		var id = Backend.REGISTRY.getIdOrThrow(BackendManager.currentBackend()).toString();
		var report = "phase=" + phase + " backend=" + id + " live=" + LIVE + " instances=" + instances + " visible=" + visible
				+ " calls=" + calls + " commands=" + commands
				+ " samples=" + pixels + " shadows=" + shadows;
		if (!id.equals(shaders ? "colorwheel:indirect" : "flywheel:indirect")
				|| ShadersModHelper.isShaderPackInUse() != shaders || LIVE.get() != 1
				|| calls < 1 || calls > 2 || calls != commands || instances != 1 || visible != 1 || pixels <= 0)
			throw new AssertionError("Unverified world instance " + report);
		LogUtils.getLogger().info("COLORWHEEL_WORLD_PASS {}", report);
	}

	private static final class Marker extends AbstractEntityVisual<Player> implements SimpleDynamicVisual {
		private final TransformedInstance instance;

		private Marker(VisualizationContext context, Player player, float tick) {
			super(context, player, tick);
			instance = player instanceof LocalPlayer ? instancerProvider()
					.instancer(InstanceTypes.TRANSFORMED, Models.block(Blocks.EMERALD_BLOCK.defaultBlockState()))
					.createInstance() : null;
			if (instance != null) LIVE.incrementAndGet();
		}

		@Override
		public void beginFrame(Context ctx) {
			if (instance == null) return;
			instance.setIdentityTransform().translate(getVisualPosition(ctx.partialTick()))
					.rotateY((float) Math.toRadians(-entity.getYRot())).translate(0.95f, 1.78f, 2.5f)
					.scale(0.22f).light(0xf000f0).setChanged();
		}

		@Override
		public void _delete() {
			if (instance != null) {
				instance.delete();
				LIVE.decrementAndGet();
			}
		}
	}
}
