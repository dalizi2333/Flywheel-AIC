package dev.engine_room.flywheel.s0;

import static org.lwjgl.opengl.GL33C.*;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.mojang.blaze3d.systems.RenderSystem;

import dev.engine_room.flywheel.lib.util.ShadersModHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.GuiItemAtlas;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.SubmitNodeStorage.ItemSubmit;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.item.TrackingItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Functional checks only. Use the locked runClient* tasks with -Ps3Check in an isolated directory. */
public final class CompatibilityCheck {
	private static final Logger LOG = LoggerFactory.getLogger("Flywheel S3");
	private static final Identifier LENS = Identifier.parse("flywheel_testmodelmod:test_model");
	private static CompatibilityCheck active;
	private static Frame frame;
	private static int query;
	private static boolean guiBatch;
	private final String task;
	private final String world = "flywheel-s3-" + System.currentTimeMillis();
	private boolean started, equipped;
	private CompletableFuture<Void> reloading;
	private int ticks, step, stable, frames, warm, guiSubmissions, staticLookups;

	CompatibilityCheck(String task) {
		this.task = task;
		NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, this::tick);
		NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Pre.class, event -> {
			if (active != null) frame = new Frame();
		});
		NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Post.class, event -> {
			if (active != null) check(Minecraft.getInstance());
			frame = null;
		});
	}

	private void tick(ClientTickEvent.Post event) {
		var mc = Minecraft.getInstance();
		if (!mc.isGameLoadFinished() || mc.getOverlay() != null) return;
		if (!started && mc.screen instanceof TitleScreen) {
			if (!mc.gameDirectory.toPath().toAbsolutePath().normalize().endsWith(task)
					|| !mc.gameDirectory.toPath().toAbsolutePath().normalize().getParent().getParent().endsWith("s3"))
				throw new IllegalStateException("Expected isolated S3 client");
			started = true;
			checkMods();
			var settings = new LevelSettings(world, GameType.CREATIVE, new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false),
					true, WorldDataConfiguration.DEFAULT);
			mc.createWorldOpenFlows().createFreshLevel(world, settings, new WorldOptions(811L, false, false),
					WorldPresets::createFlatWorldDimensions, mc.screen);
			return;
		}
		if (!started || mc.player == null || mc.level == null || mc.screen != null || equipped) return;
		if (++ticks < 35) return;
		equipped = true;
		equip(mc, false);
		active = this;
	}

	private void checkMods() {
		var mods = ModList.get();
		boolean compat = !task.equals("clientVanilla");
		for (var name : List.of("iris", "sodium", "immediatelyfast", "colorwheel", "jei", "roughlyenoughitems", "emi")) {
			boolean expected = switch (name) {
				case "iris", "sodium", "immediatelyfast" -> compat;
				case "colorwheel" -> task.equals("clientShaders");
				case "roughlyenoughitems" -> task.equals("clientRei");
				default -> task.toLowerCase(Locale.ROOT).equals("client" + name);
			};
			if (mods.isLoaded(name) != expected) throw new AssertionError("Expected " + name + " loaded=" + expected);
			if (expected) LOG.info("S3_MOD {} {}", name, mods.getModContainerById(name).orElseThrow().getModInfo().getVersion());
		}
	}

	private static ItemStack gear(boolean foil, boolean lens) {
		var stack = Items.STICK.getDefaultInstance();
		stack.set(DataComponents.ITEM_MODEL, lens ? LENS : FrameStats.GEAR);
		if (foil) stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
		return stack;
	}

	private static void equip(Minecraft mc, boolean swapped) {
		var server = mc.getSingleplayerServer();
		var id = mc.player.getUUID();
		server.execute(() -> {
			var player = server.getPlayerList().getPlayer(id);
			player.setItemInHand(InteractionHand.MAIN_HAND, gear(swapped, !swapped));
			player.setItemInHand(InteractionHand.OFF_HAND, gear(!swapped, swapped));
			player.getInventory().setItem(1, gear(false, false));
			player.getInventory().setItem(2, gear(true, false));
			if (swapped) return;
			var pos = player.getEyePosition().add(player.getLookAngle().scale(3));
			var dropped = new ItemEntity(player.level(), pos.x, pos.y - 0.5, pos.z, gear(true, false), 0, 0, 0);
			dropped.setNoGravity(true);
			dropped.setNeverPickUp();
			player.level().addFreshEntity(dropped);
		});
	}

	private void check(Minecraft mc) {
		if (mc.getOverlay() != null || mc.player == null || frame == null) return;
		if (reloading != null) {
			if (!reloading.isDone()) return;
			reloading.join();
			reloading = null;
		}
		if (++frames > 1200) throw new AssertionError("S3 timeout " + task + " step=" + step + " " + frame);
		if (frames % 150 == 0) LOG.info("S3_WAIT {} step={} {} screen={}", task, step, frame, mc.screen);
		if (ShadersModHelper.isShaderPackInUse() != task.equals("clientShaders"))
			throw new AssertionError("Unexpected shader state " + task);
		boolean swapped = step >= 2, inventory = step == 1 || step == 4;
		if (inventory != (mc.screen instanceof CreativeModeInventoryScreen)
				|| mc.player.getMainHandItem().hasFoil() != swapped || !frame.valid(inventory, swapped)) {
			stable = 0;
			return;
		}
		if (++stable < 8) return;
		warm += stable;
		LOG.info("S3_STAGE {} step={} stable={} {}", task, step, stable, frame);
		stable = frames = 0;
		if (step == 2 || step == 4) {
			if (guiSubmissions == 0 || staticLookups == 0)
				throw new AssertionError("Missing static GUI draw at step " + step + " submissions=" + guiSubmissions
						+ " lookups=" + staticLookups);
			guiSubmissions = staticLookups = 0;
		}
		switch (step++) {
			case 0, 3 -> mc.setScreen(new CreativeModeInventoryScreen(mc.player, mc.level.enabledFeatures(), false));
			case 1 -> {
				mc.screen.onClose();
				equip(mc, true);
			}
			case 2 -> reloading = mc.reloadResourcePacks();
			case 4 -> {
				mc.screen.onClose();
				active = null;
				LOG.info("S3_CLIENT_PASS {} frames={} reloaded=true shaders={}", task, warm, ShadersModHelper.isShaderPackInUse());
				mc.disconnectWithSavingScreen();
				mc.stop();
			}
		}
	}

	private static boolean gear(ItemStackRenderState item) {
		return item instanceof TrackingItemStackRenderState tracked && tracked.getModelIdentity() instanceof List<?> key
				&& !key.isEmpty() && key.getFirst() == Minecraft.getInstance().getModelManager().getItemModel(FrameStats.GEAR);
	}

	public static void lookup(TrackingItemStackRenderState item, GuiItemAtlas.SlotView slot) {
		if (active == null || !gear(item)) return;
		// Minecraft may rebuild the atlas under the fading reload overlay before a steady frame.
		if (!item.isAnimated()) active.staticLookups++;
		if (frame == null) return;
		if (slot == null) throw new AssertionError("No GUI slot");
		if (item.isAnimated()) frame.foil = slot;
		else frame.plain = slot;
	}

	public static void redraw(ItemStackRenderState item) {
		if (frame == null || !gear(item)) return;
		if (item.isAnimated()) frame.animated++;
		else frame.redraws++;
	}

	public static void item(ItemSubmit item, boolean gpu) {
		if (active == null || item.quads().isEmpty()) return;
		var sprite = item.quads().getFirst().materialInfo().sprite().contents().name();
		if (!sprite.getNamespace().equals("flywheel_testmodelmod") || !sprite.getPath().startsWith("block/gpu_item_probe/")) return;
		var context = item.displayContext();
		if (gpu && context == ItemDisplayContext.GUI) active.guiSubmissions++;
		if (frame == null) return;
		if (item.foilType() != ItemStackRenderState.FoilType.NONE) {
			if (gpu) throw new AssertionError("GPU probe swallowed vanilla glint in " + context);
			if (context == ItemDisplayContext.GUI) frame.foilGui++;
			else if (context == ItemDisplayContext.GROUND && !ShadersModHelper.isRenderingShadowPass()) frame.foilWorld++;
			else if (context.firstPerson()) frame.foilHand = context;
		} else if (gpu && context.firstPerson()) {
			frame.gpuHand = context;
		}
	}

	public static void batch(RenderType type) {
		if (frame == null || type.pipeline() != RenderPipelines.GLINT) return;
		guiBatch = RenderSystem.outputColorTextureOverride != null && RenderSystem.getScissorStateForRenderTypeDraws().enabled();
		query = glGenQueries();
		glBeginQuery(GL_SAMPLES_PASSED, query);
	}

	public static void batchEnd() {
		if (query == 0) return;
		glEndQuery(GL_SAMPLES_PASSED);
		int passed = glGetQueryObjecti(query, GL_QUERY_RESULT);
		glDeleteQueries(query);
		query = 0;
		if (guiBatch) frame.hud += passed;
		else frame.scene += passed;
	}

	private static final class Frame {
		ItemDisplayContext gpuHand, foilHand;
		GuiItemAtlas.SlotView plain, foil;
		int redraws, animated, foilGui, foilWorld, hud, scene;

		boolean valid(boolean inventory, boolean swapped) {
			return plain != null && foil != null && !plain.equals(foil) && redraws == 0 && animated == 1 && foilGui > 0 && hud > 0
					&& (inventory || foilWorld > 0 && scene > 0 && gpuHand != null && foilHand != null && gpuHand != foilHand
					&& (gpuHand == ItemDisplayContext.FIRST_PERSON_LEFT_HAND) == swapped);
		}

		@Override public String toString() {
			return "gear=" + gpuHand + " foil=" + foilHand + " gui=" + (plain != null) + "/" + (foil != null)
					+ " redraws=" + redraws + "/" + animated + " fallback=" + foilGui + "/" + foilWorld + " samples=" + hud + "/" + scene;
		}
	}
}
