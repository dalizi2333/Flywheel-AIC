package dev.engine_room.flywheel.protectedprobe;

import static dev.engine_room.flywheel.protectedprobe.Probe.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Objects;
import java.util.UUID;

import com.mojang.logging.LogUtils;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.builder.GunItemBuilder;

import dev.engine_room.flywheel.api.skin.ItemSkinInstance;
import dev.engine_room.flywheel.api.skin.SkinDatabase;
import dev.engine_room.flywheel.api.skin.SkinModelUpdate;
import dev.engine_room.flywheel.api.skin.SkinRemoteAvatarUpdate;
import dev.engine_room.flywheel.api.skin.SkinUpdate;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** Read-only skin checks, player setup and tracking assertions in the game processes. */
final class ClusterFixture {
	static final UUID SUBJECT_A = ClusterOperator.subject(A), SUBJECT_B = ClusterOperator.subject(B);
	private static final String PRIMARY = "probe_" + DIR.getFileName(), SECONDARY = PRIMARY + "_second";
	private static final Identifier ADAPTER = Identifier.parse("tacz:display"), GEAR = Identifier.parse("fwprobe:gear");
	private static final Path X = Path.of("mare-io.fwskin"), Y = Path.of("variant.fwskin");

	static int[] prepare(boolean second) throws Exception {
		if (!ClusterDatabase.local() || !SkinDatabase.realm().equals(REALMS && second ? SECONDARY : PRIMARY))
			throw new IllegalStateException("Isolated loopback realm required");
		if (OTHER != null && (TARGET.equals(OTHER) || hash(TARGET).equals(hash(OTHER))))
			throw new AssertionError("Expected two distinct instance keys and assets");
		try (var db = SkinDatabase.connect()) {
			verifyReader(db);
			if (second && (Files.exists(X) || Files.exists(Y) || Files.exists(Path.of("mare-io.fwavatar")))) {
				throw new AssertionError("S2 must start without fixture assets");
			}
			return new int[]{size(db, TARGET), OTHER != null ? size(db, OTHER) : 0};
		}
	}

	private static void verifyReader(Connection db) throws SQLException {
		if (System.getenv("SETUP_WRITER") != null || System.getenv("SETUP_HOST") != null)
			throw new AssertionError("Unexpected setup credentials");
		try (var sql = db.createStatement()) {
			try (var current = sql.executeQuery("SELECT current_user")) {
				if (!current.next() || !"probe_reader".equals(current.getString(1))) throw new AssertionError("Wrong reader");
			}
			for (var table : new String[]{"fw_asset", "fw_binding", "fw_entitlement"}) {
				for (var write : new String[]{"INSERT INTO " + table + " SELECT * FROM " + table,
						"UPDATE " + table + " SET realm=realm", "DELETE FROM " + table}) {
					try {
						sql.executeUpdate(write + " WHERE false");
						throw new AssertionError("Unexpected write permission on " + table);
					} catch (SQLException denied) {
						if (!"42501".equals(denied.getSQLState())) throw denied;
					}
				}
			}
			if (HANDOFF) {
				try (var roles = sql.executeQuery("""
						SELECT has_table_privilege('probe_reader','probe_inventory','SELECT,INSERT,UPDATE,DELETE')
							OR has_table_privilege('probe_writer','probe_inventory','SELECT,INSERT,UPDATE,DELETE')
							OR has_table_privilege('probe_host','fw_asset','SELECT,INSERT,UPDATE,DELETE')
							OR has_table_privilege('probe_host','fw_binding','SELECT,INSERT,UPDATE,DELETE')
							OR has_table_privilege('probe_host','fw_entitlement','SELECT,INSERT,UPDATE,DELETE')
						""")) {
					if (!roles.next() || roles.getBoolean(1)) throw new AssertionError("Mixed inventory and skin permissions");
				}
			}
		}
		LogUtils.getLogger().info("CLUSTER_READER role=probe_reader denied=9 inventoryIsolated={} transport={}",
				HANDOFF, ClusterDatabase.transport(db));
	}

	// Read both partitions independently of the production lookup. A switch must not mutate the idle realm.
	static void verifyRealms(int phase) throws Exception {
		int primary = 0, secondary = 0;
		try (var db = SkinDatabase.connect();
				var query = db.prepareStatement("SELECT realm,subject,digest FROM fw_entitlement WHERE realm IN (?,?)")) {
			query.setString(1, PRIMARY);
			query.setString(2, SECONDARY);
			try (var result = query.executeQuery()) {
				while (result.next()) {
					if (!SUBJECT_A.equals(result.getObject(2, UUID.class))) throw new AssertionError("Unexpected entitled viewer");
					String digest = result.getString(3);
					int bit = hash(TARGET).equals(digest) ? 1 : OTHER != null && hash(OTHER).equals(digest) ? 2 : 0;
					if (bit == 0) throw new AssertionError("Unexpected entitlement digest");
					if (PRIMARY.equals(result.getString(1))) primary |= bit;
					else secondary |= bit;
				}
			}
		}
		boolean onSecond = phase >= 3 && phase <= 5;
		if (primary != (onSecond ? MASK[2] : MASK[phase]) || secondary != (phase < 3 ? 0 : MASK[Math.min(phase, 5)]))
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

	static void join(ServerPlayer a, ServerPlayer b, int phase) throws Exception {
		channels(a, SUBJECT_A);
		channels(b, SUBJECT_B);
		if (a.level() != b.level()) throw new AssertionError("Expected the same dimension");
		if (HANDOFF) {
			InventoryHandoff.join(a, b, phase);
			return;
		}
		if (phase != 6) {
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
				|| !NetworkRegistry.hasChannel(player.connection, SkinUpdate.TYPE.id())
				|| HANDOFF_AVATAR && !NetworkRegistry.hasChannel(player.connection, SkinRemoteAvatarUpdate.TYPE.id()))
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

	static boolean watching(ServerPlayer a, ServerPlayer b, int phase) {
		if (HANDOFF) InventoryHandoff.check(a, b, phase);
		else {
			check(a, TARGET);
			check(b, OTHER);
		}
		if (a.level() != b.level() || Math.abs(a.distanceTo(b) - 6) > 0.1)
			throw new AssertionError("Expected paired players six blocks apart, A=" + a.position() + " B=" + b.position());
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
