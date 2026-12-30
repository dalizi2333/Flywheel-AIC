package dev.engine_room.flywheel.impl;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/**
 * On a rapid round trip outside view distance, Sodium can have new client chunks but no
 * visible sections or entity callbacks until the camera moves. Give the visibility graph
 * one update if the camera chunk is back and the terrain stays empty. Do not reload meshes,
 * traverse chunks, force entity visibility, or retain a world, player or model.
 */
final class TrackingVisibility {
	private @Nullable ChunkPos previous;
	private int remaining;
	private int empty;

	void tick(Minecraft mc) {
		var player = mc.player;
		if (player == null || mc.level == null || mc.getCameraEntity() != player) {
			previous = null;
			remaining = empty = 0;
			return;
		}

		var here = player.chunkPosition();
		if (previous != null && !previous.equals(here)
				&& previous.getChessboardDistance(here) > mc.options.getEffectiveRenderDistance()) {
			remaining = 60;
			empty = 0;
		}
		previous = here;
		if (remaining == 0) return;
		remaining--;
		if (mc.getOverlay() != null || mc.level.getChunkSource().getChunk(here.x(), here.z(), ChunkStatus.FULL, false) == null
				|| mc.levelRenderer.countRenderedSections() != 0 || !mc.levelRenderer.hasRenderedAllSections()) {
			empty = 0;
			return;
		}
		if (++empty < 6) return;
		remaining = 0;
		mc.levelRenderer.needsUpdate();
		FlwImpl.LOGGER.debug("Requested one visibility update after a long-distance move with no visible sections");
	}
}
