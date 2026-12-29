package dev.engine_room.flywheel.protectedprobe;

import static org.lwjgl.opengl.GL33C.*;

import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.logging.LogUtils;

import net.minecraft.client.Minecraft;

/** Test-only colour comparison. Occlusion queries alone can pass on a discarded framebuffer. */
final class AvatarFrame {
	private static int requested = -1, verified = -1;
	private static int[] before, after;

	static void begin() {
		if (requested >= 0) before = read();
	}

	static void end() {
		if (before != null) after = read();
	}

	static boolean verify(int phase) {
		if (phase == verified) return true;
		if (requested != phase || after == null) {
			requested = phase;
			return false;
		}
		int[] frame = read();
		int changed = 0, kept = 0;
		if (before.length != after.length || after.length != frame.length)
			throw new AssertionError("Target changed during body draw");
		for (int i = 0; i < frame.length; i++) {
			if (((before[i] ^ after[i]) & 0xffffff) == 0) continue;
			changed++;
			if (((frame[i] ^ after[i]) & 0xffffff) == 0) kept++;
		}
		before = after = null;
		requested = -1;
		if (kept < 64 || kept * 4 < changed)
			throw new AssertionError("Avatar did not survive the displayed frame: changed=" + changed + " kept=" + kept);
		verified = phase;
		LogUtils.getLogger().info("HANDOFF_PIXELS phase={} changed={} retained={}", phase, changed, kept);
		return true;
	}

	private static int[] read() {
		var target = Minecraft.getInstance().getMainRenderTarget();
		int saved = glGetInteger(GL_TEXTURE_BINDING_2D);
		int[] rgba = new int[Math.multiplyExact(target.width, target.height)];
		try {
			glBindTexture(GL_TEXTURE_2D, ((GlTexture) target.getColorTexture()).glId());
			glGetTexImage(GL_TEXTURE_2D, 0, GL_RGBA, GL_UNSIGNED_BYTE, rgba);
			return rgba;
		} finally {
			glBindTexture(GL_TEXTURE_2D, saved);
		}
	}
}
