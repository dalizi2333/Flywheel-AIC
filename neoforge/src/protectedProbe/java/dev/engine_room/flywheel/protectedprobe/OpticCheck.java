package dev.engine_room.flywheel.protectedprobe;

import static org.lwjgl.opengl.GL33C.*;

import java.nio.FloatBuffer;
import java.util.BitSet;
import java.util.Objects;

import org.lwjgl.system.MemoryUtil;

import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.attachment.AttachmentType;
import com.tacz.guns.client.animation.screen.RefitTransform;
import com.tacz.guns.client.gui.GunRefitScreen;
import com.tacz.guns.client.render.scope.ScopeDepthCopyState;
import com.tacz.guns.client.render.scope.ScopePipRenderState;
import com.tacz.guns.client.render.scope.ScopePipRerender;
import com.tacz.guns.client.renderer.item.ItemSkins;
import cn.sh1rocu.tacz.compat.meshloader.render.PolyMeshGpuRenderer.DrawEntry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;

/** A equips the optic twice: first on the grant and later on its plain twin looking at B's grant. */
public final class OpticCheck {
	private static OpticCheck current;
	private static boolean heldDone, remoteDone;
	private final boolean held;
	private final float originalZoom = ScopePipRenderState.currentZoom();
	private final ItemSkins.DisplayModel grant = ItemSkins.model(Probe.TARGET);
	private final int uploads = GunCheck.replacementUploads();
	private final long revision = ItemSkins.revision(Probe.TARGET);
	private int stage, frames, stable, samples, narrowVertices, narrowRanges, narrowSamples;
	private int clipped, handSamples, composites, aperture, cross;
	private int earliestAim, aimAttempts;
	private final BitSet lens = new BitSet(), changed = new BitSet();
	private int ink;
	private boolean isolated;

	private OpticCheck(boolean held) {
		this.held = held;
		if (grant == null) throw new AssertionError("Missing grant for optics");
	}

	static boolean start(Minecraft mc, boolean held) {
		if (held ? heldDone : remoteDone) return false;
		if (!Probe.has(Probe.B + ".ack" + (held ? 1 : 5))) return true;
		current = new OpticCheck(held);
		// This explicit interactive test runs two real windows. TaCZ cancels ADS when the player
		// lacks mouse capture, and Minecraft only grabs the mouse when the window is focused.
		if (!mc.isWindowActive()) org.lwjgl.glfw.GLFW.glfwFocusWindow(mc.getWindow().handle());
		mc.setScreen(new GunRefitScreen());
		return true;
	}

	static boolean running() {
		return current != null;
	}

	static boolean narrow() {
		return running() && ScopePipRerender.isInsideScopeLevelRender();
	}

	static void beginFrame() {
		var c = current;
		c.samples = c.narrowVertices = c.narrowRanges = c.narrowSamples = 0;
		c.clipped = c.handSamples = c.composites = c.aperture = c.cross = 0;
		c.lens.clear();
		c.changed.clear();
		c.isolated = false;
	}

	static void before(DrawEntry entry, int first) {
		if (current.held || entry.world() == null || current.narrowVertices != first)
			throw new AssertionError("Unexpected scope mesh range " + first);
	}

	static void after(DrawEntry entry, int passed) {
		current.narrowRanges++;
		current.narrowVertices += entry.bone().indexCount / 6 * 4;
		current.narrowSamples += passed;
	}

	static void world(ItemDisplayContext context, Identifier key, boolean replacement, int count, int passed) {
		var c = current;
		if (context != ItemDisplayContext.THIRD_PERSON_RIGHT_HAND || replacement == c.held
				|| !c.held && !Probe.TARGET.equals(key) || count != (c.held ? GunCheck.ORIGINAL : GunCheck.MARE))
			throw new AssertionError("Unexpected PiP world body " + context + " " + key + " count=" + count);
		c.isolated = ScopePipRerender.isScopePassIsolated();
		if (!Probe.SHADERS || c.held) {
			c.narrowVertices += count;
			c.narrowSamples += passed;
		}
	}

	private static int sampler(int program, String name) {
		int location = glGetUniformLocation(program, name);
		return location < 0 ? -1 : glGetUniformi(program, location);
	}

	static void rigid(int passed) {
		int program = glGetInteger(GL_CURRENT_PROGRAM);
		if (sampler(program, ScopeDepthCopyState.MASK_WORLD_SAMPLER_UNIFORM) >= 0
				&& sampler(program, ScopeDepthCopyState.APERTURE_SAMPLER_UNIFORM) >= 0) {
			current.clipped++;
			current.handSamples += passed;
		}
	}

	static void handRange(int passed) {
		int program = glGetInteger(GL_CURRENT_PROGRAM);
		if (sampler(program, ScopeDepthCopyState.MASK_MODE_UNIFORM) == 2) current.clipped++;
		current.handSamples += passed;
	}

	static boolean reticle(RenderType type, RenderPass pass, int base, int first, int count, int instances) {
		if (!type.toString().startsWith("RenderType[tacz_scope_final_visible_reticle_base:")) return false;
		Runnable draw = () -> pass.drawIndexed(base, first, count, instances);
		if (current.stable == 1 && current.stage == 3) current.checkInk(type, draw);
		else current.cross += measure(draw);
		return true;
	}

	// Compare the same target immediately before and after the indexed cross draw. No file or
	// screenshot is produced. The sample count alone cannot detect a thin line leaking outside.
	private void checkInk(RenderType type, Runnable draw) {
		var target = RenderSystem.outputColorTextureOverride;
		var color = target != null ? target.texture() : type.outputTarget().getRenderTarget().getColorTexture();
		var depth = ScopeDepthCopyState.apertureDepthTarget();
		if (!(color instanceof GlTexture gl) || gl.getDepthOrLayers() != 1
				|| gl.getWidth(0) != depth.width() || gl.getHeight(0) != depth.height())
			throw new AssertionError("Reticle color and depth target mismatch");
		int pixels = Math.multiplyExact(depth.width(), depth.height());
		var rgba = MemoryUtil.memAllocInt(Math.multiplyExact(pixels, 2));
		try {
			readColor(gl.glId(), rgba);
			cross += measure(draw);
			readColor(gl.glId(), rgba.position(pixels));
			for (int i = 0; i < pixels; ++i) if (rgba.get(i) != rgba.get(i + pixels)) changed.set(i);
		} finally {
			MemoryUtil.memFree(rgba);
		}
	}

	private static void readColor(int texture, java.nio.IntBuffer buffer) {
		int saved = glGetInteger(GL_TEXTURE_BINDING_2D);
		try {
			glBindTexture(GL_TEXTURE_2D, texture);
			glGetTexImage(GL_TEXTURE_2D, 0, GL_RGBA, GL_UNSIGNED_BYTE, buffer);
		} finally {
			glBindTexture(GL_TEXTURE_2D, saved);
		}
	}

	public static void composite(RenderPass pass, int first, int count) {
		if (!running()) {
			pass.draw(first, count);
			return;
		}
		current.composites++;
		current.samples += measure(() -> pass.draw(first, count));
		if (current.stage == 3 && current.samples > 0) current.aperture = aperturePixels();
	}

	private static int measure(Runnable draw) {
		int q = glGenQueries();
		try {
			glBeginQuery(GL_SAMPLES_PASSED, q);
			try {
				draw.run();
			} finally {
				glEndQuery(GL_SAMPLES_PASSED);
			}
			return glGetQueryObjecti(q, GL_QUERY_RESULT);
		} finally {
			glDeleteQueries(q);
		}
	}

	// Compare the actual full-screen triangle's coverage with the two depth snapshots at composite time.
	private static int aperturePixels() {
		var w = ScopeDepthCopyState.worldDepthTarget();
		var a = ScopeDepthCopyState.apertureDepthTarget();
		if (w.width() != a.width() || w.height() != a.height() || w.textureId() == a.textureId())
			throw new AssertionError("Incompatible scope depth targets");
		int pixels = Math.multiplyExact(w.width(), w.height());
		FloatBuffer depth = MemoryUtil.memAllocFloat(pixels * 2);
		int saved = glGetInteger(GL_TEXTURE_BINDING_2D);
		try {
			glBindTexture(GL_TEXTURE_2D, w.textureId());
			glGetTexImage(GL_TEXTURE_2D, 0, GL_DEPTH_COMPONENT, GL_FLOAT, depth);
			glBindTexture(GL_TEXTURE_2D, a.textureId());
			glGetTexImage(GL_TEXTURE_2D, 0, GL_DEPTH_COMPONENT, GL_FLOAT, depth.position(pixels));
			int n = 0;
			for (int i = 0; i < pixels; i++) if (depth.get(i + pixels) < depth.get(i) - 1e-6f) {
				n++;
				if (current.stable == 1) current.lens.set(i);
			}
			if (n == pixels) throw new AssertionError("Aperture covers the entire screen");
			return n;
		} finally {
			glBindTexture(GL_TEXTURE_2D, saved);
			MemoryUtil.memFree(depth);
		}
	}

	static void tick(Minecraft mc) {
		var c = current;
		if (Probe.SHADERS) ShaderCheck.verify(true);
		if (ItemSkins.model(Probe.TARGET) != c.grant || ItemSkins.revision(Probe.TARGET) != c.revision
				|| Receipt.models() != 1 || Receipt.clears() != 0 || c.uploads != GunCheck.replacementUploads())
			throw new AssertionError("Optic changed the grant or replacement binding " + GunCheck.status());
		if (++c.frames > 750) throw new AssertionError("Optic stalled " + c.status());
		var operator = IClientPlayerGunOperator.fromLocalPlayer(mc.player);
		var stack = mc.player.getMainHandItem();
		var scope = RefitCheck.id(((IGun) stack.getItem()).getAttachment(stack, AttachmentType.SCOPE));
		float aim = operator.getClientAimingProgress(1);
		if (c.frames % 75 == 0) LogUtils.getLogger().info("OPTIC_WAIT aim={} requested={} active={} grabbed={} scope={} {}",
				aim, operator.isAim(), mc.isWindowActive(), mc.mouseHandler.isMouseGrabbed(), scope, c.status());
		switch (c.stage) {
			case 0 -> {
				if (RefitCheck.press(mc, AttachmentType.SCOPE, "optic")) c.stage++;
			}
			case 1 -> {
				if (!"optic".equals(scope)) return;
				mc.screen.onClose();
				c.earliestAim = mc.player.tickCount + 8;
				c.stage++;
			}
			case 2 -> {
				if (RefitTransform.getOpeningProgress() > 0 || ScopePipRenderState.currentZoom() != 4) return;
				if (mc.screen != null || mc.player.tickCount < c.earliestAim) return;
				if (!mc.mouseHandler.isMouseGrabbed()) {
					mc.mouseHandler.grabMouse();
					return;
				}
				if (++c.aimAttempts > 3) throw new AssertionError("ADS repeatedly cancelled after refit");
				operator.aim(true);
				c.earliestAim = mc.player.tickCount + 10;
				c.stage++;
			}
			case 3 -> {
				// A late server stack sync can restart TaCZ's draw cooldown once after attachment swap.
				if (!operator.isAim() && mc.player.tickCount >= c.earliestAim) {
					c.stable = 0;
					c.stage = 2;
					return;
				}
				if (aim < 1 || !c.matches()) {
					c.stable = 0;
					return;
				}
				if (c.stable == 1) {
					c.ink = c.changed.cardinality();
					c.changed.andNot(c.lens);
					if (c.ink == 0 || !c.changed.isEmpty()) throw new AssertionError("Reticle pixels=" + c.ink
							+ " outside=" + c.changed.cardinality() + " " + c.status());
				}
				if (++c.stable < 5) return;
				LogUtils.getLogger().info("OPTIC_PASS held={} shaders={} frames={} zoom={} {}", c.held, Probe.SHADERS,
						c.stable, ScopePipRenderState.currentZoom(), c.status());
				operator.aim(false);
				c.stage++;
			}
			case 4 -> {
				if (aim > 0 || ScopePipRerender.hasScene()) return;
				mc.setScreen(new GunRefitScreen());
				c.stage++;
			}
			case 5 -> {
				if (RefitCheck.press(mc, AttachmentType.SCOPE, c.held ? "scope" : null)) c.stage++;
			}
			case 6 -> {
				if (!Objects.equals(scope, c.held ? "scope" : null)) return;
				mc.screen.onClose();
				c.stage++;
			}
			case 7 -> {
				if (RefitTransform.getOpeningProgress() > 0 || ScopePipRenderState.currentZoom() != c.originalZoom
						|| ScopeDepthCopyState.hasMaskCycleThisFrame() || c.composites != 0 || c.clipped != 0) return;
				if (c.held) heldDone = true;
				else remoteDone = true;
				current = null;
			}
			default -> throw new AssertionError(c.stage);
		}
	}

	private boolean matches() {
		return GunCheck.scoped(held) && PartCheck.scopeOrder()
				&& ScopeDepthCopyState.hasMaskCycleThisFrame() && ScopePipRerender.hasScene()
				&& ScopePipRenderState.currentZoom() == 4 && composites == 1 && samples > 100 && samples == aperture
				&& cross > 0 && cross < samples && narrowVertices == (held ? GunCheck.ORIGINAL : GunCheck.MARE)
				&& (held || narrowSamples > 0 && (!Probe.SHADERS || narrowRanges == 3))
				&& (!Probe.SHADERS || isolated) && (Probe.SHADERS && !held || clipped == (Probe.SHADERS ? 3 : 1) && handSamples > 0);
	}

	private String status() {
		return "stage=" + stage + " scene=" + ScopePipRerender.hasScene() + " isolated=" + isolated
				+ " mask=" + ScopeDepthCopyState.hasMaskCycleThisFrame() + " zoom=" + ScopePipRenderState.currentZoom()
				+ " lens=" + composites + "/" + samples + "/" + aperture + " reticle=" + cross + " ink=" + ink
				+ " clip=" + clipped + "/" + handSamples + " narrow=" + narrowVertices + "/" + narrowRanges
				+ "/" + narrowSamples + " " + GunCheck.status() + " " + PartCheck.layers();
	}
}
