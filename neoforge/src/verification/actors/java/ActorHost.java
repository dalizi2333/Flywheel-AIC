package dev.engine_room.flywheel.actorcheck;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import static dev.engine_room.flywheel.actorcheck.Control.*;

@Mod(value = "aic_actor_check", dist = Dist.DEDICATED_SERVER)
public final class ActorHost {
	private final ServerScene scene = new ServerScene();
	private boolean finished;

	public ActorHost() {
		NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> {
			if (finished) return;
			var server = event.getServer();
			try {
				if (PAIRED ? has("scene.complete.ViewerA") && has("scene.complete.ViewerB") : has("scene.complete")) {
					scene.verify();
					finished = true;
					LOG.info("ACTOR_SERVER_PASS mode={}", MODE);
					server.halt(false);
					return;
				}
				var players = server.getPlayerList().getPlayers();
				if (PAIRED) {
					if (players.size() == 2) {
						var owner = server.getPlayerList().getPlayerByName("ViewerA");
						check(owner != null && server.getPlayerList().getPlayerByName("ViewerB") != null,
								"Expected both test viewers");
						scene.tick(owner);
					}
				} else if (players.size() == 1) scene.tick(players.getFirst());
			} catch (Throwable error) {
				finished = true;
				LOG.error("ACTOR_FAIL server", error);
				server.halt(false);
			}
		});
	}
}
