package dev.engine_room.flywheel.protectedprobe;

import com.mojang.logging.LogUtils;
import com.tacz.guns.client.renderer.item.ItemSkins;

/** Viewer A, phase 1. Neither switching pipelines nor rebuilding a mesh should need a second grant. */
final class IrisHandCheck {
	private ItemSkins.DisplayModel grant = ItemSkins.model(Probe.TARGET);
	private final long revision = ItemSkins.revision(Probe.TARGET);
	private boolean shaders = true;
	private int frames, stable;

	IrisHandCheck() {
		if (grant == null || revision <= 0) throw new AssertionError("Missing initial hand grant");
		ShaderCheck.toggle(true);
	}

	boolean running() {
		return grant != null;
	}

	void tick() {
		ShaderCheck.verify(shaders);
		if (ItemSkins.model(Probe.TARGET) != grant || ItemSkins.revision(Probe.TARGET) != revision)
			throw new AssertionError("Shader toggle changed the hand grant");
		if (++frames > 600)
			throw new AssertionError("Hand did not stabilize with shaders=" + shaders + " "
					+ GunCheck.status() + " " + PartCheck.layers());
		if (frames < 5) return;
		if (!(shaders ? GunCheck.irisHand() : GunCheck.returnHand()) || !PartCheck.irisHandLayers()
				|| !SlotCheck.matches(Probe.A, 1, Probe.TARGET)) {
			stable = 0;
			if (frames == 5 || frames % 120 == 0)
				LogUtils.getLogger().info("IRIS_HAND_WAIT shaders={} frames={} {} {}",
						shaders, frames, GunCheck.status(), PartCheck.layers());
			return;
		}
		if (++stable < 5) return;
		if (Probe.OPTICS && shaders && OpticCheck.start(net.minecraft.client.Minecraft.getInstance(), true)) {
			stable = 0;
			return;
		}
		LogUtils.getLogger().info("{} frames={} vertices={} revision={} {} {}",
				shaders ? "IRIS_HAND_PASS" : "IRIS_HAND_RETURN", stable, GunCheck.MARE, revision,
				GunCheck.status(), PartCheck.layers());
		if (shaders) {
			ShaderCheck.toggle(false);
			shaders = false;
			frames = stable = 0;
		} else {
			grant = null;
		}
	}
}
