package dev.engine_room.flywheel.protectedprobe;

import static dev.engine_room.flywheel.protectedprobe.Probe.*;

import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeUnit;

import com.mojang.logging.LogUtils;
import dev.engine_room.flywheel.api.skin.AppearanceMenu;
import dev.engine_room.flywheel.api.skin.AppearanceMenu.Status;
import dev.engine_room.flywheel.api.skin.ClientAppearance;
import dev.engine_room.flywheel.api.skin.ItemSkinInstance;
import dev.engine_room.flywheel.api.skin.SkinAvatarUpdate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.client.ClientCommandHandler;

/** Real application widgets and menu packets. No skin, CPU buffer, preview texture or screenshot is retained. */
final class WardrobeCheck {
	private static final Identifier ITEM_ADAPTER = Identifier.parse("tacz:display");
	private static final Identifier GUN = Identifier.parse("fwprobe:gear");
	private static final String PREFIX = AVATAR ? "ysm_aic.selector." : "tacz_aic.selector.";
	private static ClientAppearance direct;
	private static boolean opened, requested, confirmed, staleRequested;
	private static int checked = -1;
	private static long since;

	static boolean ready(Minecraft mc, boolean first, int phase) {
		if (checked == phase || phase == 0) return true;
		if (!first && phase != (AVATAR ? 1 : 5)) return true;
		if (first && phase != 1 && phase != (AVATAR ? 3 : 2)) return true;
		if (mc.getOverlay() != null || mc.player == null || mc.level == null) return false;
		int slot = AVATAR ? AppearanceMenu.SELF : first ? 0 : 1;
		var content = AVATAR ? SkinAvatarUpdate.TARGET : GUN;
		var adapter = AVATAR ? SkinAvatarUpdate.ADAPTER : ITEM_ADAPTER;
		if (!AVATAR) {
			boolean held = TARGET.equals(ItemSkinInstance.target(mc.player.getMainHandItem(), adapter, content));
			if (held == (phase == 2) || mc.player.getInventory().getSelectedSlot() != slot) return false;
		}

		if (!first) {
			if (direct == null) direct = ClientAppearance.open(adapter, content, TARGET, slot);
			var result = direct.menu();
			if (result == null) return false;
			require(result.status() == Status.READY && result.labels().isEmpty() && result.selected() == 0, "Unauthorized catalog");
			direct.close();
			direct = null;
			LogUtils.getLogger().info("WARDROBE_DENIED_PASS viewer=B options=0");
		} else if (!AVATAR && phase == 2) {
			require(direct != null, "Missing held-item ticket");
			if (!staleRequested) {
				direct.choose(AppearanceMenu.CLEAR);
				staleRequested = true;
				return false;
			}
			var result = direct.menu();
			if (result == null) return false;
			require(result.status() == Status.STALE, "A stale slot changed a gun");
			direct.close();
			direct = null;
			LogUtils.getLogger().info("WARDROBE_STALE_PASS changedSlot=true");
		} else if (!AVATAR && confirmed) {
			if (direct == null) {
				if (!elapsed()) return false;
				direct = ClientAppearance.open(adapter, content, TARGET, slot);
			}
			var result = direct.menu();
			if (result == null) return false;
			require(result.status() == Status.READY && result.selected() == 1, "Server lost the instance selection");
		} else {
			if (!opened) {
				if (mc.screen != null) return false;
				require(ClientCommandHandler.runCommand(AVATAR ? "ysm_skins" : "tacz_skins"), "Missing selector command");
				opened = true;
				since = System.nanoTime();
				return false;
			}
			if (mc.screen == null || !elapsed()) return false;
			var dialog = dialog(mc);
			var result = dialog.menu();
			if (result == null) return false;
			if (phase == 3) {
				require(result.status() == Status.LOCKED && result.labels().isEmpty() && button(mc, "restore") == null,
						"Forced appearance can be overridden");
				mc.screen.onClose();
				LogUtils.getLogger().info("WARDROBE_LOCK_PASS viewer=A");
			} else {
				require(result.status() == Status.READY && result.labels().equals(List.of("mare_io"))
						&& TARGET.equals(result.target()), "Wrong appearance catalog");
				if (!requested) {
					require(result.selected() == 0, "Implicit application");
					click(mc, "server");
					requested = true;
					return false;
				}
				if (result.selected() == 0) {
					click(mc, "wear");
					return false;
				}
				require(result.selected() == 1, "Selection not acknowledged");
				mc.screen.onClose();
				opened = false;
				confirmed = true;
				since = System.nanoTime();
				LogUtils.getLogger().info("WARDROBE_SELECT_PASS viewer=A index=1");
				if (!AVATAR) return false;
			}
		}
		checked = phase;
		return true;
	}

	private static boolean elapsed() {
		return System.nanoTime() - since >= TimeUnit.MILLISECONDS.toNanos(300);
	}

	private static ClientAppearance dialog(Minecraft mc) {
		try {
			var field = mc.screen.getClass().getDeclaredField("dialog");
			field.setAccessible(true);
			return (ClientAppearance) field.get(mc.screen);
		} catch (ReflectiveOperationException failure) {
			throw new AssertionError("Unexpected selector screen", failure);
		}
	}

	private static Button button(Minecraft mc, String id) {
		var text = Component.translatable(PREFIX + id).getString();
		return mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
				.filter(b -> b.visible && b.active && text.equals(b.getMessage().getString()))
				.min(Comparator.comparingInt(Button::getX)).orElse(null);
	}

	private static void click(Minecraft mc, String id) {
		var screen = mc.screen;
		var button = button(mc, id);
		require(button != null, "Inactive selector control " + id);
		var event = new MouseButtonEvent(button.getX() + button.getWidth() / 2.0, button.getY() + 7, new MouseButtonInfo(0, 0));
		require(screen.mouseClicked(event, false), "Selector missed button");
		screen.mouseReleased(event);
	}

	private static void require(boolean condition, String failure) {
		if (!condition) throw new AssertionError(failure);
	}
}
