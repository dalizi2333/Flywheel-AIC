package dev.engine_room.flywheel.api.skin;

import org.jetbrains.annotations.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.world.entity.HumanoidArm;

/**
 * Render-thread handshake for an item that delegates its arms through NeoForge's RenderArmEvent.
 * Scope one call to AvatarRenderer.render{Left,Right}Hand. The item always owns the item draw.
 * Only an arm provider which actually submitted geometry should acknowledge it. A normal vanilla
 * arm outside a scope is unaffected. No player, asset or GPU ownership survives the call.
 */
public final class ArmSubmission implements AutoCloseable {
	private static @Nullable ArmSubmission current;
	private final @Nullable ArmSubmission previous;
	private final PoseStack pose;
	private final HumanoidArm side;
	private final boolean enabled;
	private boolean claimed;

	private ArmSubmission(PoseStack pose, HumanoidArm side, boolean enabled) {
		this.previous = current;
		this.pose = pose;
		this.side = side;
		this.enabled = enabled;
	}

	public static ArmSubmission begin(PoseStack pose, HumanoidArm side, boolean enabled) {
		return current = new ArmSubmission(pose, side, enabled);
	}

	public static @Nullable ArmSubmission matching(PoseStack pose, HumanoidArm side) {
		var call = current;
		return call != null && call.pose == pose && call.side == side ? call : null;
	}

	public boolean enabled() {
		return enabled;
	}

	public boolean claimed() {
		return claimed;
	}

	public void acknowledge() {
		if (current != this || !enabled || claimed) throw new IllegalStateException("Invalid arm acknowledgement");
		claimed = true;
	}

	@Override
	public void close() {
		if (current != this) throw new IllegalStateException("Unbalanced arm submission");
		current = previous;
	}
}
