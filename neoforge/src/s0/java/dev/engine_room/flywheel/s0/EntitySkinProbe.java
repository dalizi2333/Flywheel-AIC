package dev.engine_room.flywheel.s0;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import com.mojang.logging.LogUtils;

import dev.engine_room.flywheel.api.skin.EntitySkins;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;

/** Real sheep, fictitious local catalog. Never loads a third-party model. */
final class EntitySkinProbe {
	private static final Identifier ADAPTER = Identifier.parse("fwprobe:mob");
	private static final Identifier LOOK = Identifier.parse("fwprobe:golden_fleece");
	private static final Identifier OTHER = Identifier.parse("fwprobe:other");
	private static final Identifier SILVER = Identifier.parse("fwprobe:silver_fleece");
	private static final UUID SECOND_VIEWER = UUID.randomUUID();
	// Only read or write this map on the integrated server thread.
	private final Map<UUID, Identifier> looks = new HashMap<>();
	private CompletableFuture<int[]> actions;
	private int stage;
	private int ticks;

	void tick(Minecraft mc) {
		if (++ticks > 600) throw new AssertionError("Entity choice timed out at stage " + stage);
		if (actions == null) {
			if (ticks < 20) return;
			var server = mc.getSingleplayerServer();
			var id = mc.player.getUUID();
			actions = CompletableFuture.supplyAsync(() -> spawn(server.getPlayerList().getPlayer(id)), server);
			return;
		}
		if (!actions.isDone()) return;
		var ids = actions.join();
		var a = mc.level.getEntity(ids[0]);
		var b = mc.level.getEntity(ids[1]);
		if (a == null || b == null) return;
		var first = EntitySkins.current(a, ADAPTER);
		var second = EntitySkins.current(b, ADAPTER);
		if (EntitySkins.current(a, OTHER) != null) throw new AssertionError("Other adapter saw selection");
		if (stage == 0 && LOOK.equals(first) && second == null) {
			LogUtils.getLogger().info("ENTITY_SKIN_INITIAL_PASS");
			stage++;
			var server = mc.getSingleplayerServer();
			actions = CompletableFuture.supplyAsync(() -> {
				var level = server.overworld();
				if (!EntitySkins.clear(level.getEntity(ids[0]), ADAPTER)
						|| !EntitySkins.select(level.getEntity(ids[1]), ADAPTER, LOOK)) throw new AssertionError();
				return ids;
			}, server);
		} else if (stage == 1 && first == null && LOOK.equals(second)) {
			LogUtils.getLogger().info("ENTITY_SKIN_SWAP_PASS");
			stage++;
			var server = mc.getSingleplayerServer();
			actions = CompletableFuture.supplyAsync(() -> {
				var entity = server.overworld().getEntity(ids[1]);
				if (!EntitySkins.clear(entity, ADAPTER) || EntitySkins.clear(entity, ADAPTER)) throw new AssertionError();
				return ids;
			}, server);
		} else if (stage == 2 && first == null && second == null) {
			stage++;
			LogUtils.getLogger().info("ENTITY_SKIN_CLEAR_PASS");
			var server = mc.getSingleplayerServer();
			var id = mc.player.getUUID();
			actions = CompletableFuture.supplyAsync(() -> {
				var player = server.getPlayerList().getPlayer(id);
				var level = player.level();
				var target = sheep(level, player, 4);
				looks.put(id, LOOK);
				looks.put(SECOND_VIEWER, SILVER);
				EntitySkins.ViewerRule rule = (entity, viewer) -> looks.get(viewer);
				if (!EntitySkins.bind(target, ADAPTER, rule) || EntitySkins.bind(target, ADAPTER, rule)
						|| EntitySkins.bind(target, OTHER, rule) || EntitySkins.refresh(target, ADAPTER, player)
						|| EntitySkins.current(target, ADAPTER) != null || EntitySkins.currentFor(target, OTHER, id) != null
						|| !LOOK.equals(EntitySkins.currentFor(target, ADAPTER, id))
						|| !SILVER.equals(EntitySkins.currentFor(target, ADAPTER, SECOND_VIEWER))
						|| !level.addFreshEntity(target)) throw new AssertionError("Invalid initial viewer policy");
				return new int[]{target.getId(), ids[1]};
			}, server);
		} else if (stage == 3 && LOOK.equals(first) && second == null) {
			LogUtils.getLogger().info("ENTITY_SKIN_VIEWER_INITIAL_PASS");
			stage++;
			refresh(mc, ids, false);
		} else if (stage == 4 && first == null && second == null) {
			LogUtils.getLogger().info("ENTITY_SKIN_VIEWER_REVOKE_PASS");
			stage++;
			refresh(mc, ids, true);
		} else if (stage == 5 && LOOK.equals(first) && second == null) {
			LogUtils.getLogger().info("ENTITY_SKIN_VIEWER_RESTORE_PASS");
			stage++;
			var server = mc.getSingleplayerServer();
			actions = CompletableFuture.supplyAsync(() -> {
				var target = server.overworld().getEntity(ids[0]);
				if (!EntitySkins.clear(target, ADAPTER) || EntitySkins.currentFor(target, ADAPTER, SECOND_VIEWER) != null)
					throw new AssertionError("Viewer policy survived clear");
				return ids;
			}, server);
		} else if (stage == 6 && first == null && second == null) {
			stage++;
			LogUtils.getLogger().info("ENTITY_SKIN_VIEWER_CLEAR_PASS");
			mc.disconnectWithSavingScreen();
			mc.stop();
		}
	}

	private void refresh(Minecraft mc, int[] ids, boolean restore) {
		var server = mc.getSingleplayerServer();
		var id = mc.player.getUUID();
		actions = CompletableFuture.supplyAsync(() -> {
			var target = server.overworld().getEntity(ids[0]);
			var player = server.getPlayerList().getPlayer(id);
			if (restore) looks.put(id, LOOK);
			else looks.remove(id);
			if (EntitySkins.refresh(target, OTHER, player) || !EntitySkins.refresh(target, ADAPTER, player)
					|| !SILVER.equals(EntitySkins.currentFor(target, ADAPTER, SECOND_VIEWER)))
				throw new AssertionError("Refresh did not isolate the target viewer");
			return ids;
		}, server);
	}

	private static int[] spawn(ServerPlayer player) {
		ServerLevel level = player.level();
		var a = sheep(level, player, 2);
		var b = sheep(level, player, -2);
		if (!EntitySkins.select(a, ADAPTER, LOOK) || EntitySkins.select(a, ADAPTER, LOOK)
				|| EntitySkins.select(a, OTHER, LOOK) || EntitySkins.clear(a, OTHER)) throw new AssertionError();
		if (!level.addFreshEntity(a) || !level.addFreshEntity(b)) throw new AssertionError();
		return new int[]{a.getId(), b.getId()};
	}

	private static Entity sheep(ServerLevel level, ServerPlayer player, int offset) {
		var sheep = EntityType.SHEEP.create(level, EntitySpawnReason.COMMAND);
		sheep.setPos(player.getX() + offset, player.getY(), player.getZ());
		sheep.setNoAi(true);
		return sheep;
	}
}
