package dev.engine_room.flywheel.protectedprobe;

import static org.lwjgl.opengl.GL33C.*;

import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.logging.LogUtils;

import net.minecraft.client.Minecraft;

/** Test-only. Iris lights and tone maps the entity after it changes scene depth. An exact match
 * of pre- and post-composite colour would reject correct shaders. Never persist frame contents. */
final class AvatarFrame {
	private static int requested = -1, verified = -1;
	private static int[] before, after, scene;

	static void begin() {
		if (requested >= 0) before = read(true);
	}

	static void end() {
		if (before != null) after = read(true);
	}

	/** Read the final world depth before Minecraft clears it for first-person items. */
	static void composited() {
		if (after != null) scene = read(true);
	}

	static boolean verify(int phase) {
		if (phase == verified) return true;
		if (requested != phase || scene == null) {
			requested = phase;
			return false;
		}
		int[] frame = read(false);
		int changed = 0, kept = 0, min = 765, max = 0;
		if (before.length != after.length || after.length != scene.length || scene.length != frame.length)
			throw new AssertionError("Target changed during body draw");
		for (int i = 0; i < frame.length; i++) {
			if (before[i] == after[i]) continue;
			changed++;
			if (scene[i] != after[i]) continue;
			kept++;
			int color = frame[i];
			int sum = (color & 255) + (color >>> 8 & 255) + (color >>> 16 & 255);
			min = Math.min(min, sum);
			max = Math.max(max, sum);
		}
		before = after = scene = null;
		requested = -1;
		if (kept < 64 || kept * 4 < changed || max - min < 24)
			throw new AssertionError("Avatar lost during composite: changed=" + changed + " kept=" + kept + " contrast=" + (max - min));
		verified = phase;
		LogUtils.getLogger().info("HANDOFF_PIXELS phase={} changed={} retained={} contrast={} depth=true", phase, changed, kept, max - min);
		return true;
	}

	private static int[] read(boolean depth) {
		var target = Minecraft.getInstance().getMainRenderTarget();
		int saved = glGetInteger(GL_TEXTURE_BINDING_2D);
		int[] pixels = new int[Math.multiplyExact(target.width, target.height)];
		try {
			var texture = (GlTexture) (depth ? target.getDepthTexture() : target.getColorTexture());
			glBindTexture(GL_TEXTURE_2D, texture.glId());
			glGetTexImage(GL_TEXTURE_2D, 0, depth ? GL_DEPTH_COMPONENT : GL_RGBA, depth ? GL_UNSIGNED_INT : GL_UNSIGNED_BYTE, pixels);
			return pixels;
		} finally {
			glBindTexture(GL_TEXTURE_2D, saved);
		}
	}
}
