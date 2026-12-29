package dev.engine_room.flywheel.protectedprobe;

import static dev.engine_room.flywheel.protectedprobe.Probe.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.Connection;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.mojang.logging.LogUtils;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import dev.engine_room.flywheel.api.database.LocalAssetDatabase;
import dev.engine_room.flywheel.api.skin.SkinAsset;
import dev.engine_room.flywheel.api.skin.SkinAvatarUpdate;
import dev.engine_room.flywheel.api.skin.SkinAvatarEffectsReady;
import dev.engine_room.flywheel.api.skin.SkinDatabase;
import dev.engine_room.flywheel.api.skin.SkinItemMaterialReady;
import dev.engine_room.flywheel.api.skin.SkinModelReference;
import dev.engine_room.flywheel.api.skin.SkinModelUpdate;
import dev.engine_room.flywheel.api.skin.SkinRemoteAvatarUpdate;
import dev.engine_room.flywheel.api.skin.SkinUpdate;
import dev.engine_room.flywheel.api.skin.SkinRegistry;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** SQL fixtures exercise production polling. Burst isolates direct delivery on the same network channels. */
@Mod(value = "flywheel_protected_probe", dist = Dist.DEDICATED_SERVER)
public final class ProtectedServer {
	private static final UUID SUBJECT_A = id(A), SUBJECT_B = id(B);
	private static long pages, pagesA, pagesB;
	private static AvatarProbeServer avatars;
	private final ActionServer actions = ACTIONS ? new ActionServer() : null;
	private static String allowed;
	private static boolean invalid;
	private static boolean legacyResolved;
	private ServerPlayer first, second;
	private long baseline, baselineA, baselineB;
	private int phase = -1, size, avatarSize;
	private String digest;
	private SkinAsset burst;
	private boolean finished;
	private boolean left, returned, rejoined;
	private long deniedOnly;

	public ProtectedServer() {
		if (THREE) {
			avatars = HOT ? new HotSwapServer() : SPLIT ? new SplitViewServer() : new SharedAvatarServer();
			avatars.install();
			return;
		}
		if (CLUSTER) {
			new ClusterServer();
			return;
		}
		if (TRACKING) {
			NeoForge.EVENT_BUS.addListener(PlayerEvent.StopTracking.class, event -> {
				if (phase != AWAY || event.getEntity() != first || event.getTarget() != second) return;
				left = true;
				synchronized (ProtectedServer.class) {
					deniedOnly = pagesB - pages;
				}
				logTracking("stop", first);
			});
			NeoForge.EVENT_BUS.addListener(PlayerEvent.StartTracking.class, event -> {
				if (!(event.getEntity() instanceof ServerPlayer viewer) || !SUBJECT_A.equals(viewer.getUUID())
						|| event.getTarget() != second) return;
				if (phase == RETURN && viewer == first && left) {
					returned = true;
					logTracking("return", viewer);
				}
				// Pairing can precede the first post-login server tick.
				if (has("detached" + REJOIN) && (phase == RETURN || phase == REJOIN)) {
					rejoined = true;
					logTracking("rejoin", viewer);
				}
			});
		}
		// PostgreSQL-only fixtures provision their schema before the real service probes it.
		NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, ServerStartedEvent.class, event -> {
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

	private void logTracking(String action, ServerPlayer viewer) {
		LogUtils.getLogger().info("PROTECTED_TRACK {} distance={} viewer={} holder={} target={}",
				action, viewer.distanceTo(second), viewer.getUUID(), second.getUUID(), TARGET);
	}

	private static UUID id(String role) {
		return UUID.nameUUIDFromBytes(("OfflinePlayer:" + role).getBytes(StandardCharsets.UTF_8));
	}

	public static synchronized void resolved(Map<SkinRegistry.Target, SkinRegistry.Resolved> rows) {
		if (avatars != null) {
			avatars.resolved(rows);
			return;
		}
		if (COMBINED) {
			CombinedLookup.resolved(rows);
			return;
		}
		if (REUSE) {
			ReuseFixture.resolved(rows, SUBJECT_A, SUBJECT_B);
			return;
		}
		if (CLUSTER) {
			ClusterServer.resolved(rows);
			return;
		}
		boolean foundA = false, foundB = false;
		for (var entry : rows.entrySet()) {
			invalid |= !entry.getKey().target().equals(TARGET.toString());
			var row = entry.getValue();
			if (SUBJECT_B.equals(row.subject())) {
				foundB = true;
				if (MIXED || MIXED_ITEM) {
					invalid |= !HASH_X.equals(row.digest()) || row.revision() != 1;
					if (row.asset() != null) {
						invalid |= (MIXED ? row.asset().effects() == null : row.asset().material() == null)
								|| !HASH_X.equals(row.asset().digest());
						legacyResolved = true;
					}
				} else invalid |= row.digest() != null || row.asset() != null || row.revision() != 1;
			} else if (SUBJECT_A.equals(row.subject())) {
				foundA = true;
				allowed = row.digest();
				invalid |= row.revision() != 1 && !(WARDROBE && AVATAR && row.revision() == 2);
			}
		}
		if (foundA && foundB) pages++;
		if (foundA) pagesA++;
		if (foundB) pagesB++;
	}

	private void advance() {
		if (REUSE) ReuseFixture.resetPage();
		if (COMBINED) CombinedLookup.reset();
		synchronized (ProtectedServer.class) {
			baseline = pages;
			baselineA = pagesA;
			baselineB = pagesB;
		}
		mark("phase" + ++phase);
	}

	private static final boolean LOCAL = has("local-library");

	private static String realm() {
		return LOCAL ? "default" : SkinDatabase.realm();
	}

	private static Connection writer() throws Exception {
		if (!LOCAL) return SkinDatabase.connect();
		if (!Files.isSameFile(Path.of(""), DIR.resolve("Server")) || System.getenv("FW_PG_HOST") != null
				|| !Files.isRegularFile(DIR.resolve("Server/mare-io.fwskin")))
			throw new IllegalStateException("Local writes require the disposable server directory");
		return LocalAssetDatabase.open(LocalAssetDatabase.file(Path.of("")));
	}

	private void seed() throws Exception {
		if (!BURST && !LOCAL && (!"127.0.0.1".equals(System.getenv("FW_PG_HOST")) || !SkinDatabase.realm().startsWith("probe_")))
			throw new IllegalStateException("Disposable loopback cluster required");
		if (COMBINED) {
			avatarSize = seedBinding(Path.of("mare-io.fwavatar"), true);
		}
		size = seedBinding(Path.of("mare-io.fwskin"), false);
		// Explicitly authorize the legacy receiver. Permission alone must not cause an FWY2/FWS2 send.
		if (MIXED || MIXED_ITEM) authorize(true, digest, SUBJECT_B);
	}

	private int seedBinding(Path file, boolean remote) throws Exception {
		var bytes = Files.readAllBytes(file);
		var model = SkinAsset.decode(bytes);
		if ((AVATAR || remote) ? !model.isAvatar() : model.isAvatar() || model.vertexCount() != 5784)
			throw new IllegalArgumentException("Unexpected probe asset");
		String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
		if (!remote) digest = hash;
		if (COMBINED && !hash.equals(Probe.hash(remote ? Combined.BODY.key() : TARGET)))
			throw new AssertionError("Unexpected asset digest");
		if (BURST) {
			burst = model;
			return bytes.length;
		}
		try (var db = writer()) {
			if (!LOCAL) SkinDatabase.initialize(db);
			db.setAutoCommit(false);
			try (var asset = db.prepareStatement("INSERT INTO fw_asset VALUES (?,?,?)");
					var bind = db.prepareStatement("INSERT INTO fw_binding VALUES (?,?,?,?,1,?)")) {
				asset.setString(1, realm());
				asset.setString(2, hash);
				asset.setBytes(3, bytes);
				asset.executeUpdate();
				// Same assignment (or option) for B. A grant change never rewrites the assignment.
				for (String role : new String[]{A, B}) {
					bind.setString(1, realm());
					bind.setObject(2, LOCAL ? id(role).toString() : id(role));
					bind.setString(3, AVATAR || remote ? "ysm:avatar" : "tacz:display");
					bind.setString(5, hash);
					var target = remote ? SkinRemoteAvatarUpdate.target(A.equals(role) ? SUBJECT_B : SUBJECT_A) : TARGET;
					for (var key : REUSE ? ReuseFixture.keys(role) : List.of(target)) {
						bind.setString(4, key.toString());
						if (WARDROBE) bind.setString(5, null);
						bind.executeUpdate();
						if (WARDROBE) {
							// Cover both a gun-type offer and a single serial, without auto-selecting either.
							String scope = !AVATAR && PARTS ? "fwprobe:gear" : key.toString();
							bind.setString(4, dev.engine_room.flywheel.api.skin.SkinChoices.key(scope, "mare_io"));
							bind.setString(5, hash);
							bind.executeUpdate();
						}
					}
				}
				db.commit();
			}
		}
		return bytes.length;
	}

	private void authorize(boolean grant) throws Exception {
		authorize(grant, digest);
	}

	private void authorize(boolean grant, String hash) throws Exception {
		authorize(grant, hash, SUBJECT_A);
	}

	private void authorize(boolean grant, String hash, UUID viewer) throws Exception {
		try (var db = writer();
				var change = db.prepareStatement(grant ? "INSERT INTO fw_entitlement VALUES (?,?,?)" :
						"DELETE FROM fw_entitlement WHERE realm=? AND subject=? AND digest=?")) {
			change.setString(1, realm());
			change.setObject(2, LOCAL ? viewer.toString() : viewer);
			change.setString(3, hash);
			if (change.executeUpdate() != 1) throw new AssertionError("Invalid grant transition");
		}
	}

	private static void equip(ServerPlayer viewer, String name) {
		if (!viewer.getUUID().equals(id(name)) ||
				COMBINED && !NetworkRegistry.hasChannel(viewer.connection, SkinRemoteAvatarUpdate.TYPE.id()) ||
				REUSE && !NetworkRegistry.hasChannel(viewer.connection, SkinModelReference.TYPE.id()) ||
				!NetworkRegistry.hasChannel(viewer.connection, AVATAR ? SkinAvatarUpdate.TYPE.id() : SkinModelUpdate.TYPE.id()) ||
				!NetworkRegistry.hasChannel(viewer.connection, SkinUpdate.TYPE.id()))
			throw new AssertionError("Wrong identity or missing install/clear channel for " + name);
		LogUtils.getLogger().info("PROTECTED_HOST {} uuid={} bothChannels=true", name, viewer.getUUID());
		if (TRANSFER || BURST || AVATAR) return;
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
			if (REUSE) {
				ReuseFixture.give(a, 0, BATCH);
				ReuseFixture.give(b, 0, BATCH);
			} else if (TRANSFER) GunTransfer.equip(a, b, ITEM);
			advance();
			return;
		}
		if (phase == LAST && has("next" + phase)) {
			if (!has(A + ".pass") || !has(B + ".pass") || a != null || b != null) return;
			verify();
			if (REUSE) LogUtils.getLogger().info("REUSE_PASS A refs={} B refs={}", Receipt.sentReferences(A), Receipt.sentReferences(B));
			LogUtils.getLogger().info("PROTECTED_SERVER_PASS A models={} bytes={} clears={} B models={} bytes={} clears={}",
					Receipt.sentModels(A), Receipt.sentBytes(A), Receipt.sentClears(A),
					Receipt.sentModels(B), Receipt.sentBytes(B), Receipt.sentClears(B));
			finished = true;
			mark("server.pass");
			server.halt(false);
			return;
		}
		if (second != b) throw new AssertionError("Lost B during run");
		if (actions != null && actions.tick(phase, a, b)) return;
		if (COMBINED || TRACKING && phase >= AWAY) GunTransfer.checkHolder(b);
		if (WORKBENCH && phase == 1) WorkbenchServer.tick(a, b);
		if (!has("next" + phase)) return;
		int next = phase + 1;
		if (!has("detached" + next)) verify();
		if (BURST) {
			if (a != first) throw new AssertionError("Lost A during burst");
			sendBurst(a, next);
		} else if (restartAt(next)) {
			var detached = "detached" + next;
			if (a == null) {
				if (!has(detached)) mark(detached);
				return;
			}
			if (a == first) return;
			if (!has(detached) || first.connection == a.connection) throw new AssertionError("No fresh connection");
			equip(first = a, A);
			if (TRACKING) GunTransfer.rejoin(a, b);
		} else if (REUSE) {
			if (a != first) throw new AssertionError("Lost A during reuse");
			switch (next) {
			case 1, 6 -> authorize(true);
			case 2, 4 -> ReuseFixture.revoke(a, next == 2);
			case 3, 7 -> ReuseFixture.give(a, ReuseFixture.inventorySize(next) - 1, 1);
			case 5 -> authorize(false);
			default -> throw new AssertionError("Unknown reuse step");
			}
		} else if (COMBINED) {
			if (a != first) throw new AssertionError("Lost A during combined probe");
			if (next >= Combined.AWAY) GunTransfer.moveHolder(a, b, next == Combined.AWAY);
			else {
				for (var channel : List.of(Combined.GUN, Combined.BODY))
					if (channel.active(next) != channel.active(phase))
						authorize(channel.active(next), Probe.hash(channel.key()));
			}
		} else if (TRANSFER) {
			if (a != first) throw new AssertionError("Lost A during transfer");
			switch (next) {
			case 1 -> authorize(true);
			case 2 -> GunTransfer.swap(a);
			case 3 -> GunTransfer.select(a);
			case 4 -> GunTransfer.drop(a, b);
			case 5 -> GunTransfer.pickup(a, b);
			case 6 -> GunTransfer.stow(b);
			case 7 -> GunTransfer.show(b);
			case 8 -> authorize(false);
			case 9 -> authorize(true);
			case AWAY -> GunTransfer.leave(a, b);
			case RETURN -> GunTransfer.returnToView(a, b);
			default -> throw new AssertionError("Unknown transfer step");
			}
		} else {
			if (a != first) throw new AssertionError("Lost A");
			if (WARDROBE && AVATAR && next == 3) {
				try (var db = writer(); var lock = db.prepareStatement(
						"UPDATE fw_binding SET revision=2,digest=? WHERE realm=? AND subject=? AND adapter='ysm:avatar' AND target='ysm:active'")) {
					lock.setString(1, digest);
					lock.setString(2, realm());
					lock.setObject(3, LOCAL ? SUBJECT_A.toString() : SUBJECT_A);
					if (lock.executeUpdate() != 1) throw new AssertionError("Missing self assignment");
				}
			}
			authorize(active(next));
		}
		advance();
	}

	// One server tick per batch. The replay follows an acknowledged, fully drained clear.
	private void sendBurst(ServerPlayer viewer, int next) {
		var adapter = Identifier.parse("tacz:display");
		var targets = switch (next) {
		case 1, 4 -> KEYS.subList(0, BATCH);
		case 2 -> KEYS.subList(0, BATCH - 1);
		case 3 -> KEYS.subList(BATCH - 1, BATCH);
		case 5 -> KEYS.subList(BATCH, BATCH * 2);
		default -> throw new AssertionError("Unknown burst phase");
		};
		boolean clear = next == 2 || next == 3;
		for (var key : targets) {
			boolean sent = clear ? new SkinUpdate(adapter, key, 2, null, null).sendTo(viewer)
					: new SkinModelUpdate(adapter, key, 1, burst).sendTo(viewer);
			if (!sent) throw new AssertionError("Missing channel for " + key);
		}
		LogUtils.getLogger().info("BURST_SEND phase={} packets={} revision={}", next, targets.size(), clear ? 2 : 1);
	}

	private void verify() {
		if (COMBINED) {
			CombinedLookup.verify(phase);
			Combined.GUN.sent(phase, size);
			Combined.BODY.sent(phase, avatarSize);
			return;
		}
		if (REUSE) ReuseFixture.verify(phase);
		else if (!BURST) verifyLookups();
		if (Receipt.sentModels(A) != deliveries(phase) || Receipt.sentClears(A) != CLEARS[phase] ||
				Receipt.sentBytes(A) != (long) size * deliveries(phase) ||
				!Receipt.sentDigest(A).equals(phase == 0 ? "none" : digest))
			throw new AssertionError("Wrong A sends at phase " + phase);
	}

	private void verifyLookups() {
		synchronized (ProtectedServer.class) {
			if (invalid) throw new AssertionError("Wrong binding or grant to B");
			if (MIXED_ITEM) {
				var adapter = Identifier.parse("tacz:display");
				if (!legacyResolved || !SkinItemMaterialReady.receivedFrom(first, adapter)
						|| SkinItemMaterialReady.receivedFrom(second, adapter))
					throw new AssertionError("Expected two registry lookups, only A with FWS2 renderer support");
				LogUtils.getLogger().info("MIXED_ITEM phase={} authorizedB=true materialA=true materialB=false sentB={}",
						phase, Receipt.sentBytes(B));
			}
			if (MIXED) {
				if (!legacyResolved || !SkinAvatarEffectsReady.receivedFrom(first) || SkinAvatarEffectsReady.receivedFrom(second))
					throw new AssertionError("Expected two registry lookups, only A with FWY2 renderer support");
				LogUtils.getLogger().info("MIXED_AVATAR phase={} authorizedB=true effectsA=true effectsB=false sentB={}",
						phase, Receipt.sentBytes(B));
			}
			if (TRANSFER) {
				if (phase == AWAY && (!left || pagesB - pages <= deniedOnly))
					throw new AssertionError("Missing tracking stop or denied B-only lookup");
				if (phase == RETURN && !returned || phase == REJOIN && !rejoined)
					throw new AssertionError("Missing A tracking start at " + phase);
				boolean aVisible = OBSERVERS ? phase != 6 && phase != AWAY : phase < 4;
				boolean bVisible = OBSERVERS ? phase != 2 : phase == LAST;
				if (aVisible && (pagesA <= baselineA || !(active(phase) ? digest.equals(allowed) : allowed == null)))
					throw new AssertionError("Wrong viewer lookup for A at " + phase);
				if (bVisible && pagesB <= baselineB) throw new AssertionError("Missing B lookup at " + phase);
			} else {
				boolean granted = active(phase);
				if (pages <= baseline || !(granted ? digest.equals(allowed) : allowed == null))
					throw new AssertionError("Missing or incorrect registry page at phase " + phase);
			}
		}
	}
}
