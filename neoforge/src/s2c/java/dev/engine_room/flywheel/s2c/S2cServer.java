package dev.engine_room.flywheel.s2c;

import static dev.engine_room.flywheel.s2c.Probe.*;

import java.io.IOException;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.mojang.logging.LogUtils;
import dev.engine_room.flywheel.api.skin.EntitySkins;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@Mod(value = "flywheel_s2c", dist = Dist.DEDICATED_SERVER)
public final class S2cServer {
	private final Map<UUID, Identifier> choices = new HashMap<>();
	private Sheep target;
	private ServerPlayer initialA, initialB;
	private boolean detached;
	private int phase = -1;
	private boolean finished;

	public S2cServer() {
		NeoForge.EVENT_BUS.addListener(ServerStartedEvent.class, event -> {
			mark("server.ready");
			LogUtils.getLogger().info("S2C_SERVER_READY {}", DIR);
		});
		NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> {
			if (finished) return;
			var server = event.getServer();
			try {
				step(server);
			} catch (Exception | AssertionError e) {
				finished = true;
				fail("server", e);
				server.halt(false);
			}
		});
	}

	private void step(MinecraftServer server) throws IOException {
		check("server phase " + phase);
		if (phase == CLEAR) {
			if (!both(".pass")) return;
			finished = true;
			mark("server.pass");
			LogUtils.getLogger().info("S2C_SERVER_PASS");
			server.halt(false);
			return;
		}
		var players = server.getPlayerList();
		if (phase == RESTART) {
			if (players.getPlayerByName(B) != initialB || !watching(initialB))
				throw new AssertionError("ViewerB stopped tracking during ViewerA restart");
			if (!detached && players.getPlayerByName(A) == null) {
				detached = true;
				mark("server.detached");
				LogUtils.getLogger().info("S2C_DETACHED_PASS {}", initialA.getUUID());
			}
			if (!detached || !has(B + ".ack" + RESTART) || !has(A + ".rejoined")) return;
		} else if (!both(phase < 0 ? ".ready" : ".ack" + phase)) return;
		ServerPlayer a = players.getPlayerByName(A), b = players.getPlayerByName(B);
		if (a == null || b == null || a.getUUID().equals(b.getUUID()))
			throw new AssertionError("Expected two connected, distinct viewers");
		if (phase >= 0 && (b != initialB || !watching(b) || !a.getUUID().equals(initialA.getUUID())))
			throw new AssertionError("Changed viewer identity or lost continuous tracking");
		if (++phase == 0) {
			initialA = a;
			initialB = b;
			var level = server.overworld();
			int x = a.getBlockX(), z = a.getBlockZ();
			int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
			a.teleportTo(level, x - 0.75, y, z - 3.25, Set.of(), -18.435f, 13, true);
			b.teleportTo(level, x + 1.75, y, z - 3.25, Set.of(), 18.435f, 13, true);
			target = EntityType.SHEEP.create(level, EntitySpawnReason.COMMAND);
			target.setPos(x + 0.5, y, z + 0.5);
			target.setNoAi(true);
			target.setColor(DyeColor.WHITE);
			target.setInvulnerable(true);
			choices.put(a.getUUID(), GOLD);
			choices.put(b.getUUID(), PINK);
			if (!EntitySkins.bind(target, ADAPTER, (entity, viewer) -> choices.get(viewer))
					|| !level.addFreshEntity(target)) throw new AssertionError("Initial selection failed");
			Files.writeString(DIR.resolve("target"), target.getUUID().toString());
		} else if (phase < AWAY) {
			if (phase == 1) choices.remove(a.getUUID());
			else choices.put(a.getUUID(), GOLD);
			if (!EntitySkins.refresh(target, ADAPTER, a)
					|| !PINK.equals(EntitySkins.currentFor(target, ADAPTER, b.getUUID())))
				throw new AssertionError("Directed update failed");
		} else if (phase == AWAY) {
			move(a, 256);
		} else if (phase == BACK) {
			if (watching(a) || EntitySkins.refresh(target, ADAPTER, a))
				throw new AssertionError("A distant player must not receive an update");
			move(a, -1.25);
		} else if (phase == RESTART) {
			if (!watching(a) || a != initialA) throw new AssertionError("ViewerA never returned to tracking");
		} else if (phase == REJOINED) {
			if (a == initialA || !GOLD.equals(EntitySkins.currentFor(target, ADAPTER, a.getUUID())))
				throw new AssertionError("Reconnected viewer lost identity or rule");
			LogUtils.getLogger().info("S2C_REJOIN_PASS {}", a.getUUID());
		} else if (!watching(a) || !EntitySkins.clear(target, ADAPTER))
			throw new AssertionError("Global clear failed");
		mark("phase" + phase);
		LogUtils.getLogger().info("S2C_SERVER_PHASE {} sheep={}", phase, target.getUUID());
	}

	private boolean watching(ServerPlayer player) {
		return player.level().getChunkSource().chunkMap.getPlayersWatching(target).contains(player);
	}

	private void move(ServerPlayer player, double offset) {
		if (!player.teleportTo(player.level(), target.getX() + offset, target.getY(), target.getZ() - 3.75,
				Set.of(), -18.435f, 13, true)) throw new AssertionError("Teleport failed");
	}
}
