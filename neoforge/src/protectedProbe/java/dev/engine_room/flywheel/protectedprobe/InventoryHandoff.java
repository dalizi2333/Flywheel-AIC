package dev.engine_room.flywheel.protectedprobe;

import static dev.engine_room.flywheel.protectedprobe.ClusterFixture.SUBJECT_A;
import static dev.engine_room.flywheel.protectedprobe.ClusterFixture.SUBJECT_B;
import static dev.engine_room.flywheel.protectedprobe.Probe.*;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.sql.Connection;
import java.sql.Driver;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Properties;
import java.util.UUID;

import com.mojang.logging.LogUtils;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.attachment.AttachmentType;

import dev.engine_room.flywheel.api.skin.ItemSkinInstance;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.ItemStackWithSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Test-only host for two coordinated, offline inventory moves. No skin bytes, cache or grants
 * participate. Never enable on a normal world. A general inventory service would additionally
 * need crash recovery across saves and external transactions.
 */
final class InventoryHandoff {
	private static final Identifier ADAPTER = Identifier.parse("tacz:display");
	private static final Identifier GEAR = Identifier.parse("fwprobe:gear");
	private static final String SERIAL = "fwprobe:issue";
	private static UUID serial;
	private int staged;

	// Separate host credential. Neither this role nor the game reader can grant skins.
	private static Connection storage() throws Exception {
		int port = Integer.parseInt(System.getenv("FW_PG_PORT"));
		var props = new Properties();
		props.setProperty("user", "probe_host");
		props.setProperty("password", System.getenv("FW_PROBE_INVENTORY"));
		props.setProperty("sslmode", ClusterDatabase.TLS ? "verify-full" : "disable");
		if (ClusterDatabase.TLS) props.setProperty("sslrootcert", System.getenv("FW_PG_ROOT_CERT"));
		props.setProperty("socketTimeout", "5");
		props.setProperty("ApplicationName", "InventoryHandoff");
		var driver = (Driver) Class.forName("org.postgresql.Driver").getConstructor().newInstance();
		return driver.connect("jdbc:postgresql://" + ClusterDatabase.HOST + ":" + port + "/postgres", props);
	}

	static void join(ServerPlayer a, ServerPlayer b, int phase) throws Exception {
		if (!a.getInventory().isEmpty() || !b.getInventory().isEmpty())
			throw new AssertionError("Destination inventory is occupied");
		if (phase == 0) {
			GunTransfer.equip(a, b, ITEM);
			serial = UUID.randomUUID();
			var gun = a.getMainHandItem();
			CustomData.update(DataComponents.CUSTOM_DATA, gun, tag -> tag.putString(SERIAL, serial.toString()));
			((IGun) gun.getItem()).setCurrentAmmoCount(gun, 5);
			a.getInventory().setItem(9, new ItemStack(Items.PAPER, 7));
			b.getInventory().setItem(9, new ItemStack(Items.STICK, 11));
			GunTransfer.swap(a);
			GunTransfer.select(a);
			LogUtils.getLogger().info("HANDOFF_ISSUE id={} serial={}", ITEM, serial);
			return;
		}
		if (phase != 3 && phase != 6) throw new AssertionError("Unexpected route");
		try (var db = storage()) {
			db.setAutoCommit(false);
			// Simulate an interrupted paired claim. Neither player has been given anything yet.
			var partial = claim(db, phase, SUBJECT_A);
			db.rollback();
			var left = claim(db, phase, SUBJECT_A);
			var right = claim(db, phase, SUBJECT_B);
			if (left == null || right == null || !Arrays.equals(left, partial))
				throw new AssertionError("Partial claim did not roll back");
			var first = Snapshot.decode(a, left, phase);
			var other = Snapshot.decode(b, right, phase);
			if (claim(db, phase, SUBJECT_A) != null || claim(db, phase, SUBJECT_B) != null)
				throw new AssertionError("Repeated claim");
			// Validate the entire pair before touching either live player.
			try {
				first.apply(a);
				other.apply(b);
				check(a, b, phase);
				db.commit();
			} catch (Exception | AssertionError error) {
				a.getInventory().clearContent();
				b.getInventory().clearContent();
				db.rollback();
				throw error;
			}
			if (claim(db, phase, SUBJECT_A) != null || claim(db, phase, SUBJECT_B) != null)
				throw new AssertionError("Consumed inventory was handed out again");
			GunTransfer.restore(a, b, first.selected, other.selected);
			LogUtils.getLogger().info("HANDOFF_RESTORE phase={} carrier={} serial={} bytes={}/{} rollback=true replay=0",
					phase, phase == 3 ? A : B, serial, left.length, right.length);
		}
	}

	private static byte[] claim(Connection db, int leg, UUID subject) throws Exception {
		try (var q = db.prepareStatement("DELETE FROM probe_inventory WHERE leg=? AND subject=? AND ready RETURNING body")) {
			q.setInt(1, leg);
			q.setObject(2, subject);
			try (var r = q.executeQuery()) {
				return r.next() ? r.getBytes(1) : null;
			}
		}
	}

	// PlayerList.remove fires this event before the built-in player save.
	void depart(ServerPlayer player, int phase) throws Exception {
		int leg = phase + 1;
		if (!SUBJECT_A.equals(player.getUUID()) && !SUBJECT_B.equals(player.getUUID()))
			throw new AssertionError("Unexpected account");
		var state = Snapshot.capture(player);
		state.check(player, phase);
		byte[] bytes = state.encode(player);
		// Prove a lossless round trip before detaching the only live stack.
		var restored = Snapshot.decode(player, bytes, phase);
		for (int slot = 0; slot < state.items.length; slot++)
			if (!ItemStack.matches(state.items[slot], restored.items[slot])) throw new AssertionError("Slot changed " + slot);
		try (var db = storage();
				var put = db.prepareStatement("INSERT INTO probe_inventory(leg,subject,body) VALUES (?,?,?)")) {
			put.setInt(1, leg);
			put.setObject(2, player.getUUID());
			put.setBytes(3, bytes);
			if (put.executeUpdate() != 1 || claim(db, leg, player.getUUID()) != null)
				throw new AssertionError("Unpublished inventory was visible");
		}
		player.getInventory().clearContent();
		player.getInventory().setSelectedSlot(0);
		staged++;
	}

	void publish(MinecraftServer server, int phase) throws Exception {
		if (staged != 2 || server.getPlayerList().getPlayerCount() != 0)
			throw new AssertionError("Both players must be offline");
		verifyEmpty(server);
		try (var db = storage();
				var publish = db.prepareStatement("UPDATE probe_inventory SET ready=true WHERE leg=? AND NOT ready")) {
			db.setAutoCommit(false);
			publish.setInt(1, phase + 1);
			if (publish.executeUpdate() != 2) throw new AssertionError("Incomplete inventory batch");
			db.commit();
		}
		LogUtils.getLogger().info("HANDOFF_PUBLISH leg={} offline=2 sourceEmpty=2 unpublishedClaims=0", phase + 1);
	}

	private static CompoundTag saved(MinecraftServer server, UUID id) throws Exception {
		var path = server.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(id + ".dat");
		return NbtIo.readCompressed(path, NbtAccounter.create(4 * 1024 * 1024));
	}

	private static void verifyEmpty(MinecraftServer server) throws Exception {
		for (var id : new UUID[]{SUBJECT_A, SUBJECT_B}) {
			var data = saved(server, id);
			if (!data.getList("Inventory").orElseThrow().isEmpty() || data.getIntOr("SelectedItemSlot", -1) != 0)
				throw new AssertionError("Source player save still holds inventory");
		}
	}

	static void finish(MinecraftServer server, boolean second, ServerPlayer a, ServerPlayer b) throws Exception {
		if (server.getPlayerList().getPlayerCount() != 0) throw new AssertionError("Players still online");
		if (second) verifyEmpty(server);
		else {
			for (var player : new ServerPlayer[]{a, b}) {
				var saved = Snapshot.parse(player, saved(server, player.getUUID()), LAST);
				var actual = Snapshot.capture(player);
				for (int i = 0; i < saved.items.length; i++)
					if (!ItemStack.matches(saved.items[i], actual.items[i])) throw new AssertionError("Changed saved slot " + i);
			}
		}
		try (var db = storage(); var query = db.createStatement();
				var rows = query.executeQuery("SELECT count(*) FROM probe_inventory")) {
			if (!rows.next() || rows.getLong(1) != 0) throw new AssertionError("Unclaimed inventories");
		}
		LogUtils.getLogger().info("HANDOFF_SAVED server={} carrier={} serial={} pending=0", second ? 2 : 1, second ? "none" : B, serial);
	}

	static void check(ServerPlayer a, ServerPlayer b, int phase) {
		Snapshot.capture(a).check(a, phase);
		Snapshot.capture(b).check(b, phase);
	}

	static void useAmmo(ServerPlayer player) {
		ItemStack weapon = player.getMainHandItem();
		((IGun) weapon.getItem()).setCurrentAmmoCount(weapon, 3);
	}

	static void verifyGun(ItemStack stack, int count) {
		if (!(stack.getItem() instanceof IGun gun) || !GEAR.equals(gun.getGunId(stack)) || stack.getCount() != 1
				|| !TARGET.equals(ItemSkinInstance.target(stack, ADAPTER, GEAR)) || gun.getCurrentAmmoCount(stack) != count)
			throw new AssertionError("Changed identity, quantity or ammunition");
		var saved = UUID.fromString(stack.get(DataComponents.CUSTOM_DATA).copyTag().getStringOr(SERIAL, ""));
		if (serial == null) serial = saved;
		if (!serial.equals(saved)) throw new AssertionError("Unexpected issue serial");
		for (var type : new AttachmentType[]{AttachmentType.MUZZLE, AttachmentType.GRIP, AttachmentType.SCOPE}) {
			var id = Identifier.fromNamespaceAndPath("fwprobe", type.name().toLowerCase(java.util.Locale.ROOT));
			if (!id.equals(gun.getAttachmentId(stack, type))) throw new AssertionError("Missing " + id);
		}
	}

	private record Snapshot(int selected, ItemStack[] items) {
		static Snapshot capture(ServerPlayer player) {
			var inventory = player.getInventory();
			var items = new ItemStack[inventory.getContainerSize()];
			for (int i = 0; i < items.length; i++) items[i] = inventory.getItem(i);
			return new Snapshot(inventory.getSelectedSlot(), items);
		}

		private void check(ServerPlayer player, int phase) {
			boolean first = SUBJECT_A.equals(player.getUUID());
			boolean holds = first ? phase <= 3 : phase >= 5;
			if (selected != (holds ? 1 : 0) || items[0].getCount() != 1 || !(items[0].getItem() instanceof IGun plain)
					|| !GEAR.equals(plain.getGunId(items[0])) || ItemSkinInstance.target(items[0], ADAPTER, GEAR) != null
					|| !items[9].is(first ? Items.PAPER : Items.STICK) || items[9].getCount() != (first ? 7 : 11))
				throw new AssertionError("Wrong inventory owner, controls or held slot " + player.getGameProfile().name());
			if (holds) verifyGun(items[1], first ? 5 : 3);
			for (int i = 1; i < items.length; i++)
				if (i != 9 && !(holds && i == 1) && !items[i].isEmpty())
					throw new AssertionError("Unexpected stack at " + i);
		}

		private byte[] encode(ServerPlayer player) throws Exception {
			var entries = new ArrayList<ItemStackWithSlot>();
			for (int i = 0; i < items.length; ++i)
				if (!items[i].isEmpty()) entries.add(new ItemStackWithSlot(i, items[i]));
			var ops = player.registryAccess().createSerializationContext(NbtOps.INSTANCE);
			var tag = new CompoundTag();
			tag.putInt("SelectedItemSlot", selected);
			tag.put("Inventory", ItemStackWithSlot.CODEC.listOf().encodeStart(ops, entries).getOrThrow());
			var bytes = new ByteArrayOutputStream();
			NbtIo.write(tag, new DataOutputStream(bytes));
			return bytes.toByteArray();
		}

		private static Snapshot decode(ServerPlayer player, byte[] bytes, int phase) throws Exception {
			var in = new DataInputStream(new ByteArrayInputStream(bytes));
			var tag = NbtIo.read(in, NbtAccounter.create(256 * 1024));
			if (in.available() != 0) throw new AssertionError("Unexpected inventory bytes");
			return parse(player, tag, phase);
		}

		private static Snapshot parse(ServerPlayer player, CompoundTag tag, int phase) {
			var items = new ItemStack[player.getInventory().getContainerSize()];
			Arrays.fill(items, ItemStack.EMPTY);
			var ops = player.registryAccess().createSerializationContext(NbtOps.INSTANCE);
			for (var slot : ItemStackWithSlot.CODEC.listOf().parse(ops, tag.get("Inventory")).getOrThrow()) {
				if (!slot.isValidInContainer(items.length) || !items[slot.slot()].isEmpty() || slot.stack().isEmpty())
					throw new AssertionError("Invalid inventory slot");
				items[slot.slot()] = slot.stack();
			}
			var result = new Snapshot(tag.getIntOr("SelectedItemSlot", -1), items);
			result.check(player, phase);
			return result;
		}

		private void apply(ServerPlayer player) {
			for (int i = 0; i < items.length; i++) if (!items[i].isEmpty()) player.getInventory().setItem(i, items[i]);
			player.getInventory().setSelectedSlot(selected);
		}
	}
}
