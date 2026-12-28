package dev.engine_room.flywheel.protectedprobe;

import static org.lwjgl.opengl.GL11C.GL_NO_ERROR;
import static org.lwjgl.opengl.GL11C.glGetError;
import static org.lwjgl.opengl.GL15C.*;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import com.tacz.guns.api.DefaultAssets;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.client.gui.GunSmithTableScreen;
import com.tacz.guns.client.gui.preview.GunPreviewRenderState;
import com.tacz.guns.client.renderer.item.ItemSkins;
import com.tacz.guns.crafting.GunSmithTableRecipe;
import com.tacz.guns.crafting.result.GunSmithTableResult;
import com.tacz.guns.inventory.GunSmithTableMenu;

import dev.engine_room.flywheel.api.skin.ClientSkins;
import dev.engine_room.flywheel.api.skin.ItemSkinInstance;
import dev.engine_room.flywheel.api.skin.SkinPixels;
import dev.engine_room.flywheel.api.skin.SkinTextures;
import dev.engine_room.flywheel.api.skin.SkinUpdate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Use the actual table panel as a HUD overlay, leaving the server inventory, camera and hand intact.
 * Only the synthetic material is installed locally. The model test uses B's real server-marked gun.
 */
public final class WorkbenchCheck {
	private static Test test;
	private static boolean passed, drawing;
	private static int vertices, samples, scale;

	private WorkbenchCheck() {}

	static void install() {
		if (Probe.WORKBENCH) NeoForge.EVENT_BUS.addListener(RenderGuiEvent.Post.class, event -> {
			if (test != null && !test.extracted) test.extract(event.getGuiGraphics());
		});
	}

	// Called from RenderFrameEvent.Post once the ordinary combined phase-1 checks are ready.
	static boolean matches(Minecraft mc) {
		if (!Probe.WORKBENCH || !Probe.A.equals(mc.getUser().getName()))
			throw new AssertionError("Wrong workbench observer");
		if (passed) return true;
		if (test == null) {
			test = new Test(mc);
			return false;
		}
		if (!test.extracted) return false;
		if (!test.completed || drawing || vertices != GunCheck.ORIGINAL || samples <= 0)
			throw new AssertionError("Workbench " + test.step + " incomplete: vertices=" + vertices + " samples=" + samples);
		LogUtils.getLogger().info("WORKBENCH_DRAW step={} vertices={} samples={} scale={}", test.step, vertices, samples, scale);
		if (!test.next()) {
			test = null;
			passed = true;
			LogUtils.getLogger().info("WORKBENCH_PASS observer=A steps={} localMaterials=3 released=3", Step.values().length);
		}
		return passed;
	}

	// Only Test refers to optional TaCZ classes. The two vanilla mixin targets exist in YSM-only runs too.
	public static void begin(PictureInPictureRenderState state, int guiScale) {
		if (test == null || !test.isPanel(state)) return;
		if (drawing || test.completed || !test.extracted || guiScale < 1)
			throw new AssertionError("Unexpected workbench PIP");
		checkState();
		drawing = true;
		scale = guiScale;
		vertices = samples = 0;
	}

	public static boolean drawing() {
		return drawing;
	}

	public static void measure(RenderType type, RenderPass pass, int base, int first, int count, int instances, int size) {
		var color = RenderSystem.outputColorTextureOverride;
		var depth = RenderSystem.outputDepthTextureOverride;
		if (color == null || depth == null || color.getWidth(0) != 128 * scale || color.getHeight(0) != 99 * scale
				|| depth.getWidth(0) != color.getWidth(0) || depth.getHeight(0) != color.getHeight(0))
			throw new AssertionError("Missing or wrong workbench color/depth target");
		if (type != test.expected || instances != 1 || size <= 0 || count <= 0)
			throw new AssertionError("Wrong workbench draw for " + test.step + ", vertices=" + size + " textureMatch=" + (type == test.expected));
		int query = glGenQueries();
		try {
			glBeginQuery(GL_SAMPLES_PASSED, query);
			try {
				pass.drawIndexed(base, first, count, instances);
			} finally {
				glEndQuery(GL_SAMPLES_PASSED);
			}
			samples += glGetQueryObjecti(query, GL_QUERY_RESULT);
			vertices += size;
		} finally {
			glDeleteQueries(query);
		}
	}

	public static void end(PictureInPictureRenderState state) {
		if (!drawing || !test.isPanel(state)) return;
		drawing = false;
		checkState();
		test.completed = true;
	}

	private static void checkState() {
		int error = glGetError();
		if (error != GL_NO_ERROR || glGetQueryi(GL_SAMPLES_PASSED, GL_CURRENT_QUERY) != 0
				|| RenderSystem.outputColorTextureOverride != null || RenderSystem.outputDepthTextureOverride != null)
			throw new AssertionError("Workbench GL state at " + test.step + " error=" + error);
	}

	private enum Step {
		HOST, RED, REBIND_AFTER_EXTRACTION, CYAN, DIRECT_GOLD, PLAIN_WHILE_GRANTED, REVOKE_AFTER_EXTRACTION, REVOKED, SERVER_MESH
	}

	private static final class Test {
		private static final Identifier ADAPTER = Identifier.parse("tacz:display");
		private static final UUID COPY = new UUID(0, 0x776f726b);
		private static final Identifier KEY = ItemSkinInstance.key(COPY);
		private final GunSmithTableScreen table;
		private final Method panel;
		private final ClientSkins.Receiver receiver;
		private final SkinTextures textures;
		private final Identifier host;
		private final GunSmithTableRecipe plain, marked, remote;
		private GunCheck.Image image;
		private RenderType expected;
		private Step step = Step.HOST;
		private boolean extracted, completed;
		private long revision;

		Test(Minecraft mc) {
			var holder = mc.level.getPlayerByUUID(Combined.HOLDER);
			if (holder == null || !Probe.TARGET.equals(ItemSkins.displayKey(holder.getMainHandItem())))
				throw new AssertionError("Missing live marked gun");
			var stack = mc.player.getMainHandItem().copy();
			if (!GunCheck.GEAR.equals(ItemSkins.displayKey(stack)) || ItemSkins.revision(KEY) != 0 || KEY.equals(Probe.TARGET))
				throw new AssertionError("Bad workbench control stack");
			host = TimelessAPI.getGunDisplay(stack).orElseThrow().getModelTexture();
			plain = recipe(stack.copy());
			ItemSkinInstance.mark(stack, ADAPTER, GunCheck.GEAR, COPY);
			if (!KEY.equals(ItemSkins.displayKey(stack))) throw new AssertionError("Missing local preview key");
			marked = recipe(stack);
			remote = recipe(holder.getMainHandItem().copy());
			var inventory = mc.player.getInventory();
			table = new GunSmithTableScreen(new GunSmithTableMenu(0, inventory, DefaultAssets.DEFAULT_BLOCK_ID),
					inventory, Component.empty());
			try {
				panel = GunSmithTableScreen.class.getDeclaredMethod("renderLeftModel", GuiGraphicsExtractor.class, GunSmithTableRecipe.class);
				panel.setAccessible(true);
				var registry = ClientSkins.class.getDeclaredField("RECEIVERS");
				registry.setAccessible(true);
				receiver = (ClientSkins.Receiver) ((Map<?, ?>) registry.get(null)).get(ADAPTER);
				var bindings = receiver.getClass().getDeclaredField("TEXTURES");
				bindings.setAccessible(true);
				textures = (SkinTextures) bindings.get(null);
			} catch (ReflectiveOperationException e) {
				throw new AssertionError("Unexpected workbench or adapter layout", e);
			}
		}

		private static GunSmithTableRecipe recipe(ItemStack stack) {
			return new GunSmithTableRecipe(GunCheck.GEAR, new GunSmithTableResult(stack, null), List.of());
		}

		boolean isPanel(PictureInPictureRenderState state) {
			return state instanceof GunPreviewRenderState gun && gun.item() instanceof GunPreviewRenderState.WorkbenchItem;
		}

		void extract(GuiGraphicsExtractor gui) {
			var input = switch (step) {
				case HOST, PLAIN_WHILE_GRANTED -> plain;
				case SERVER_MESH -> remote;
				default -> marked;
			};
			try {
				panel.invoke(table, gui, input);
			} catch (ReflectiveOperationException e) {
				throw new AssertionError("Workbench extraction failed", e);
			}
			// The stale layer must see the host even if a recycled texture name now denotes a new grant.
			if (step == Step.REBIND_AFTER_EXTRACTION) {
				var old = textures.get(KEY);
				replace(null);
				bind(0xff00ffff);
				var current = textures.get(KEY);
				if (!old.base().equals(current.base()) || old.iconIdentity() == current.iconIdentity())
					throw new AssertionError("Did not exercise a recycled texture slot");
			} else if (step == Step.REVOKE_AFTER_EXTRACTION) {
				replace(null);
			}
			if (step == Step.SERVER_MESH) {
				var model = ItemSkins.model(Probe.TARGET);
				if (model == null || model.asset.vertexCount() != GunCheck.MARE || model.texture.equals(host)
						|| !Probe.TARGET.equals(ItemSkins.modelKey(input.getOutput())))
					throw new AssertionError("Missing independent server mesh for fallback");
			}
			boolean colored = step == Step.RED || step == Step.CYAN || step == Step.DIRECT_GOLD;
			if (colored && (image == null || !image.open() || ItemSkins.revision(KEY) != revision))
				throw new AssertionError("Missing workbench material");
			expected = RenderTypes.entityCutout(colored ? textures.get(KEY).base() : host);
			extracted = true;
		}

		boolean next() {
			if (step == Step.SERVER_MESH) {
				if (image != null || textures.get(KEY) != null || ItemSkins.revision(KEY) != 0)
					throw new AssertionError("Preview binding survived removal");
				return false;
			}
			extracted = completed = false;
			step = Step.values()[step.ordinal() + 1];
			if (step == Step.RED) bind(0xffff0000);
			if (step == Step.DIRECT_GOLD) bind(0xffffc000);
			return true;
		}

		private void bind(int color) {
			replace(new SkinPixels(1, 1, new int[]{color}));
		}

		private void replace(SkinPixels pixels) {
			// Adapter only. No network handler, revision queue, receipt counter, or persisted resource.
			receiver.replace(new SkinUpdate(ADAPTER, KEY, ++revision, pixels, null));
			if (image != null) image.assertClosed();
			var binding = textures.get(KEY);
			if (ItemSkins.model(KEY) != null || (binding == null) != (pixels == null)
					|| binding != null && (binding.base().equals(host) || binding.revision() != revision))
				throw new AssertionError("Wrong local material binding");
			image = pixels == null ? null : GunCheck.image(binding.base(), pixels);
		}
	}
}
