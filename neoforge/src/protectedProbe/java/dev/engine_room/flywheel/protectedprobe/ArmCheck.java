package dev.engine_room.flywheel.protectedprobe;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.engine_room.flywheel.api.skin.ArmSubmission;
import net.minecraft.world.entity.HumanoidArm;

final class ArmCheck {
	static void exercise() {
		var pose = new PoseStack();
		try (var arm = ArmSubmission.begin(pose, HumanoidArm.LEFT, true)) {
			if (ArmSubmission.matching(pose, HumanoidArm.RIGHT) != null
					|| ArmSubmission.matching(new PoseStack(), HumanoidArm.LEFT) != null || arm.claimed())
				throw new AssertionError("Unrelated arm claimed");
			try (var nested = ArmSubmission.begin(pose, HumanoidArm.RIGHT, false)) {
				if (nested.enabled() || ArmSubmission.matching(pose, HumanoidArm.LEFT) != null)
					throw new AssertionError("Arm scope bleed");
				mustReject(nested);
				mustReject(arm);
			}
			if (ArmSubmission.matching(pose, HumanoidArm.LEFT) != arm)
				throw new AssertionError("Outer arm lost");
			arm.acknowledge();
			if (!arm.claimed()) throw new AssertionError("Missing receipt");
			mustReject(arm);
		}
		if (ArmSubmission.matching(pose, HumanoidArm.LEFT) != null)
			throw new AssertionError("Stale arm");
	}

	private static void mustReject(ArmSubmission scope) {
		try {
			scope.acknowledge();
			throw new AssertionError("Accepted an invalid arm receipt");
		} catch (IllegalStateException expected) {
			// Disabled, inactive or already drawn.
		}
	}
}
