package dev.engine_room.flywheel.protectedprobe;

import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Set;

import com.mojang.logging.LogUtils;
import com.tacz.guns.compat.playeranimator.PlayerAnimatorCompat;

import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Avatar;

/** Test source set only. Inspect the actual compiled PAL controllers, not requested animation names. */
final class ActionLayers {
	private final Method layer;
	private final Method current, active, name;
	private final Identifier combat;
	private final Set<String> observed = new HashSet<>();
	private int attacks;

	ActionLayers() {
		try {
			var api = Class.forName("com.zigythebird.playeranim.api.PlayerAnimationAccess");
			layer = api.getMethod("getPlayerAnimationLayer", Avatar.class, Identifier.class);
			var controller = Class.forName("com.zigythebird.playeranim.animation.PlayerAnimationController");
			current = controller.getMethod("getCurrentAnimationInstance");
			active = controller.getMethod("isActive");
			name = current.getReturnType().getMethod("getNameOrId");
			combat = Probe.has("better-combat") ? (Identifier) Class
					.forName("net.bettercombat.client.animation.AttackAnimationStack").getField("ID").get(null) : null;
		} catch (ReflectiveOperationException failure) {
			throw new AssertionError("PAL controller linkage failed", failure);
		}
	}

	private void sample(Avatar player, Identifier id) throws ReflectiveOperationException {
		var controller = layer.invoke(null, player, id);
		if (controller == null) throw new AssertionError("Missing PAL layer " + id);
		if (!(boolean)active.invoke(controller)) return;
		var clip = current.invoke(controller);
		if (clip == null) return;
		String key = (String)name.invoke(clip);
		if (observed.add(key)) LogUtils.getLogger().info("ACTION_CLIP layer={} clip={}", id, key);
		if (id == combat) {
			var mirror = controller.getClass().getField("mirror").get(controller);
			boolean mirrored = mirror.getClass().getField("enabled").getBoolean(mirror);
			int bit = mirrored ? 2 : 1;
			if ((attacks & bit) == 0) LogUtils.getLogger().info("ACTION_ATTACK mirrored={} clip={}", mirrored, key);
			attacks |= bit;
		}
	}

	void sample(Avatar player) {
		try {
			sample(player, PlayerAnimatorCompat.LOWER_ANIMATION);
			sample(player, PlayerAnimatorCompat.LOOP_UPPER_ANIMATION);
			sample(player, PlayerAnimatorCompat.ONCE_UPPER_ANIMATION);
			sample(player, PlayerAnimatorCompat.ROTATION_ANIMATION);
			if (combat != null) sample(player, combat);
		} catch (ReflectiveOperationException failure) {
			throw new AssertionError("Unable to inspect an active PAL layer", failure);
		}
	}

	void gun() {
		for (String clip : new String[]{"hold_lower", "hold_upper", "aim_upper", "fire_upper", "reload_upper", "empty"})
			if (observed.stream().noneMatch(s -> s.endsWith(clip)))
				throw new AssertionError("No active " + clip + " in " + observed);
	}

	void swords() {
		if (attacks != 3) throw new AssertionError("Expected both Better Combat mirror states, mask=" + attacks);
	}
}
