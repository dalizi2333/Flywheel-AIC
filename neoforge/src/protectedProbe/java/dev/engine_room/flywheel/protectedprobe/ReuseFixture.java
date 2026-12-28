package dev.engine_room.flywheel.protectedprobe;

import static dev.engine_room.flywheel.protectedprobe.Probe.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.tacz.guns.api.item.builder.GunItemBuilder;
import dev.engine_room.flywheel.api.skin.ItemSkinInstance;
import dev.engine_room.flywheel.api.skin.SkinDatabase;
import dev.engine_room.flywheel.api.skin.SkinRegistry;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

/** The two extra A bindings are invisible until their distinct guns enter the backpack. */
final class ReuseFixture {
	private static final Identifier ADAPTER = Identifier.parse("tacz:display"), GEAR = Identifier.parse("fwprobe:gear");
	private static final Map<Identifier, Boolean> rows = new HashMap<>();
	private static boolean invalid;

	static List<Identifier> keys(String role) {
		return A.equals(role) ? KEYS.subList(0, BATCH + 2) : KEYS.subList(BATCH + 2, KEYS.size());
	}

	static void give(ServerPlayer player, int start, int count) {
		int offset = player.getGameProfile().name().equals(A) ? 0 : BATCH + 2;
		for (int i = start; i < start + count; i++) {
			var stack = GunItemBuilder.create().setId(GEAR).build();
			ItemSkinInstance.mark(stack, ADAPTER, GEAR, new UUID(0, offset + i + 1));
			player.getInventory().setItem(9 + i, stack);
		}
		player.inventoryMenu.broadcastChanges();
	}

	// Query order is deliberately unspecified. Retain an alias, never the original full packet.
	private static Identifier keep(boolean client) {
		var last = KEYS.get(BATCH - 1);
		int refs = client ? Receipt.references(last) : Receipt.sentReferences(A, last);
		return refs == 1 ? last : KEYS.get(BATCH - 2);
	}

	static List<Identifier> activeKeys(int phase, boolean client) {
		return switch (phase) {
		case 1 -> KEYS.subList(0, BATCH);
		case 2 -> List.of(keep(client));
		case 3 -> List.of(keep(client), KEYS.get(BATCH));
		case 4, 6 -> List.of(KEYS.get(BATCH));
		case 7, 8 -> KEYS.subList(BATCH, BATCH + 2);
		default -> List.of();
		};
	}

	static int inventorySize(int phase) {
		return BATCH + (phase < 3 ? 0 : phase < 7 ? 1 : 2);
	}

	static void revoke(ServerPlayer player, boolean partial) throws Exception {
		var retained = keep(false);
		var targets = KEYS.subList(0, BATCH).stream().filter(key -> retained.equals(key) != partial)
				.map(Identifier::toString).toArray();
		try (var db = SkinDatabase.connect(); var update = db.prepareStatement("""
				UPDATE fw_binding SET digest=NULL, revision=revision+1
				WHERE realm=? AND subject=? AND adapter='tacz:display' AND target=ANY(?) AND digest IS NOT NULL
				""")) {
			update.setString(1, SkinDatabase.realm());
			update.setObject(2, player.getUUID());
			update.setArray(3, db.createArrayOf("text", targets));
			if (update.executeUpdate() != targets.length) throw new AssertionError("Missing reuse bindings");
		}
	}

	static synchronized void resetPage() {
		rows.clear();
	}

	static synchronized void resolved(Map<SkinRegistry.Target, SkinRegistry.Resolved> page, UUID subjectA, UUID subjectB) {
		page.forEach((target, row) -> {
			var key = Identifier.parse(target.target());
			boolean first = row.subject().equals(subjectA);
			invalid |= !keys(first ? A : B).contains(key) || !first && (!subjectB.equals(row.subject())
					|| row.asset() != null || row.digest() != null) || row.revision() < 1;
			rows.put(key, row.digest() != null);
		});
	}

	static synchronized void verify(int phase) {
		if (invalid || Receipt.sentReferences(A) != REFERENCES[phase]) throw new AssertionError("Unexpected reuse lookup or references");
		var active = activeKeys(phase, false);
		for (var key : KEYS) {
			if (keys(A).contains(key) && KEYS.indexOf(key) >= inventorySize(phase)) continue;
			if (!Boolean.valueOf(active.contains(key)).equals(rows.get(key)))
				throw new AssertionError("Missing or wrong SQL decision at phase " + phase + " for " + key);
		}
	}
}
