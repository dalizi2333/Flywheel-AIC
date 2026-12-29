package dev.engine_room.flywheel.protectedprobe;

import static dev.engine_room.flywheel.protectedprobe.Probe.*;

import java.io.IOException;
import java.io.OutputStream;
import java.security.DigestInputStream;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.concurrent.TimeUnit;

import com.mojang.logging.LogUtils;
import dev.engine_room.flywheel.api.database.LocalAssetDatabase;
import dev.engine_room.flywheel.api.skin.SkinRejection;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLLoadCompleteEvent;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Receipts are per JVM, including fresh logins with the same UUID. */
@Mod(value = "flywheel_protected_probe", dist = Dist.CLIENT)
public final class ProtectedClient {
	private boolean recorded;
	private String role;
	private int phase, frames, walkPhase;
	private long started, lastLog;
	private boolean acknowledged, finished, walking;
	private double homeZ;
	private IrisHandCheck irisHand;
	private RefitCheck refit;
	private boolean transferStarted;

	public ProtectedClient(IEventBus bus) {
		bus.addListener(FMLLoadCompleteEvent.class, event -> checkLibrary());
		NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingIn.class, event -> {
			if (!recorded) {
				ArmCheck.exercise();
				recordLocalProducts();
			}
			recorded = true;
		});
		if (net.neoforged.fml.ModList.get().isLoaded("colorwheel")) ColorwheelCheck.install();
		if (REFIT) AtlasCheck.install();
		if (WORKBENCH) WorkbenchCheck.install();
		if (ACTIONS) NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Pre.class, event -> ActionCheck.frame());
		if (AVATAR || REMOTE_PAIR) AvatarCheck.install();
		if (HOT) {
			new HotSwapClient();
			return;
		}
		if (!AVATAR && !MANY) GunCheck.install();
		if (CLUSTER) {
			new ClusterClient();
			return;
		}
		if (TRACKING) NeoForge.EVENT_BUS.addListener(ClientTickEvent.Pre.class, event -> walk(Minecraft.getInstance()));
		boolean measureSubmission = has("submission");
		if (measureSubmission) NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Pre.class, event -> SubmissionProbe.beginFrame());
		NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Post.class, event -> {
			if (finished) return;
			var mc = Minecraft.getInstance();
			try {
				if (measureSubmission && SubmissionProbe.endFrame()) return;
				if (REFIT) AtlasCheck.finishFrame();
				step(mc);
			} catch (Exception | AssertionError e) {
				finished = true;
				fail(role == null ? "client" : role, e);
				mc.stop();
			}
		});
	}

	// Record the empty owner's database before connecting. The runner rechecks the exact file
	// at each checkpoint and after shutdown, in addition to the content scans and JFR audit.
	private static void checkLibrary() {
		var file = LocalAssetDatabase.file(FMLPaths.GAMEDIR.get());
		if (!Files.isRegularFile(file)) throw new AssertionError("Missing client SQLite library");
		try {
			try (var db = LocalAssetDatabase.open(file); var sql = db.createStatement();
					var row = sql.executeQuery("""
							SELECT (SELECT count(*) FROM fw_asset) + (SELECT count(*) FROM fw_entitlement)
							     + (SELECT count(*) FROM fw_binding)
							""")) {
				if (!row.next() || row.getLong(1) != 0) throw new AssertionError("Preinstalled client data");
			}
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file));
			LogUtils.getLogger().info("PROTECTED_LIBRARY_EMPTY sha256={}", HexFormat.of().formatHex(digest));
		} catch (Exception failed) {
			throw new AssertionError("Cannot verify client library", failed);
		}
	}

	// The local resource reload has finished by login. Record once, including across server handoffs.
	private static void recordLocalProducts() {
		var directory = FMLPaths.GAMEDIR.get().resolve(".cache/flywheel-aic");
		int count = 0;
		try {
			if (Files.exists(directory)) {
				try (var paths = Files.list(directory)) {
					for (var file : paths.toList()) {
						var digest = MessageDigest.getInstance("SHA-256");
						try (var stream = new DigestInputStream(Files.newInputStream(file), digest)) {
							stream.transferTo(OutputStream.nullOutputStream());
						}
						LogUtils.getLogger().info("PROTECTED_PACK_BASE file={} sha256={}", file.getFileName(),
								HexFormat.of().formatHex(digest.digest()));
						count++;
					}
				}
			}
			LogUtils.getLogger().info("PROTECTED_PACK_BASE count={}", count);
		} catch (Exception failed) {
			throw new AssertionError("Cannot record public compilation cache", failed);
		}
	}

	// Exercise normal player movement packets and the server's actual view-distance boundary.
	private void walk(Minecraft mc) {
		if (!walking || mc.player == null) return;
		boolean outbound = phase == AWAY;
		double z = mc.player.getZ();
		walking = outbound ? z < homeZ + 96 : z > homeZ + 0.2;
		mc.player.setYRot(180);
		mc.player.setXRot(7);
		mc.options.keyDown.setDown(walking && outbound);
		mc.options.keyUp.setDown(walking && !outbound);
		if (!walking) LogUtils.getLogger().info("PROTECTED_WALK phase={} startZ={} endZ={}", phase, homeZ, z);
	}

	private int expectedModels() {
		if (SPLIT) return SplitViews.traffic(role, phase, false).models();
		if (SHARED) return SharedAvatars.traffic(phase).full();
		if (COMBINED) return Combined.GUN.models()[phase] + Combined.BODY.models()[phase];
		if (phase == REJOIN || (REUSE || MIXED) && phase == LAST) return 1;
		if (TRANSFER || BURST || AVATAR) return deliveries(phase);
		return phase == 0 || phase == REVOKED_LOGIN ? 0 : 1;
	}

	private int expectedClears() {
		if (SPLIT) return SplitViews.traffic(role, phase, false).clears();
		if (SHARED) return SharedAvatars.traffic(phase).clears();
		if (COMBINED) return Combined.GUN.clears()[phase] + Combined.BODY.clears()[phase];
		if (phase == REJOIN || (REUSE || MIXED) && phase == LAST) return 0;
		if (TRANSFER || BURST || AVATAR) return CLEARS[phase];
		return expectedModels() > 0 && !active(phase) ? 1 : 0;
	}

	private int expectedReferences() {
		if (SHARED) return SharedAvatars.traffic(phase).refs();
		return REUSE ? phase == LAST ? 1 : REFERENCES[phase] : 0;
	}

	private void step(Minecraft mc) throws IOException {
		if (role == null) {
			role = mc.getUser().getName();
			if (!A.equals(role) && !B.equals(role) && !(THREE && C.equals(role))) throw new AssertionError("Unknown client");
			if (THREE && B.equals(role) && has("detached" + B_OFFLINE)) phase = B_OFFLINE + 1;
			if (SPLIT) Receipt.observeAs(role);
			if (System.getenv("FW_PG_PASSWORD") != null || System.getenv("FW_PG_HOST") != null)
				throw new AssertionError("Client inherited database configuration");
			if (TRACKING && A.equals(role) && has("detached" + REJOIN)) phase = REJOIN;
			if (REUSE && A.equals(role) && has("detached" + LAST)) phase = LAST;
			if (!TRANSFER && A.equals(role)) phase = has("detached" + GRANTED_LOGIN) ? GRANTED_LOGIN :
					has("detached" + REVOKED_LOGIN) ? REVOKED_LOGIN : 0;
			if (MIXED && A.equals(role) && has("detached" + LAST)) phase = LAST;
		}
		boolean first = A.equals(role);
		boolean recipient = first || SPLIT && B.equals(role);
		// Include frames waiting for the other JVM and the directory scans between phases.
		if (transferStarted && GunCheck.transfer != null) GunCheck.observeTransfer(mc);
		if (!recipient) {
			Receipt.assertEmpty();
			if (!THREE && (AVATAR || COMBINED)) AvatarCheck.denied();
			if (MANY) BurstCheck.released();
			else if (!AVATAR) GunCheck.neverMounted();
		}
		if (acknowledged) {
			if (!has("next" + phase)) return;
			boolean restart = THREE ? B.equals(role) && phase + 1 == B_OFFLINE : first && restartAt(phase + 1);
			if (restart || phase == LAST) {
				// Keep the targets in view until all authorized observers have disconnected.
				if (THREE && restart && !has("leave" + phase)) return;
				if (SPLIT && !recipient && (!has(A + ".pass") || !has(B + ".pass"))) return;
				if ((SHARED || COMBINED) && !first && !restart && !has(A + ".pass")) return;
				// A hand mesh can be rebuilt during the disk scan. Capture the last live buffer.
				if (restart && phase + 1 == GRANTED_LOGIN && !GunCheck.matches(true, true)) return;
				if (recipient && (Receipt.models() != expectedModels() || Receipt.clears() != expectedClears()
						|| Receipt.references() != expectedReferences()))
					throw new AssertionError(role + " received a late packet before exit");
				if ((TRACKING || COMBINED) && first) GunCheck.requireLiveWorld();
				if (COMBINED && first && !AvatarCheck.remoteMatches(true, phase)) return;
				if (SPLIT) {
					if (recipient && !SplitAvatarCheck.matches(mc, role, phase)) return;
				} else if (SHARED) {
					if (first && !SharedAvatarCheck.matches(mc, role, phase)) return;
				} else if (AVATAR && !AvatarCheck.matches(mc, first)) return;
				finished = true;
				// Close the game connection before tearing down the level and exiting the JVM.
				mc.level.disconnect(ClientLevel.DEFAULT_QUIT_MESSAGE);
				mc.disconnectWithProgressScreen();
				if (THREE) {
					if (SPLIT) SplitAvatarCheck.released();
					else SharedAvatarCheck.released();
					SharedResidency.verify(0);
				} else if (AVATAR || COMBINED) AvatarCheck.released();
				if (MANY) BurstCheck.released();
				else if (!AVATAR) GunCheck.released();
				if (!recipient) Receipt.assertEmpty();
				LogUtils.getLogger().info("PROTECTED_RELEASE_PASS {} phase={} {}", role, phase, status());
				mark(role + (restart ? ".restart" + (phase + 1) : ".pass"));
				mc.stop();
				return;
			}
			phase++;
			frames = 0;
			acknowledged = false;
		}
		if (!AVATAR && !MANY && first && (phase == 0 || !TRANSFER && phase == REVOKED_LOGIN)) GunCheck.neverMounted();
		if (!has("phase" + phase)) return;
		if (WARDROBE && !WardrobeCheck.ready(mc, first, phase)) return;
		if (ACTIONS && !ActionCheck.ready(mc, first, phase)) return;
		if (TRACKING && !first && (phase == AWAY || phase == RETURN)) {
			if (walkPhase != phase) {
				if (mc.player == null || mc.screen != null) return;
				if (phase == AWAY) homeZ = mc.player.getZ();
				walkPhase = phase;
				walking = true;
			}
			if (walking) return;
		}
		boolean installed = SPLIT ? SplitViews.active(role, phase) : first && active(phase);
		boolean holding = !COMBINED && installed && (!TRANSFER || phase == 1 || phase == 3);
		int models = recipient ? expectedModels() : 0;
		int clears = recipient ? expectedClears() : 0;
		int refs = first ? expectedReferences() : 0;
		if (Receipt.models() > models || Receipt.clears() > clears || Receipt.references() > refs)
			throw new AssertionError("Unexpected payload at " + role + " phase " + phase);
		if (OPTICS && OpticCheck.running()) {
			OpticCheck.tick(mc);
			return;
		}
		if (irisHand != null && irisHand.running()) {
			irisHand.tick();
			return;
		}
		if (refit != null && !refit.done()) {
			refit.tick(mc);
			return;
		}
		// A menu can hide normal hand and world draws. Check those before opening and after closing.
		if (WORKBENCH && first && phase == 1 && WorkbenchCheck.running()) {
			WorkbenchCheck.tick(mc);
			return;
		}
		long now = System.nanoTime();
		if (Receipt.models() != models || Receipt.clears() != clears || Receipt.references() != refs ||
				!(SPLIT ? SplitAvatarCheck.matches(mc, role, phase) :
						SHARED ? SharedAvatarCheck.matches(mc, role, phase) :
						AVATAR ? AvatarCheck.matches(mc, installed) :
						MANY ? BurstCheck.matches(mc, first, phase) :
						GunCheck.transfer != null ? GunCheck.transferMatches(first, phase) && SlotCheck.matches(role, phase, TARGET) :
						GunCheck.matches(holding, installed)
						&& (!TRANSFER || SlotCheck.matches(role, phase, TARGET))
						&& (!OBSERVERS || GunCheck.worldMatches(first, phase, installed))
						&& (!COMBINED || AvatarCheck.remoteMatches(first, phase)))) {
			frames = 0;
			if (now - lastLog > TimeUnit.SECONDS.toNanos(5)) {
				lastLog = now;
				LogUtils.getLogger().info("PROTECTED_WAIT {} phase={} models={} clears={} {} screen={}",
						role, phase, Receipt.models(), Receipt.clears(), status(), mc.screen);
			}
			return;
		}
		if (WORKBENCH && first && phase == 1 && !WorkbenchCheck.matches(mc)) {
			frames = 0;
			return;
		}
		// Hold the marked gun until both pipelines have drawn the very same grant.
		if (SHADERS && PARTS && OBSERVERS && !COMBINED && first && phase == 1 && irisHand == null) {
			irisHand = new IrisHandCheck();
			frames = 0;
			return;
		}
		if (SHADERS && PARTS && OBSERVERS && !COMBINED && phase == 3 && !transferStarted) {
			GunCheck.transfer = new IrisTransferCheck(first);
			transferStarted = true;
			frames = 0;
			return;
		}
		if (frames++ == 0) {
			started = now;
			// Only A receives revisions 2 (rejected) and 3 (installed). Neither of these receipts may trigger another grant.
			if (RETRY && phase == 5) {
				long revision = first ? 2 : 3;
				mc.getConnection().send(new SkinRejection(Identifier.parse("tacz:display"), TARGET, revision));
				LogUtils.getLogger().info("RETRY_PROBE {} sent negative receipt revision={}", role, revision);
			}
		}
		// Hold stable frames long enough for the server to check a fresh registry page.
		if (frames < 12 || now - started < TimeUnit.SECONDS.toNanos(RETRY && phase == 5 ? 6 : 2)) return;
		if (COMBINED && first && phase == 1 && has("submission") && !SubmissionProbe.await()) return;
		if (REFIT && phase == 5 && refit == null) {
			refit = new RefitCheck(first);
			frames = 0;
			return;
		}
		if (OPTICS && first && (phase == 5 || !SHADERS && phase == 1) && OpticCheck.start(mc, phase == 1)) {
			frames = 0;
			return;
		}
		if (SELECTOR && first && phase == 1 && !SelectorCheck.awaitRevoke(mc)) return;
		if (!AVATAR && !MANY && !installed) GunCheck.released();
		if (SPLIT) SharedResidency.verify(installed ? 1 : 0);
		if (SHARED) {
			if (first) SharedAvatars.checkTargets(phase, false);
			SharedResidency.verify(first ? Integer.bitCount(SharedAvatars.mask(phase)) : 0);
		}
		if (COMBINED && first) {
			if (WORKBENCH && phase == 2) WorkbenchMeshCheck.revoked();
			Combined.GUN.received(phase);
			Combined.BODY.received(phase);
		}
		if (PARTS) PartCheck.report(role, phase);
		if (transferStarted && GunCheck.transfer != null) {
			GunCheck.transfer.checkpoint(phase, frames);
			if (phase == 5) GunCheck.transfer = null;
		}
		LogUtils.getLogger().info("PROTECTED_PHASE {} phase={} models={} bytes={} clears={} {}",
				role, phase, models, Receipt.bytes(), clears, status());
		Files.writeString(DIR.resolve(role + ".receipt" + phase), COMBINED ?
				Combined.GUN.receipt() + " " + Combined.BODY.receipt() :
				Receipt.bytes() + " " + Receipt.digest() + (SPLIT ? " " + clears : SHARED ? " " + refs + " " + clears : REUSE ? " " + Receipt.references() : ""));
		mark(role + ".ack" + phase);
		acknowledged = true;
	}

	private String status() {
		if (SPLIT) return SplitAvatarCheck.status() + " " + Receipt.codecStats();
		if (SHARED) return SharedAvatarCheck.status() + " " + Receipt.codecStats();
		if (COMBINED) return AvatarCheck.status() + " " + GunCheck.status();
		return AVATAR ? AvatarCheck.status() : MANY ? BurstCheck.status() : GunCheck.status();
	}
}
