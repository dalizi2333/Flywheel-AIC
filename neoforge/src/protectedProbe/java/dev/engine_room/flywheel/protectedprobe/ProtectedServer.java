package dev.engine_room.flywheel.protectedprobe;

import static dev.engine_room.flywheel.protectedprobe.Probe.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;

import com.mojang.logging.LogUtils;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import dev.engine_room.flywheel.api.skin.SkinAsset;
import dev.engine_room.flywheel.api.skin.SkinDatabase;
import dev.engine_room.flywheel.api.skin.SkinModelUpdate;
import dev.engine_room.flywheel.api.skin.SkinUpdate;
import dev.engine_room.flywheel.api.skin.SkinRegistry;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** The fixture writes only SQL. Production polling, entitlement checks and delivery run unmodified. */
@Mod(value = "flywheel_protected_probe", dist = Dist.DEDICATED_SERVER)
public final class ProtectedServer {
	private static final int[] MODELS = TRANSFER ? new int[]{0, 1, 1, 1, 1, 1} : new int[]{0, 1, 1, 1, 2, 3, 3};
	private static final int[] CLEARS = TRANSFER ? new int[]{0, 0, 0, 0, 1, 1} : new int[]{0, 0, 1, 1, 1, 1, 2};
	private static final UUID SUBJECT_A = id(A), SUBJECT_B = id(B);
	private static long pages, pagesA, pagesB;
	private static String allowed;
	private static boolean invalid;
	private ServerPlayer first, second;
	private long baseline;
	private int phase = -1, size;
	private String digest;
	private boolean finished;

	public ProtectedServer() {
		NeoForge.EVENT_BUS.addListener(ServerStartedEvent.class, event -> {
			try {
				seed();
				mark("server.ready");
			} catch (Exception e) {
				fail("server", e);
				event.getServer().halt(false);
			}
		});
		NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> {
			if (finished) return;
			try {
				step(event.getServer());
			} catch (Exception | AssertionError e) {
				finished = true;
				fail("server", e);
				event.getServer().halt(false);
			}
		});
	}

	private static UUID id(String role) {
		return UUID.nameUUIDFromBytes(("OfflinePlayer:" + role).getBytes(StandardCharsets.UTF_8));
	}

	public static synchronized void resolved(Map<SkinRegistry.Target, SkinRegistry.Resolved> rows) {
		boolean foundA = false, foundB = false;
		for (var entry : rows.entrySet()) {
			invalid |= !entry.getKey().target().equals(TARGET.toString());
			var row = entry.getValue();
			if (SUBJECT_B.equals(row.subject())) {
				foundB = true;
				invalid |= row.digest() != null || row.asset() != null || row.revision() != 1;
			} else if (SUBJECT_A.equals(row.subject())) {
				foundA = true;
				allowed = row.digest();
				invalid |= row.revision() != 1;
			}
		}
		if (foundA && foundB) pages++;
		if (foundA) pagesA++;
		if (foundB) pagesB++;
	}

	private void advance() {
		synchronized (ProtectedServer.class) {
			baseline = TRANSFER ? (phase + 1 == LAST ? pagesB : pagesA) : pages;
		}
		mark("phase" + ++phase);
	}

	private void seed() throws Exception {
		if (!"127.0.0.1".equals(System.getenv("FW_PG_HOST")) || !SkinDatabase.realm().startsWith("probe_"))
			throw new IllegalStateException("Disposable loopback cluster required");
		var bytes = Files.readAllBytes(Path.of("mare-io.fwskin"));
		if (SkinAsset.decode(bytes).vertexCount() != 5784) throw new IllegalArgumentException("Expected Mare-io");
		size = bytes.length;
		digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
		try (var db = SkinDatabase.connect()) {
			SkinDatabase.initialize(db);
			db.setAutoCommit(false);
			try (var asset = db.prepareStatement("INSERT INTO fw_asset VALUES (?,?,?)");
					var bind = db.prepareStatement("INSERT INTO fw_binding VALUES (?,?,'tacz:display',?,1,?)")) {
				asset.setString(1, SkinDatabase.realm());
				asset.setString(2, digest);
				asset.setBytes(3, bytes);
				asset.executeUpdate();
				// Same non-null digest, even for B. No change in binding revision during revocation.
				for (String role : new String[]{A, B}) {
					bind.setString(1, SkinDatabase.realm());
					bind.setObject(2, id(role));
					bind.setString(3, TARGET.toString());
					bind.setString(4, digest);
					bind.executeUpdate();
				}
				db.commit();
			}
		}
	}

	private void authorize(boolean grant) throws Exception {
		try (var db = SkinDatabase.connect();
				var change = db.prepareStatement(grant ? "INSERT INTO fw_entitlement VALUES (?,?,?)" :
						"DELETE FROM fw_entitlement WHERE realm=? AND subject=? AND digest=?")) {
			change.setString(1, SkinDatabase.realm());
			change.setObject(2, id(A));
			change.setString(3, digest);
			if (change.executeUpdate() != 1) throw new AssertionError("Invalid grant transition");
		}
	}

	private static void equip(ServerPlayer viewer, String name) {
		if (!viewer.getUUID().equals(id(name)) ||
				!NetworkRegistry.hasChannel(viewer.connection, SkinModelUpdate.TYPE.id()) ||
				!NetworkRegistry.hasChannel(viewer.connection, SkinUpdate.TYPE.id()))
			throw new AssertionError("Wrong identity or missing install/clear channel for " + name);
		LogUtils.getLogger().info("PROTECTED_HOST {} uuid={} bothChannels=true", name, viewer.getUUID());
		if (TRANSFER) return;
		var item = GunItemBuilder.create().setId(Identifier.parse("fwprobe:gear")).build();
		if (item.isEmpty()) throw new AssertionError("Missing TaCZ host");
		viewer.setMainArm(HumanoidArm.RIGHT);
		viewer.setItemInHand(InteractionHand.MAIN_HAND, item);
		viewer.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
	}

	private void step(MinecraftServer server) throws Exception {
		Receipt.assertNotSent(B);
		var players = server.getPlayerList();
		var a = players.getPlayerByName(A);
		var b = players.getPlayerByName(B);
		if (phase == -1) {
			if (a == null || b == null) return;
			equip(first = a, A);
			equip(second = b, B);
			if (TRANSFER) GunTransfer.equip(a, b, ITEM);
			advance();
			return;
		}
		if (phase == LAST && has("next" + phase)) {
			if (!has(A + ".pass") || !has(B + ".pass") || a != null || b != null) return;
			verify();
			LogUtils.getLogger().info("PROTECTED_SERVER_PASS A models={} bytes={} clears={} B models={} bytes={} clears={}",
					Receipt.sentModels(A), Receipt.sentBytes(A), Receipt.sentClears(A),
					Receipt.sentModels(B), Receipt.sentBytes(B), Receipt.sentClears(B));
			finished = true;
			mark("server.pass");
			server.halt(false);
			return;
		}
		if (second != b) throw new AssertionError("Lost B during run");
		if (!has("next" + phase)) return;
		int next = phase + 1;
		if (!has("detached" + next)) verify();
		if (TRANSFER) {
			if (a != first) throw new AssertionError("Lost A during transfer");
			switch (next) {
			case 1 -> authorize(true);
			case 2 -> GunTransfer.swap(a);
			case 3 -> GunTransfer.select(a);
			case 4 -> GunTransfer.drop(a, b);
			case 5 -> GunTransfer.pickup(a, b);
			default -> throw new AssertionError("Unknown transfer step");
			}
		} else if (next == REVOKED_LOGIN || next == GRANTED_LOGIN) {
			var detached = "detached" + next;
			if (a == null) {
				if (!has(detached)) mark(detached);
				return;
			}
			if (a == first) return;
			if (!has(detached)) throw new AssertionError("No disconnect observed");
			equip(first = a, A);
		} else {
			if (a != first) throw new AssertionError("Lost A");
			authorize(next == 1 || next == 4);
		}
		advance();
	}

	private void verify() {
		synchronized (ProtectedServer.class) {
			if (invalid) throw new AssertionError("Wrong binding or grant to B");
			if (TRANSFER) {
				// No carrier at phase 4. The last phase requires a fresh, denied lookup for B.
				if (phase < 4 && (pagesA <= baseline || !(phase == 0 ? allowed == null : digest.equals(allowed))))
					throw new AssertionError("Wrong carried-item lookup for A");
				if (phase == LAST && pagesB <= baseline) throw new AssertionError("Missing B lookup after pickup");
			} else {
				boolean granted = phase == 1 || phase == 4 || phase == GRANTED_LOGIN;
				if (pages <= baseline || !(granted ? digest.equals(allowed) : allowed == null))
					throw new AssertionError("Missing or incorrect registry page at phase " + phase);
			}
		}
		if (Receipt.sentModels(A) != MODELS[phase] || Receipt.sentClears(A) != CLEARS[phase] ||
				Receipt.sentBytes(A) != (long) size * MODELS[phase] ||
				!Receipt.sentDigest(A).equals(phase == 0 ? "none" : digest))
			throw new AssertionError("Wrong A sends at phase " + phase);
	}
}
