package dev.engine_room.flywheel.protectedprobe;

import static org.lwjgl.opengl.GL11C.GL_NO_ERROR;
import static org.lwjgl.opengl.GL11C.glGetError;
import static org.lwjgl.opengl.GL15C.*;

import java.lang.reflect.Field;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import com.tacz.guns.api.DefaultAssets;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.client.gui.GunSmithTableScreen;
import com.tacz.guns.client.gui.components.GunPackList;
import com.tacz.guns.client.gui.components.TaczImageButton;
import com.tacz.guns.client.gui.components.smith.ResultButton;
import com.tacz.guns.client.gui.preview.GunPreviewRenderState;
import com.tacz.guns.client.renderer.item.ItemSkins;
import com.tacz.guns.crafting.GunSmithTableRecipe;
import com.tacz.guns.crafting.result.GunSmithTableResult;
import com.tacz.guns.resource.CommonAssetsManager;
import com.tacz.guns.resource.network.CommonNetworkCache;
import com.tacz.guns.resource.pojo.data.block.TabConfig;
import com.tacz.guns.resource.pojo.data.recipe.TableRecipe;

import dev.engine_room.flywheel.api.skin.ClientSkins;
import dev.engine_room.flywheel.api.skin.ItemSkinInstance;
import dev.engine_room.flywheel.api.skin.SkinPixels;
import dev.engine_room.flywheel.api.skin.SkinTextures;
import dev.engine_room.flywheel.api.skin.SkinUpdate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

/**
 * The dedicated server opens real TaCZ menus. A selects test recipes in the normal screen.
 * Only A's recipe list and a scratch key are local. No craft packet or inventory mutation.
 */
public final class WorkbenchCheck {
	private static Test test;
	private static boolean passed, drawing;
	private static int vertices, samples, scale;

	private WorkbenchCheck() {}

	static void install() {
		NeoForge.EVENT_BUS.addListener(ScreenEvent.Render.Pre.class, event -> {
			if (test != null) test.select(event.getScreen());
		});
		NeoForge.EVENT_BUS.addListener(ScreenEvent.Render.Post.class, event -> {
			if (test != null) test.afterExtraction(event.getScreen());
		});
	}

	// Called from RenderFrameEvent.Post once the ordinary combined phase-1 checks are ready.
	static boolean matches(Minecraft mc) {
		if (!Probe.WORKBENCH || !Probe.A.equals(mc.getUser().getName()))
			throw new AssertionError("Wrong workbench observer");
		if (passed) return true;
		if (test != null) throw new AssertionError("Already testing the workbench");
		test = new Test(mc);
		Probe.mark("bench.open0");
		return false;
	}

	static boolean running() {
		return test != null;
	}

	static boolean completedReload() {
		return passed;
	}

	static void tick(Minecraft mc) {
		if (test.closing) {
			if (!test.closed(mc)) return;
			test = null;
			passed = true;
			LogUtils.getLogger().info("WORKBENCH_PASS observer=A steps={} menus={} additional={} localMaterials=3 released=3",
					Step.REOPEN.ordinal(), Probe.MENUS, Probe.SHADERS ? 7 : 5);
			return;
		}
		if (!test.extracted) return;
		if (!test.completed || drawing || vertices != (test.mesh() ? 0 : GunCheck.ORIGINAL) || samples <= 0)
			throw new AssertionError("Workbench " + test.step + " incomplete: vertices=" + vertices + " samples=" + samples);
		LogUtils.getLogger().info("WORKBENCH_DRAW step={} collector={} independent={} samples={} guiScale={} zoom={}",
				test.step, vertices, test.mesh() ? GunCheck.MARE : 0, samples, scale, test.zoom());
		if (test.step == Step.HOT || test.step == Step.SHADER_HOT || test.step == Step.RELOADED_HOT)
			ColorwheelCheck.check(test.step.ordinal(), test.step == Step.SHADER_HOT);
		test.next();
	}

	// Only Test refers to optional TaCZ classes. The two vanilla mixin targets exist in YSM-only runs too.
	public static void begin(PictureInPictureRenderState state, int guiScale) {
		if (test == null || !test.isPanel(state)) return;
		if (drawing || test.completed || !test.extracted || guiScale < 1)
			throw new AssertionError("Unexpected workbench PIP");
		checkState();
		test.checkPanel(state);
		drawing = true;
		scale = guiScale;
		vertices = samples = 0;
		WorkbenchMeshCheck.begin(test.mesh());
		if (Probe.PARTS) PartCheck.panel(test.glass, test.row == 2);
	}

	public static boolean drawing() {
		return drawing;
	}

	static boolean bodyReady() {
		return samples > 0 || WorkbenchMeshCheck.bodyReady();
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
		int meshSamples = WorkbenchMeshCheck.end();
		if (Probe.PARTS) PartCheck.panelEnd(test.step.name(), test.zoom(), scale);
		if (test.mesh()) {
			if (vertices != 0 || samples != 0 || meshSamples <= 0) throw new AssertionError("Wrong independent preview pass");
			samples = meshSamples;
		} else if (meshSamples != 0) throw new AssertionError("Unexpected independent draw");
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
		HOST, RED, REBIND_AFTER_EXTRACTION, CYAN, DIRECT_GOLD, PLAIN_WHILE_GRANTED, REVOKE_AFTER_EXTRACTION, REVOKED,
		REVOKE_MESH_AFTER_EXTRACTION, SERVER_MESH, REOPEN, ZOOM, HOT, SHADER, SHADER_HOT, RELOADED, RELOADED_HOT
	}

	private static final class Test {
		private static final Identifier ADAPTER = Identifier.parse("tacz:display");
		private static final UUID COPY = new UUID(0, 0x776f726b);
		private static final Identifier KEY = ItemSkinInstance.key(COPY);
		private static final KeyEvent ENTER = new KeyEvent(GLFW.GLFW_KEY_ENTER, 0, 0);
		private static final List<Identifier> IDS = List.of(Identifier.parse("fwprobe:plain"),
				Identifier.parse("fwprobe:marked"), Identifier.parse("fwprobe:remote"));
		private final ClientSkins.Receiver receiver;
		private final SkinTextures textures;
		private final Identifier host;
		private final ItemSkins.DisplayModel original;
		private final SkinTextures.Binding originalBinding;
		private final Map<Identifier, TableRecipe> saved, recipes = new LinkedHashMap<>();
		private final Field filter, selected;
		private GunSmithTableScreen table;
		private GunCheck.Image image;
		private RenderType expected, glass;
		private int shaderFrames, stableShaderFrames, returnFrames;
		private LensView view = LensView.FRONT;
		private int lensSamples, visibleViews;
		private Step step = Step.HOST;
		private boolean extracted, completed, closing;
		private int session, menuId, previous, row = -1;
		private long revision;
		private java.util.concurrent.CompletableFuture<Void> reload;

		Test(Minecraft mc) {
			var holder = mc.level.getPlayerByUUID(Combined.HOLDER);
			if (holder == null || !Probe.TARGET.equals(ItemSkins.displayKey(holder.getMainHandItem())))
				throw new AssertionError("Missing live marked gun");
			if (mc.screen != null || mc.player.containerMenu != mc.player.inventoryMenu)
				throw new AssertionError("Unexpected initial screen");
			var stack = mc.player.getMainHandItem().copy();
			if (!GunCheck.GEAR.equals(ItemSkins.displayKey(stack)) || ItemSkins.revision(KEY) != 0 || KEY.equals(Probe.TARGET))
				throw new AssertionError("Bad workbench control stack");
			host = TimelessAPI.getGunDisplay(stack).orElseThrow().getModelTexture();
			if (CommonAssetsManager.get() != CommonNetworkCache.INSTANCE ||
					TimelessAPI.getCommonBlockIndex(DefaultAssets.DEFAULT_BLOCK_ID).isEmpty())
				throw new AssertionError("Expected synchronized TaCZ block and recipe data");
			saved = CommonNetworkCache.INSTANCE.tableRecipe;
			try {
				addRecipe(stack.copy());
				ItemSkinInstance.mark(stack, ADAPTER, GunCheck.GEAR, COPY);
				if (!KEY.equals(ItemSkins.displayKey(stack))) throw new AssertionError("Missing local preview key");
				addRecipe(stack);
				addRecipe(holder.getMainHandItem().copy());
				filter = field(GunSmithTableScreen.class, "filterList");
				selected = field(GunSmithTableScreen.class, "selectedRecipe");
				var registry = field(ClientSkins.class, "RECEIVERS");
				receiver = (ClientSkins.Receiver) ((Map<?, ?>) registry.get(null)).get(ADAPTER);
				textures = (SkinTextures) field(receiver.getClass(), "TEXTURES").get(null);
			} catch (ReflectiveOperationException e) {
				throw new AssertionError("Unexpected workbench or adapter layout", e);
			}
			original = ItemSkins.model(Probe.TARGET);
			originalBinding = textures.get(Probe.TARGET);
			if (original == null || originalBinding == null || original.asset.vertexCount() != GunCheck.MARE
					|| original.texture.equals(host)) throw new AssertionError("Missing live server mesh");
			CommonNetworkCache.INSTANCE.tableRecipe = recipes;
		}

		private static Field field(Class<?> owner, String key) throws NoSuchFieldException {
			var f = owner.getDeclaredField(key);
			f.setAccessible(true);
			return f;
		}

		// Confine the three outputs to this disposable client. The server never installs a free recipe.
		private void addRecipe(ItemStack stack) throws ReflectiveOperationException {
			var recipe = new TableRecipe();
			field(TableRecipe.class, "materials").set(recipe, List.of());
			field(TableRecipe.class, "result").set(recipe, new GunSmithTableResult(stack, TabConfig.TAB_PISTOL));
			recipes.put(IDS.get(recipes.size()), recipe);
		}

		boolean mesh() {
			return switch (step) {
				case SERVER_MESH, REOPEN, ZOOM, HOT, SHADER, SHADER_HOT, RELOADED, RELOADED_HOT -> true;
				default -> false;
			};
		}

		int zoom() {
			return step == Step.ZOOM || step == Step.HOT ? 90 : 70;
		}

		boolean isPanel(PictureInPictureRenderState state) {
			return state instanceof GunPreviewRenderState gun && gun.item() instanceof GunPreviewRenderState.WorkbenchItem;
		}

		void checkPanel(PictureInPictureRenderState state) {
			var gun = (GunPreviewRenderState) state;
			if (gun.x0() != table.getLeftPos() + 3 || gun.y0() != table.getTopPos() + 16
					|| gun.x1() - gun.x0() != 128 || gun.y1() - gun.y0() != 99 || gun.scale() != zoom()
					|| gun.scissorArea() == null || gun.bounds() == null)
				throw new AssertionError("Incorrect workbench panel or zoom");
		}

		void select(Screen screen) {
			if (!(screen instanceof GunSmithTableScreen current)) return;
			var mc = Minecraft.getInstance();
			if (closing || extracted || (table != null && table != current) || mc.screen != current
					|| current.getMenu() != mc.player.containerMenu || !DefaultAssets.DEFAULT_BLOCK_ID.equals(current.getMenu().getBlockId())
					|| CommonNetworkCache.INSTANCE.tableRecipe != recipes)
				throw new AssertionError("Unexpected or detached workbench screen");
			try {
				if (table == null) {
					table = current;
					menuId = table.getMenu().containerId;
					if (menuId <= 0 || menuId == previous) throw new AssertionError("Expected a fresh server container");
					// With a gun equipped the automatic hand filter hides every other gun.
					((GunPackList) filter.get(table)).setByHandSelected(false);
					table.init();
				}
				boolean shaders = step == Step.SHADER || step == Step.SHADER_HOT;
				if (Probe.SHADERS) ShaderCheck.verify(shaders);
				int next = mesh() || shaders ? 2 : step == Step.HOST || step == Step.PLAIN_WHILE_GRANTED ? 0 : 1;
				if (row != next) {
					var buttons = table.children().stream().filter(ResultButton.class::isInstance).map(ResultButton.class::cast).toList();
					if (buttons.size() != IDS.size()) throw new AssertionError("Recipe buttons: " + buttons.size());
					buttons.get(next).onPress(ENTER);
					row = next;
				}
				if (step == Step.ZOOM) {
					table.children().stream().filter(TaczImageButton.class::isInstance).map(TaczImageButton.class::cast)
							.filter(b -> b.getX() == table.getLeftPos() + 5 && b.getY() == table.getTopPos() + 5)
							.findFirst().orElseThrow().onPress(ENTER);
				}
				var input = (GunSmithTableRecipe) selected.get(table);
				if (input == null || !input.getId().equals(IDS.get(row)) || input.getResult() != recipes.get(IDS.get(row)).getResult())
					throw new AssertionError("Wrong recipe selected at " + step);
				if (next == 2 && !Probe.TARGET.equals(ItemSkins.modelKey(input.getOutput())))
					throw new AssertionError("Missing independent server mesh");
				if (step == Step.REVOKE_MESH_AFTER_EXTRACTION && !KEY.equals(ItemSkins.modelKey(input.getOutput())))
					throw new AssertionError("Missing scratch mesh before withdrawal");
			} catch (ReflectiveOperationException e) {
				throw new AssertionError("Workbench selection failed", e);
			}
		}

		void afterExtraction(Screen screen) {
			if (table == null || screen != table) return;
			// The stale layer must see the host even if a recycled texture name now denotes a new grant.
			if (step == Step.REBIND_AFTER_EXTRACTION) {
				var old = textures.get(KEY);
				replace(null);
				bind(0xff00ffff);
				var current = textures.get(KEY);
				if (!old.base().equals(current.base()) || old.iconIdentity() == current.iconIdentity())
					throw new AssertionError("Did not exercise a recycled texture slot");
			} else if (step == Step.REVOKE_AFTER_EXTRACTION || step == Step.REVOKE_MESH_AFTER_EXTRACTION) {
				replace(null);
			}
			checkServerBinding();
			boolean colored = step == Step.RED || step == Step.CYAN || step == Step.DIRECT_GOLD;
			if (colored && (image == null || !image.open() || ItemSkins.revision(KEY) != revision))
				throw new AssertionError("Missing workbench material");
			var texture = colored ? textures.get(KEY).base() : host;
			expected = mesh() ? null : RenderTypes.entityCutout(texture);
			glass = RenderTypes.entityTranslucent(texture);
			extracted = true;
		}

		void next() {
			extracted = completed = false;
			if (step == Step.SERVER_MESH || step == Step.HOT || step == Step.SHADER_HOT || step == Step.RELOADED_HOT) {
				if (image != null || textures.get(KEY) != null || ItemSkins.revision(KEY) != 0 || ItemSkins.model(KEY) != null)
					throw new AssertionError("Preview binding survived removal");
				closing = true;
				Probe.mark("bench.closing" + session + "." + menuId);
				table.onClose();
				table = null;
				return;
			}
			step = Step.values()[step.ordinal() + 1];
			if (step == Step.RED) bind(0xffff0000);
			if (step == Step.DIRECT_GOLD) bind(0xffffc000);
			if (step == Step.REVOKE_MESH_AFTER_EXTRACTION) {
				// An in-memory alias of the authorized asset. Its binding, icon identity and lifetime are independent.
				var asset = original.asset;
				receiver.replaceModel(new SkinUpdate(ADAPTER, KEY, ++revision, asset.palette(), asset.icon()), asset);
				var alias = ItemSkins.model(KEY);
				if (alias == null || alias == original || alias.asset != asset || ItemSkins.revision(KEY) != revision
						|| !alias.texture.equals(original.texture) || textures.get(KEY).iconIdentity() == originalBinding.iconIdentity())
					throw new AssertionError("Missing independent scratch binding");
				checkServerBinding();
			}
		}

		boolean closed(Minecraft mc) {
			if (!Probe.has("bench.closed" + session + "." + menuId)) return false;
			if (reload != null) {
				if (!reload.isDone() || mc.getOverlay() != null) return false;
				reload.join();
				reload = null;
				WorkbenchMeshCheck.reloaded();
				SlotCheck.reloaded(mc);
			}
			if (mc.screen != null || mc.player.containerMenu != mc.player.inventoryMenu || drawing
					|| CommonNetworkCache.INSTANCE.tableRecipe != recipes)
				throw new AssertionError("Workbench screen survived menu close");
			checkServerBinding();
			if (Probe.SHADERS && step == Step.HOT) {
				if (shaderFrames++ == 0) {
					ShaderCheck.toggle(true);
					return false;
				}
				ShaderCheck.verify(true);
				if (shaderFrames > 600) throw new AssertionError("Iris views did not stabilize at " + view);
				var holder = mc.level.getPlayerByUUID(Combined.HOLDER);
				if (holder == null || Math.abs(mc.player.getX() - holder.getX() - view.x) > 0.01
						|| Math.abs(mc.player.getZ() - holder.getZ() - view.z) > 0.01) return false;
				if (shaderFrames < 5 || !GunCheck.shaderWorld()) {
					stableShaderFrames = 0;
					lensSamples = 0;
					return false;
				}
				lensSamples += PartCheck.worldGlassSamples();
				if (++stableShaderFrames < 5) return false;
				LogUtils.getLogger().info("WORKBENCH_IRIS_LENS view={} frames=5 samples={}", view, lensSamples);
				if (lensSamples > 0) visibleViews++;
				if (view != LensView.RETURN) {
					view = LensView.values()[view.ordinal() + 1];
					lensSamples = stableShaderFrames = 0;
					Probe.mark(view.request());
					return false;
				}
				if (visibleViews == 0) throw new AssertionError("No visible third-person Iris lens in any view");
				step = Step.SHADER;
			}
			if (step == Step.HOT || step == Step.SHADER_HOT) {
				if (step == Step.SHADER_HOT) {
					if (returnFrames++ == 0) {
						ShaderCheck.toggle(false);
						return false;
					}
					ShaderCheck.verify(false);
					if (returnFrames < 5 || !GunCheck.shaderReturn()) return false;
				}
				step = Step.RELOADED;
				reload = mc.reloadResourcePacks();
				return false;
			}
			if (session + 1 < Probe.MENUS) {
				session++;
				previous = menuId;
				row = -1;
				if (session == 1) step = Step.REOPEN;
				closing = false;
				Probe.mark("bench.open" + session);
				return false;
			}
			CommonNetworkCache.INSTANCE.tableRecipe = saved;
			return true;
		}

		private void checkServerBinding() {
			if (ItemSkins.model(Probe.TARGET) != original || textures.get(Probe.TARGET) != originalBinding
					|| ItemSkins.revision(Probe.TARGET) != originalBinding.revision())
				throw new AssertionError("Changed the actual server binding during the workbench check");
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
