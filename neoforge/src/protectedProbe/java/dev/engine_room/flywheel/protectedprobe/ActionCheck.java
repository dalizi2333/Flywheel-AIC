package dev.engine_room.flywheel.protectedprobe;

import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.util.Arrays;

import com.mojang.logging.LogUtils;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.entity.ShootResult;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.compat.playeranimator.PlayerAnimatorCompat;
import com.tacz.guns.client.input.AimKey;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.Items;
import net.neoforged.fml.ModList;
import org.joml.Quaternionf;
import org.lwjgl.glfw.GLFW;

import static dev.engine_room.flywheel.protectedprobe.Probe.*;

/** No pose evaluation in the probe. Remote tests give the model to A only and send inputs from B. */
public final class ActionCheck {
	private static final boolean PAL = ACTIONS && has("pal"), COMBAT = ACTIONS && has("better-combat");
	private static final int FIRE = 1, SWORDS = 2, RESTORE = 3;
	private static ActionCheck active;

	private final boolean viewer, actor;
	private final ActionLayers layers;
	private final ArmRange left = new ArmRange("LeftArm"), right = new ArmRange("RightArm");
	private final boolean[] channels = new boolean[6];
	private long previousFrame = -1;
	private int stage = FIRE, started = -1, lastTick = -1, actorId, tick;
	private int bodies, animated, aiming, firstPersonPasses, armMask, armDraws, frameMask;
	private int swordBodies, attacks, combatHands, restore, ear = -1;
	private float earPeak;
	private boolean ready, shot, reload, passed, attackDone, camera, gunDone;
	private ShootResult result;

	private ActionCheck(boolean first) {
		viewer = first;
		actor = first == AVATAR;
		if (PlayerAnimatorCompat.isInstalled() != PAL || ModList.get().isLoaded("bettercombat") != COMBAT)
			throw new AssertionError("Optional dependencies do not match this run");
		layers = viewer && PAL ? new ActionLayers() : null;
	}

	static boolean ready(Minecraft mc, boolean first, int phase) {
		if (phase == 0) return true;
		if (active == null) active = new ActionCheck(first);
		return active.step(mc, phase);
	}

	public static void frame() {
		if (active != null) active.frameMask = 0;
	}

	public static void arm(HumanoidArm side, boolean claimed) {
		var test = active;
		if (test == null || !AVATAR || !test.viewer || test.stage != FIRE || !test.camera) return;
		if (!claimed) throw new AssertionError("Unclaimed TaCZ arm " + side);
		int bit = 1 << side.ordinal();
		if ((test.frameMask & bit) != 0) throw new AssertionError("Duplicate arm " + side);
		test.frameMask |= bit;
		test.armMask |= bit;
		test.armDraws++;
	}

	public static void pass(AvatarRenderState state, boolean accepted) {
		var test = active;
		if (test == null || !COMBAT || !test.actor || test.actorId != state.id || test.stage != SWORDS) return;
		try {
			var type = Class.forName("com.zigythebird.playeranim.accessors.IAvatarAnimationState");
			if ((boolean)type.getMethod("playerAnimLib$isFirstPersonPass").invoke(state)) {
				test.firstPersonPasses++;
				if (accepted) throw new AssertionError("Full avatar accepted in a PAL hands-only pass");
			}
		} catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
	}

	// Compare what actually goes to Flywheel, without asking PAL to evaluate again or reading from the GPU.
	private static final class ArmRange {
		private final String name;
		private int base = -1, phase;
		private final Quaternionf first = new Quaternionf(), current = new Quaternionf();
		private float peak;

		ArmRange(String name) { this.name = name; }

		void sample(Object pack, ByteBuffer input, int stage) {
			if (base < 0) base = SelectorCheck.bone(pack, name) * 48;
			current.rotationZYX(input.getFloat(base + 8), input.getFloat(base + 4), input.getFloat(base));
			if (phase != stage) {
				phase = stage;
				first.set(current);
				peak = 0;
			}
			peak = Math.max(peak, 2 * (float)Math.acos(Math.min(1, Math.abs(first.dot(current)))));
		}

		void requireMovement(int stage) {
			if (phase != stage || !(peak > .05f)) throw new AssertionError(name + " never moved " + peak);
		}
	}

	private static Object get(Object owner, String field) {
		for (Class<?> type = owner.getClass(); type != null; type = type.getSuperclass()) {
			try {
				Field member = type.getDeclaredField(field);
				member.setAccessible(true);
				return member.get(owner);
			} catch (NoSuchFieldException ignored) {
			} catch (ReflectiveOperationException e) { throw new AssertionError(e); }
		}
		throw new AssertionError("Missing " + field);
	}

	public static void drawn(Object owner, Object body, Object pack) {
		var test = active;
		if (test == null || !test.viewer || test.stage > SWORDS || (int)get(body, "id") != test.actorId) return;
		long frame = (long)get(owner, "frame");
		Object driver = get(pack, "driver");
		if (frame == test.previousFrame || (int)get(driver, "palette") <= 0 || (long)get(driver, "lastFrame") != frame)
			throw new AssertionError("Duplicate body, CPU fallback or stale GPU pose at " + frame);
		test.previousFrame = frame;
		test.bodies++;
		if (!(boolean)get(body, "armPoseReady")) throw new AssertionError("Missing setupAnim result");
		ByteBuffer host = (ByteBuffer)get(driver, "host");
		if (test.ear < 0) test.ear = SelectorCheck.bone(pack, "RightEar");
		if ((int)get(get(driver, "rig"), "springs") != 3) throw new AssertionError("Missing avatar springs");
		if (!(boolean)get(body, "animated") && PAL) return;
		test.earPeak = Math.max(test.earPeak, Math.abs(host.getFloat(test.ear * 48)));
		if (!PAL && !(boolean)get(body, "animated")) return;
		if (!PAL) throw new AssertionError("Unexpected PAL animation");
		test.left.sample(pack, host, test.stage);
		test.right.sample(pack, host, test.stage);
		if (test.stage == SWORDS) test.swordBodies++;
		test.animated++;
		Object pose = get(body, "humanoid");
		var parts = new String[]{"head", "torso", "leftArm", "rightArm", "leftLeg", "rightLeg"};
		for (int i = 0; i < parts.length; i++) {
			var part = get(pose, parts[i]);
			var rot = (org.joml.Quaternionf)get(part, "rotation");
			var offset = (org.joml.Vector3f)get(part, "offset");
			var scale = (org.joml.Vector3f)get(part, "scale");
			if (!rot.isFinite() || !offset.isFinite() || !scale.isFinite()) throw new AssertionError("Invalid pose " + parts[i]);
			test.channels[i] = true;
		}
		for (int i = 0; i < host.limit(); i += 48) for (int n = 0; n < 3; n++)
			if (!Float.isFinite(host.getFloat(i + n * 4)) || !Float.isFinite(host.getFloat(i + 16 + n * 4)))
				throw new AssertionError("Invalid local transform");
	}

	// Observe a real swing on the actor independently of the mirrored clip on the observer.
	private void activeWeapon(Minecraft mc) {
		try {
			var api = Class.forName("net.bettercombat.api.MinecraftClient_BetterCombat");
			var swing = api.getMethod("getCurrentAttackHand").invoke(mc);
			if (swing == null) return;
			boolean off = (boolean)swing.getClass().getMethod("isOffHand").invoke(swing);
			var weapon = (net.minecraft.world.item.ItemStack)swing.getClass().getMethod("itemStack").invoke(swing);
			if (!weapon.is(off ? Items.DIAMOND_SWORD : Items.IRON_SWORD)) throw new AssertionError("Wrong sword in active hand");
			int bit = off ? 2 : 1;
			if ((combatHands & bit) == 0) LogUtils.getLogger().info("ACTION_SWING offHand={} weapon={}", off, weapon.getItem());
			combatHands |= bit;
		} catch (ReflectiveOperationException e) { throw new AssertionError(e); }
	}

	private boolean step(Minecraft mc, int phase) {
		if (stage > RESTORE) return true;
		if (!has("actor-equipped") || mc.level == null || mc.player == null || mc.getOverlay() != null || mc.screen != null)
			return false;
		if (!actor && !viewer) return has("actor-restored");
		var controlled = actor ? mc.player : mc.level.getPlayerByUUID(Combined.HOLDER);
		if (!(controlled instanceof AbstractClientPlayer player)) return false;
		actorId = player.getId();
		if (stage == FIRE && !gunDone) {
			if (!(player.getMainHandItem().getItem() instanceof IGun)) return false;
			if (actor && !camera) mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
			if (viewer && !ready && bodies > 2) {
				ready = true;
				mark("actor-ready");
			}
			if (!has("actor-ready")) return false;
		}
		if (viewer && layers != null && stage <= SWORDS) layers.sample(player);
		if (mc.player.tickCount == lastTick) return false;
		lastTick = mc.player.tickCount;
		if (started < 0) started = lastTick;
		tick = lastTick - started;
		if (tick % 80 == 0) {
			LogUtils.getLogger().info("ACTION_WAIT tick={} stage={} bodies={} animated={} ads={} result={} shots={} loaded={} arms={} firstPerson={}",
					tick, stage, bodies, animated, aiming, result, shot, reload, armMask, firstPersonPasses);
		}
		if (tick > 420) throw new AssertionError("Stalled action stage " + stage + " result=" + result);
		if (stage == FIRE) {
			if (!gunDone) {
				if (viewer && IGunOperator.fromLivingEntity(player).getSynIsAiming()) aiming++;
				if (actor) driveGun(mc);
				if (viewer && !passed && has("actor-reloaded")) {
					if (layers != null) {
						layers.gun();
						right.requireMovement(FIRE);
						LogUtils.getLogger().info("ACTION_ARC gun left={} right={}", left.peak, right.peak);
					}
					if (earPeak < .15f) throw new AssertionError("Authored ear motion lost during the action " + earPeak);
					LogUtils.getLogger().info("ACTION_EFFECTS_PASS springs=3 idleEarPeak={} gpuReadback=false", earPeak);
					if (aiming < 3 || bodies < 10 || (PAL ? animated < 10 : animated != 0))
						throw new AssertionError("Missing gun poses, ADS ticks=" + aiming + " body=" + bodies + " active=" + animated);
					if (PAL) for (boolean channel : channels) if (!channel) throw new AssertionError("Missing humanoid channel");
					LogUtils.getLogger().info("ACTION_GUN_PASS remote={} pal={} bodies={} animated={} aiming={} channels={} gpu=true",
							COMBINED, PAL, bodies, animated, aiming, Arrays.toString(channels));
					mark("actor-fire-pass");
					passed = true;
				}
				if (!has("actor-fire-pass")) return false;
				if (actor) {
					if (!camera) {
						mc.options.setCameraType(CameraType.FIRST_PERSON);
						camera = true;
						started = lastTick;
						return false;
					}
					if (tick < 20) return false;
					if (AVATAR && (armMask != 3 || armDraws < 4))
						throw new AssertionError("Missing TaCZ arm handoff, mask=" + armMask + " arms=" + armDraws);
					LogUtils.getLogger().info("ACTION_HAND_PASS localYsm={} claimed={} mask={}", AVATAR, armDraws, armMask);
					mark("actor-fire-done");
				}
				if (!has("actor-fire-done")) return false;
				gunDone = true;
				camera = false;
				started = lastTick;
			}
			if (COMBAT) {
				if (COMBINED && phase == 1) return true;
				if (!has("actor-swords") || !player.getMainHandItem().is(Items.IRON_SWORD)
						|| !player.getOffhandItem().is(Items.DIAMOND_SWORD)) return false;
				if (actor) mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
				started = lastTick;
				stage = SWORDS;
				return false;
			}
			stage = RESTORE;
		}
		if (stage == SWORDS) {
			if (actor && !attackDone) {
				activeWeapon(mc);
				if (tick >= 75 && !camera) {
					mc.options.setCameraType(CameraType.FIRST_PERSON);
					camera = true;
				}
				if (attacks < 7 && tick >= 18 + 14 * attacks) {
					KeyMapping.click(mc.options.keyAttack.getKey());
					attacks++;
				}
				if (tick < 125) return false;
				if (combatHands != 3) throw new AssertionError("Missing real sword swing, hands=" + combatHands);
				if (firstPersonPasses == 0) throw new AssertionError("No PAL first-person pass");
				LogUtils.getLogger().info("ACTION_FP_PASS inputs={} passes={} fullBodies=0 activeHands=2", attacks, firstPersonPasses);
				mark("actor-combat-done");
				attackDone = true;
			}
			if (!has("actor-combat-done")) return false;
			if (viewer) {
				layers.swords();
				LogUtils.getLogger().info("ACTION_ARC swords left={} right={}", left.peak, right.peak);
				left.requireMovement(SWORDS);
				right.requireMovement(SWORDS);
				if (swordBodies < 8) throw new AssertionError("Missing animated sword poses");
				LogUtils.getLogger().info("ACTION_COMBAT_PASS remote={} animated={} hands=2 gpu=true", COMBINED, swordBodies);
				mark("actor-combat-pass");
			}
			stage = RESTORE;
			started = lastTick;
		}
		if (!has("actor-restored")) return false;
		if (actor) mc.options.setCameraType(CameraType.FIRST_PERSON);
		if (AVATAR ? !player.getMainHandItem().isEmpty() : !(player.getMainHandItem().getItem() instanceof IGun)) return false;
		if (++restore < 16) return false;
		LogUtils.getLogger().info("ACTION_RETURN_PASS remote={} actor={} observer={} ticks={}", COMBINED, actor, viewer, restore);
		stage++;
		return true;
	}

	private void driveGun(Minecraft mc) {
		var operator = IClientPlayerGunOperator.fromLocalPlayer(mc.player);
		if (tick < 12) {
			if (!mc.isWindowActive()) GLFW.glfwFocusWindow(mc.getWindow().handle());
			if (mc.isWindowActive() && !mc.mouseHandler.isMouseGrabbed()) mc.mouseHandler.grabMouse();
			return;
		}
		if (!shot) {
			// Use the same continuous input as the controller integration. A one-shot aim(true)
			// is cancelled at the next input tick when the player's settings require holding ADS.
			AimKey.setControllerAimDown(true);
			if (!operator.isAim()) operator.aim(true);
			if (tick < 32 || operator.getClientAimingProgress(1) < .8f) return;
			result = operator.shoot();
			shot = result == ShootResult.SUCCESS;
			if (shot) started = lastTick;
			return;
		}
		if (tick < 8 || reload) return;
		AimKey.setControllerAimDown(false);
		if (operator.isAim()) operator.aim(false);
		if (tick < 18 || !has("actor-fired")) return;
		operator.reload();
		reload = true;
	}
}
