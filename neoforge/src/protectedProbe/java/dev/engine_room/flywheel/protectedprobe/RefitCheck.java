package dev.engine_room.flywheel.protectedprobe;

import java.util.Objects;

import com.mojang.logging.LogUtils;
import com.tacz.guns.api.item.IAttachment;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.attachment.AttachmentType;
import com.tacz.guns.client.animation.screen.RefitTransform;
import com.tacz.guns.client.gui.GunRefitScreen;
import com.tacz.guns.client.gui.components.refit.GunAttachmentSlot;
import com.tacz.guns.client.gui.components.refit.InventoryAttachmentSlot;
import com.tacz.guns.client.gui.components.refit.RefitUnloadButton;
import com.tacz.guns.client.renderer.item.ItemSkins;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.world.item.ItemStack;

/** Exercise the real screen buttons and server responses. Only B operates the UI. */
final class RefitCheck {
	private static final KeyEvent ENTER = new KeyEvent(257, 0, 0);
	private record Step(AttachmentType type, String insert, int mask) {}
	private static final Step[] STEPS = {
			new Step(AttachmentType.NONE, null, 15),
			new Step(AttachmentType.GRIP, null, 13),
			new Step(AttachmentType.MUZZLE, "brake", 28),
			new Step(AttachmentType.GRIP, "grip", 30),
			new Step(AttachmentType.MUZZLE, null, 14),
			new Step(AttachmentType.MUZZLE, "muzzle", 15),
			new Step(AttachmentType.NONE, null, 15)
	};
	private final boolean observer;
	private final String role, other;
	private final ItemSkins.DisplayModel grant = ItemSkins.model(Probe.TARGET);
	private final long revision = ItemSkins.revision(Probe.TARGET);
	private final int uploads = GunCheck.replacementUploads();
	private final SlotCheck.Icon icon;
	private int step, elapsed, stable;
	private boolean sent, ready;

	RefitCheck(boolean observer) {
		this.observer = observer;
		role = observer ? Probe.A : Probe.B;
		other = observer ? Probe.B : Probe.A;
		var mc = Minecraft.getInstance();
		icon = SlotCheck.resolve(mc, held(mc), 1);
		if (!observer) mc.setScreen(new GunRefitScreen());
	}

	boolean done() {
		return step == STEPS.length;
	}

	private static ItemStack held(Minecraft mc) {
		return mc.level.players().stream().filter(p -> Probe.B.equals(p.getGameProfile().name()))
				.findFirst().orElseThrow().getMainHandItem();
	}

	static String id(ItemStack stack) {
		if (stack.isEmpty()) return null;
		var key = ((IAttachment) stack.getItem()).getAttachmentId(stack);
		if (!"fwprobe".equals(key.getNamespace())) throw new AssertionError("Other attachment " + key);
		return key.getPath();
	}

	static boolean press(Minecraft mc, AttachmentType type, String insert) {
		if (!(mc.screen instanceof GunRefitScreen menu)) throw new AssertionError("Refit screen closed");
		if (RefitTransform.getOpeningProgress() < 1 || RefitTransform.getTransformProgress() < 1) return false;
		if (RefitTransform.getCurrentTransformType() != type) {
			var slot = menu.children().stream().filter(it -> it instanceof GunAttachmentSlot button && button.getType() == type)
					.map(GunAttachmentSlot.class::cast).findFirst().orElseThrow();
			if (!slot.isAllow()) throw new AssertionError("Disabled mount " + type);
			slot.onPress(ENTER);
			return false;
		}
		if (insert == null) {
			menu.children().stream().filter(RefitUnloadButton.class::isInstance).map(RefitUnloadButton.class::cast)
					.findFirst().orElseThrow().onPress(ENTER);
		} else {
			menu.children().stream().filter(InventoryAttachmentSlot.class::isInstance).map(InventoryAttachmentSlot.class::cast)
					.filter(it -> insert.equals(id(mc.player.getInventory().getItem(it.getSlotIndex()))))
					.findFirst().orElseThrow(() -> new AssertionError("Cannot install " + insert)).onPress(ENTER);
		}
		return true;
	}

	private boolean state(Minecraft mc, int mask) {
		var item = held(mc);
		if (!Probe.TARGET.equals(ItemSkins.displayKey(item))
				|| !Objects.equals(observer ? Probe.TARGET : null, ItemSkins.modelKey(item)))
			throw new AssertionError("Wrong refit identity");
		var gun = (IGun) item.getItem();
		String muzzle = (mask & 16) != 0 ? "brake" : (mask & 1) != 0 ? "muzzle" : null;
		if (!Objects.equals(muzzle, id(gun.getAttachment(item, AttachmentType.MUZZLE)))
				|| !Objects.equals((mask & 2) != 0 ? "grip" : null, id(gun.getAttachment(item, AttachmentType.GRIP)))
				|| !"scope".equals(id(gun.getAttachment(item, AttachmentType.SCOPE)))) return false;
		if (!icon.equals(SlotCheck.resolve(mc, item, 1))) throw new AssertionError("Attachment changed the base icon");
		if (!observer) {
			int loose = 0;
			var inv = mc.player.getInventory();
			for (int i = 0; i < inv.getContainerSize(); ++i) {
				var part = inv.getItem(i);
				if (part.getItem() instanceof IAttachment) {
					int bit = switch (id(part)) {
						case "muzzle" -> 1;
						case "grip" -> 2;
						case "brake" -> 16;
						default -> throw new AssertionError("Unexpected loose attachment");
					};
					if (part.getCount() != 1 || (loose & bit) != 0) throw new AssertionError("Duplicate loose attachment");
					loose |= bit;
				}
			}
			if (loose != (31 ^ mask)) return false;
		}
		return true;
	}

	void tick(Minecraft mc) {
		if (++elapsed > 1200) throw new AssertionError("Refit stalled " + step + " " + GunCheck.status() + " " + PartCheck.layers());
		if (grant != ItemSkins.model(Probe.TARGET) || revision != ItemSkins.revision(Probe.TARGET)
				|| uploads != GunCheck.replacementUploads() || Receipt.models() != (observer ? 1 : 0) || Receipt.clears() != 0)
			throw new AssertionError("Refit changed grant or re-uploaded the protected body");
		String key = ".refit" + step;
		if (ready) {
			if (Probe.has(other + key)) {
				step++;
				sent = ready = false;
				stable = elapsed = 0;
			}
			return;
		}
		var action = STEPS[step];
		if (!observer && !sent) {
			if (step == 0) {
				if (RefitTransform.getOpeningProgress() < 1) return;
			} else if (action.type == AttachmentType.NONE) {
				mc.screen.onClose();
			} else if (!press(mc, action.type, action.insert)) return;
			sent = true;
		}
		if (!observer && step == STEPS.length - 1 && RefitTransform.getOpeningProgress() > 0) return;
		if (!state(mc, action.mask) || !GunCheck.refit(observer) || !PartCheck.refit(observer, action.mask)) {
			if (elapsed % 100 == 0) LogUtils.getLogger().info("REFIT_WAIT {} step={} {} {}", role, step,
					GunCheck.status(), PartCheck.layers());
			stable = 0;
			return;
		}
		if (++stable < 5) return;
		LogUtils.getLogger().info("REFIT_PASS {} step={} mask={} frames={} revision={} uploads={} {} {}",
				role, step, action.mask, stable, revision, uploads, GunCheck.status(), PartCheck.layers());
		Probe.mark(role + key);
		ready = true;
	}
}
