package dev.engine_room.flywheel.actorcheck;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.github.tartaricacid.touhoulittlemaid.client.gui.entity.model.MaidWardrobeScreen;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.textures.GpuTexture;

import dev.engine_room.flywheel.api.gui.BundledPage;
import dev.engine_room.flywheel.api.gui.BundledPanel;
import io.github.tt432.dokimobs.screen.CosPackExportScreen;
import io.github.tt432.dokimobs.screen.CosPackLibraryScreen;
import mods.flammpfeil.slashblade.capability.slashblade.BladeStateAccess;
import mods.flammpfeil.slashblade.client.renderer.gui.BladeInspectionScreen;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.ClientCommandHandler;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.settings.KeyModifier;

import static dev.engine_room.flywheel.actorcheck.Control.*;

/** Real screens, private embedded pages and the original host previews; no file save or protected assets. */
final class ClientScene {
	private static final String LIBRARY = "flywheel.webui.bundle";
	private final Set<String> captures = new HashSet<>();
	private GpuTexture lastTexture, preview;
	private boolean pickedExample, waitingForFocus;
	private BundledPage.Bundle runtime;
	private Throwable error;
	private int phase, frames, stable, worldFrames;
	private ItemStack held;
	private boolean finished, deferred;

	private static Object read(Object instance, Class<?> type, String name) throws ReflectiveOperationException {
		var field = type.getDeclaredField(name);
		field.setAccessible(true);
		return field.get(instance);
	}

	private static Object read(Object instance, String name) throws ReflectiveOperationException {
		return read(instance, instance.getClass(), name);
	}

	private static BundledPanel panel(Screen screen) throws ReflectiveOperationException {
		String field = switch (screen.getClass().getSimpleName()) {
			case "SkinSelector", "MaidWardrobeScreen" -> "panel";
			default -> "web";
		};
		return (BundledPanel) read(screen, field);
	}

	private void next() {
		LOG.info("PANEL_STEP {} frames={}", phase++, frames);
		frames = stable = 0;
	}

	// Queue the click on the actual mapping after checking its registration. The normal
	// tick/frame listeners must open the screen. No global keyboard events are sent.
	private static void shortcut(Minecraft mc, String name, int key) throws ReflectiveOperationException {
		var mapping = KeyMapping.get(name);
		check(mapping != null && Arrays.asList(mc.options.keyMappings).contains(mapping), "Unregistered " + name);
		check(mapping.getKey().getValue() == key && mapping.getKeyModifier() == KeyModifier.ALT, "Binding " + name);
		String label = Component.translatable(mapping.getName()).getString();
		String category = mapping.getCategory().label().getString();
		check(!label.equals(name) && !category.startsWith("key.category."), "Missing label for " + name);
		LOG.info("PANEL_SHORTCUT category={} name={} key=Alt+{}", category, label, (char) key);
		var count = KeyMapping.class.getDeclaredField("clickCount");
		count.setAccessible(true);
		check(count.getInt(mapping) == 0, "Click already queued for " + name);
		count.setInt(mapping, 1);
	}

	private static MouseButtonEvent pointer(BundledPanel p, int x, int y) {
		return new MouseButtonEvent(p.guiX(x), p.guiY(y), new MouseButtonInfo(0, 0));
	}

	private void click(Screen screen, BundledPanel p, int x, int y) {
		var button = pointer(p,x,y);
		screen.mouseMoved(button.x(), button.y());
		check(screen.mouseClicked(button,false), "Mouse down " + phase);
		check(screen.mouseReleased(button), "Mouse up " + phase);
	}

	private boolean captured(Minecraft mc, String name) throws ReflectiveOperationException {
		// A newly painted texture can become ready in Pre after this frame already
		// extracted the native fallback. Wait for completed composition, including UI changes.
		var p = panel(mc.screen);
		if (p != null && p.ready() && (!((BundledPage)read(p, "page")).settled()
				|| !java.util.Objects.equals(read(p, "sent"), read(p, "requested")))) {
			stable = 0;
			return false;
		}
		if (++stable < 5) return false;
		if (captures.add(name)) ActorViewer.capture(mc, name);
		return has("captured." + name);
	}

	private int selection(Screen screen) throws ReflectiveOperationException {
		var list = read(screen, CosPackExportScreen.class, "panel");
		return ((List<?>) read(list, "selected")).size();
	}

	private static int live() throws ReflectiveOperationException {
		return ((List<?>) read(null, BundledPanel.class, "ACTIVE")).size();
	}

	private GpuTexture texture(BundledPanel p) throws ReflectiveOperationException {
		return ((TextureTarget) read(p, "target")).getColorTexture();
	}

	private void released() throws ReflectiveOperationException {
		check(live() == 0, "Not all panels retired at step " + phase);
		check(lastTexture.isClosed(), "Previous texture still alive at step " + phase);
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public void before(RenderFrameEvent.Pre event) {
		var mc = Minecraft.getInstance();
		if (phase != 18 || deferred || error != null || mc.screen == null) return;
		try {
			// Close after extraction but before the UI blit. A submitted view must survive
			// until Post, then disappear before the next frame.
			var page = panel(mc.screen);
			if (!(boolean)read(page,"extracted")) return;
			mc.screen.onClose();
			check(!lastTexture.isClosed(), "Submitted texture was destroyed too early");
			deferred = true;
		} catch (Throwable problem) {
			error = problem;
			if (mc.screen != null) mc.setScreen(null);
		}
	}

	// The host retires texture views in Post. Observe it after normal-priority listeners.
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public void after(RenderFrameEvent.Post event) {
		var mc = Minecraft.getInstance();
		if (phase == 0 || mc.player == null || mc.getOverlay() != null || error != null || finished) return;
		mc.getToastManager().clear(); // Keep one-off recipe/advancement toasts off the fixture screenshots.
		try {
			if (!mc.isWindowActive()) {
				if (!waitingForFocus) LOG.info("PANEL_WAIT_FOCUS step={}", phase);
				waitingForFocus = true;
				return;
			}
			waitingForFocus = false;
			if (++frames < 10) return;
			check(frames < 4800, "Panel timeout " + phase);
			Screen screen = mc.screen;
			if (screen == null) {
				if (phase == 8 || phase == 17 || phase == 20 || phase == 22)
					check(frames < 180, "Shortcut or command did not open its screen, step " + phase);
				return;
			}
			var p = panel(screen);
			if (p != null && phase > 1) {
				check(!p.failed(), "Page failed to boot " + phase);
				if (!p.ready()) return;
				check(BundledPage.runtime() == runtime, "Runtime changed on " + screen.getClass().getName());
			}
			switch (phase) {
				case 1 -> {
					check(screen instanceof BladeInspectionScreen && p.failed() && !p.ready(), "No-lib fallback");
					if (!captured(mc, "blade-native")) return;
					screen.onClose();
					System.setProperty(LIBRARY, System.getenv("FW_GUI_TEST_BUNDLE"));
					// Cancel a cold load and immediately reuse the runtime with another mod.
					mc.setScreen(new CosPackLibraryScreen());
					check(live() == 1, "Catalog not loading");
					runtime = BundledPage.runtime();
					mc.screen.onClose();
					check(live() == 0, "Abandoned page");
					BladeInspectionScreen.inspect(mc);
					next();
				}
				case 2 -> {
					check(screen instanceof BladeInspectionScreen && live() == 1, "Expected one inspection page");
					if (!captured(mc, "blade-open")) return;
					lastTexture = texture(p);
					var button = pointer(p,100,431);
					check(screen.mouseClicked(button,false), "Focus test press");
					// Simulate the exact loss callback between GLFW press and release.
					var focus = Window.class.getDeclaredMethod("onFocus",long.class,boolean.class);
					focus.setAccessible(true);
					var window = mc.getWindow();
					focus.invoke(window,window.handle(),false);
					try {
						check(!screen.mouseReleased(button), "Inactive release");
					} finally {
						focus.invoke(window,window.handle(),true);
					}
					next();
				}
				case 3 -> {
					check((boolean) read(screen,"split"), "Lost focus triggered a command");
					click(screen,p,116,430);
					next();
				}
				case 4 -> {
					if ((boolean) read(screen,"split")) return;
					if (!captured(mc,"blade-sheathed")) return;
					check(screen.mouseClicked(pointer(p,245,265),false), "Drag press");
					screen.mouseDragged(pointer(p,314,218),18,-11);
					screen.mouseReleased(pointer(p,314,218));
					screen.mouseScrolled(p.guiX(320),p.guiY(215),0,1);
					check((float)read(screen,"zoom") > 1 && (float)read(screen,"yaw") != 0, "Zoom/drag");
					click(screen,p,470,430);
					next();
				}
				case 5 -> {
					if ((float)read(screen,"zoom") != 1 || (float)read(screen,"yaw") != 0) return;
					click(screen,p,320,430);
					next();
				}
				case 6 -> {
					if ((float)read(screen,"yaw") != 180) return;
					check(ItemStack.matches(held,mc.player.getMainHandItem()), "Changed live blade");
					click(screen,p,900,64);
					next();
				}
				case 8 -> {
					if (!captured(mc,"catalog-local")) return;
					check(live() == 1 && !((List<?>)read(screen, "shown")).isEmpty(), "No catalog");
					click(screen,p,125,202);
					next();
				}
				case 9 -> {
					if (selection(screen) != 1) return;
					if (!captured(mc,"catalog-picked")) return;
					click(screen,p,501,132);
					next();
				}
				case 10 -> {
					if ((boolean)read(screen,"localOnly")) return;
					check(screen.mouseScrolled(p.guiX(150),p.guiY(230),0,-1),"Wheel");
					next();
				}
				case 11 -> {
					if ((int)read(screen,"page") != 1) return;
					click(screen,p,102,136);
					for (int codepoint : "sheep".codePoints().toArray())
						screen.charTyped(new CharacterEvent(codepoint));
					next();
				}
				case 12 -> {
					if (!"sheep".equals(read(screen,"query"))) return;
					check(((List<?>)read(screen,"shown")).size() == 1, "Search by registry id");
					if (!captured(mc,"catalog-search")) return;
					lastTexture = texture(p);
					mc.getWindow().setWindowed(1003,687);
					next();
				}
				case 13 -> {
					if (!lastTexture.isClosed()) return;
					check(selection(screen) == 1, "Selection lost on resize");
					if (!captured(mc,"catalog-resized")) return;
					lastTexture = texture(p);
					click(screen,p,781,187);
					next();
				}
				case 14 -> {
					if (selection(screen) != 0) return;
					click(screen,p,795,63);
					next();
				}
				case 15 -> {
					if (p != null) return;
					released();
					check(screen instanceof CosPackExportScreen, "Original catalog");
					screen.keyPressed(new KeyEvent(256,0,0));
					signal("panels.offhand");
					next();
				}
				case 17 -> {
					check(read(screen,"hand") == InteractionHand.OFF_HAND, "Offhand blade");
					if (!captured(mc,"blade-offhand")) return;
					lastTexture = texture(p);
					next();
				}
				case 20, 22, 24 -> {
					String expected = switch (phase) {
						case 20 -> "GunAppearanceScreen";
						case 22 -> "SkinSelector";
						default -> "MaidWardrobeScreen";
					};
					check(screen.getClass().getSimpleName().equals(expected), "Expected " + expected);
					check(p != null && live() == 1 && !texture(p).isClosed(), "Panel overlap or missing target");
					if (phase == 22) {
						if (!pickedExample) {
							if (!captured(mc, "shared-default")) return;
							// The clean client has the default row and the shipped Steve example.
							click(screen, p, 135, 242);
							pickedExample = true;
							stable = 0;
							return;
						}
						var card = ((Object[]) read(screen, "cards"))[0];
						if (card == null || (int) read(screen, "redraws") < 6) return;
						preview = ((TextureTarget) read(read(card, "surface"), "target")).getColorTexture();
						check(!preview.isClosed(), "YSM preview not live");
					}
					if (!captured(mc, "shared-" + expected)) return;
					lastTexture = texture(p);
					mc.setScreen(null);
					next();
				}
				default -> {}
			}
		} catch (Throwable problem) {
			error = problem;
			if (mc.screen != null) mc.setScreen(null);
		}
	}

	boolean frame(Minecraft mc) throws Throwable {
		if (error != null) throw error;
		if (!has("panels.equipped") || ++worldFrames < 24) return false;
		if (phase == 0) {
			var stack = mc.player.getMainHandItem();
			if (stack.isEmpty() || BladeStateAccess.of(stack.copy()).orElseThrow().getKillCount() != 123) return false;
			held = stack.copy();
			System.clearProperty(LIBRARY);
			BladeInspectionScreen.inspect(mc);
			next();
		} else if (phase == 7) {
			released();
			shortcut(mc, "Open Export Scrren", 'E'); // Preserve the existing mapping key in options.txt.
			next();
		} else if (phase == 16 && !mc.player.getOffhandItem().isEmpty()) {
			shortcut(mc, "key.slashblade.inspect", 'B');
			next();
		} else if (phase == 18) {
			// This callback can precede another mod's Post listener in the same frame.
			if (frames++ == 0) return false;
			check(deferred, "No close between extraction and composition");
			released();
			signal("panels.cycle");
			next();
		} else if (phase == 19 && !mc.player.getMainHandItem().isEmpty()) {
			check(ClientCommandHandler.runCommand("tacz_skins"), "Missing TaCZ command");
			next();
		} else if (phase == 21) {
			released();
			check(ClientCommandHandler.runCommand("ysm_skins"), "Missing YSM command");
			next();
		} else if (phase == 23) {
			released();
			check(preview != null && preview.isClosed(), "YSM preview still live");
			var maids = mc.level.getEntitiesOfClass(EntityMaid.class, mc.player.getBoundingBox().inflate(10));
			if (maids.isEmpty()) return false;
			mc.setScreen(new MaidWardrobeScreen(maids.getFirst()));
			next();
		} else if (phase == 25) {
			released();
			finished = true;
			LOG.info("PANEL_CLIENT_PASS fallback cancel focus drag zoom blade offhand catalog wheel search resize release shared=5");
		}
		return finished;
	}
}
