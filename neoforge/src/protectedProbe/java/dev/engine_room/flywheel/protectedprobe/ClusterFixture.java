package dev.engine_room.flywheel.protectedprobe;

import static dev.engine_room.flywheel.protectedprobe.Probe.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.util.Objects;
import java.util.UUID;

import com.mojang.logging.LogUtils;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.builder.GunItemBuilder;

import dev.engine_room.flywheel.api.skin.ItemSkinInstance;
import dev.engine_room.flywheel.api.skin.SkinAsset;
import dev.engine_room.flywheel.api.skin.SkinDatabase;
import dev.engine_room.flywheel.api.skin.SkinModelUpdate;
import dev.engine_room.flywheel.api.skin.SkinUpdate;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** Operator actions only. No fixture calls the skin registry, sends a skin or copies assets to S2. */
final class ClusterFixture {
	static final UUID SUBJECT_A = id(A), SUBJECT_B = id(B);
	private static final String PRIMARY = "probe_" + DIR.getFileName(), SECONDARY = PRIMARY + "_second";
	private static final Identifier ADAPTER = Identifier.parse("tacz:display"), GEAR = Identifier.parse("fwprobe:gear");
	private static final Path X = Path.of("mare-io.fwskin"), Y = Path.of("variant.fwskin");

	private static UUID id(String role) {
		return UUID.nameUUIDFromBytes(("OfflinePlayer:" + role).getBytes(StandardCharsets.UTF_8));
	}

	// Check the actual database data directory before any schema or entitlement writes.
	private static void isolated(Connection db) throws Exception {
		try (var query = db.createStatement(); var result = query.executeQuery("SHOW data_directory")) {
			if (!result.next() || !Files.isSameFile(Path.of(result.getString(1)), DIR.resolve("Server/pgdata")))
				throw new IllegalStateException("Expected this run's disposable PostgreSQL cluster");
		}
	}

	static int[] prepare(boolean second) throws Exception {
		if (!"127.0.0.1".equals(System.getenv("FW_PG_HOST")) || !SkinDatabase.realm().equals(REALMS && second ? SECONDARY : PRIMARY))
			throw new IllegalStateException("Isolated loopback realm required");
		if (TARGET.equals(OTHER) || hash(TARGET).equals(hash(OTHER)))
			throw new AssertionError("Expected two distinct instance keys and assets");
		try (var db = SkinDatabase.connect()) {
			isolated(db);
			if (!second) {
				SkinDatabase.initialize(db);
				db.setAutoCommit(false);
				seed(db, TARGET, X);
				seed(db, OTHER, Y);
				if (REALMS) {
					// Mirror content and bindings only. S2 starts with no entitlements.
					mirror(db, "INSERT INTO fw_asset SELECT ?,digest,body FROM fw_asset WHERE realm=?", 2);
					mirror(db, "INSERT INTO fw_binding SELECT ?,subject,adapter,target,revision,digest FROM fw_binding WHERE realm=?", 4);
				}
				db.commit();
			} else if (Files.exists(X) || Files.exists(Y)) {
				throw new AssertionError("S2 must start without fixture assets");
			}
			return new int[]{size(db, TARGET), size(db, OTHER)};
		}
	}

	private static void mirror(Connection db, String sql, int expected) throws Exception {
		try (var statement = db.prepareStatement(sql)) {
			statement.setString(1, SECONDARY);
			statement.setString(2, PRIMARY);
			if (statement.executeUpdate() != expected) throw new AssertionError("Incomplete secondary realm");
		}
	}

	// Read both partitions independently of the production lookup. A switch must not mutate the idle realm.
	static void verifyRealms(int phase) throws Exception {
		int primary = 0, secondary = 0;
		try (var db = SkinDatabase.connect();
				var query = db.prepareStatement("SELECT realm,subject,digest FROM fw_entitlement WHERE realm IN (?,?)")) {
			isolated(db);
			query.setString(1, PRIMARY);
			query.setString(2, SECONDARY);
			try (var result = query.executeQuery()) {
				while (result.next()) {
					if (!SUBJECT_A.equals(result.getObject(2, UUID.class))) throw new AssertionError("Unexpected entitled viewer");
					String digest = result.getString(3);
					int bit = hash(TARGET).equals(digest) ? 1 : hash(OTHER).equals(digest) ? 2 : 0;
					if (bit == 0) throw new AssertionError("Unexpected entitlement digest");
					if (PRIMARY.equals(result.getString(1))) primary |= bit;
					else secondary |= bit;
				}
			}
		}
		boolean onSecond = phase >= 3 && phase <= 5;
		if (primary != (onSecond ? MASK[2] : MASK[phase]) || secondary != (onSecond ? MASK[phase] : 0))
			throw new AssertionError("Entitlements crossed realms at phase " + phase);
		LogUtils.getLogger().info("CLUSTER_REALMS phase={} primary={} secondary={} Bdenied=true", phase, primary, secondary);
	}

	private static int size(Connection db, Identifier key) throws Exception {
		try (var query = db.prepareStatement("SELECT octet_length(body) FROM fw_asset WHERE realm=? AND digest=?")) {
			query.setString(1, SkinDatabase.realm());
			query.setString(2, hash(key));
			try (var result = query.executeQuery()) {
				if (!result.next()) throw new AssertionError("Missing shared asset for " + key);
				return result.getInt(1);
			}
		}
	}

	private static void seed(Connection db, Identifier key, Path path) throws Exception {
		byte[] bytes = Files.readAllBytes(path);
		String digest = hash(key);
		SkinAsset.verified(bytes, digest);
		try (var asset = db.prepareStatement("INSERT INTO fw_asset VALUES (?,?,?)");
				var bind = db.prepareStatement("INSERT INTO fw_binding VALUES (?,?,'tacz:display',?,1,?)")) {
			asset.setString(1, SkinDatabase.realm());
			asset.setString(2, digest);
			asset.setBytes(3, bytes);
			asset.executeUpdate();
			for (UUID subject : new UUID[]{SUBJECT_A, SUBJECT_B}) {
				bind.setString(1, SkinDatabase.realm());
				bind.setObject(2, subject);
				bind.setString(3, key.toString());
				bind.setString(4, digest);
				bind.executeUpdate();
			}
		}
		grant(db, digest, true);
	}

	static void change(int next) throws Exception {
		int bit = MASK[next] ^ MASK[next - 1];
		if (bit != 1 && bit != 2) throw new AssertionError("Expected a single grant transition");
		try (var db = SkinDatabase.connect()) {
			isolated(db);
			grant(db, hash(bit == 1 ? TARGET : OTHER), (MASK[next] & bit) != 0);
		}
	}

	private static void grant(Connection db, String digest, boolean grant) throws Exception {
		try (var statement = db.prepareStatement(grant ? "INSERT INTO fw_entitlement VALUES (?,?,?)" :
				"DELETE FROM fw_entitlement WHERE realm=? AND subject=? AND digest=?")) {
			statement.setString(1, SkinDatabase.realm());
			statement.setObject(2, SUBJECT_A);
			statement.setString(3, digest);
			if (statement.executeUpdate() != 1) throw new AssertionError("Invalid grant transition");
		}
	}

	static void join(ServerPlayer a, ServerPlayer b, boolean returning) {
		channels(a, SUBJECT_A);
		channels(b, SUBJECT_B);
		if (a.level() != b.level()) throw new AssertionError("Expected the same dimension");
		if (!returning) {
			int x = (a.getBlockX() & ~15) + 8, z = (a.getBlockZ() & ~15) + 8;
			int y = a.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			equip(a, ITEM, x + 0.5, y, z - 2.5, 0);
			equip(b, SECOND, x + 0.5, y, z + 3.5, 180);
		}
		// On return the original S1 world must have restored both inventories by UUID.
		check(a, TARGET);
		check(b, OTHER);
	}

	private static void channels(ServerPlayer player, UUID subject) {
		if (!subject.equals(player.getUUID()) || !NetworkRegistry.hasChannel(player.connection, SkinModelUpdate.TYPE.id())
				|| !NetworkRegistry.hasChannel(player.connection, SkinUpdate.TYPE.id()))
			throw new AssertionError("Wrong viewer identity or missing model/clear channel for " + subject);
	}

	private static void equip(ServerPlayer player, UUID id, double x, double y, double z, float yaw) {
		player.connection.teleport(x, y, z, yaw, 7);
		player.setYHeadRot(yaw);
		player.setYBodyRot(yaw);
		player.setMainArm(HumanoidArm.RIGHT);
		var plain = GunItemBuilder.create().setId(GEAR).build();
		var marked = plain.copy();
		ItemSkinInstance.mark(marked, ADAPTER, GEAR, id);
		var inventory = player.getInventory();
		inventory.setItem(0, marked);
		inventory.setItem(1, plain);
		inventory.setSelectedSlot(0);
		inventory.setChanged();
		player.inventoryMenu.broadcastChanges();
		player.connection.send(new ClientboundSetHeldSlotPacket(0));
	}

	static boolean watching(ServerPlayer a, ServerPlayer b) {
		check(a, TARGET);
		check(b, OTHER);
		if (a.level() != b.level() || Math.abs(a.distanceTo(b) - 6) > 0.1)
			throw new AssertionError("Expected paired players six blocks apart");
		var map = a.level().getChunkSource().chunkMap;
		return map.getPlayersWatching(a).stream().anyMatch(viewer -> viewer == b)
				&& map.getPlayersWatching(b).stream().anyMatch(viewer -> viewer == a);
	}

	private static void check(ServerPlayer player, Identifier key) {
		var inventory = player.getInventory();
		if (inventory.getSelectedSlot() != 0 || !player.getOffhandItem().isEmpty())
			throw new AssertionError("Expected a marked gun in the main hand");
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			ItemStack stack = inventory.getItem(i);
			if (i < 2 && (stack.getCount() != 1 || !(stack.getItem() instanceof IGun gun) || !GEAR.equals(gun.getGunId(stack))))
				throw new AssertionError("Missing gear gun in slot " + i);
			if (!Objects.equals(i == 0 ? key : null, ItemSkinInstance.target(stack, ADAPTER, GEAR)))
				throw new AssertionError("Missing or duplicate instance in slot " + i);
		}
	}
}
