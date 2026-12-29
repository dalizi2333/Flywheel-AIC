package dev.engine_room.flywheel.protectedprobe;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;

import dev.engine_room.flywheel.api.skin.SkinAvatarUpdate;
import dev.engine_room.flywheel.api.skin.SkinModelReference;
import dev.engine_room.flywheel.api.skin.SkinModelUpdate;
import dev.engine_room.flywheel.api.skin.SkinRemoteAvatarSwap;
import dev.engine_room.flywheel.api.skin.SkinRemoteAvatarUpdate;
import dev.engine_room.flywheel.api.skin.SkinUpdate;
import net.minecraft.network.VarLong;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Process lifetime audit. Count decoded payloads before client filtering, and successful sendTo calls separately. */
public final class Receipt {
	private static final Counts EMPTY = new Counts(0, 0, 0, 0, "none", true);
	private static final ThreadLocal<Integer> readStart = new ThreadLocal<>();
	private static long fullBytes, referenceBytes;
	private static volatile long avatarRevision;
	private static boolean missed;
	private static volatile String clientRole;

	static void observeAs(String role) {
		clientRole = role;
	}
	private static final Map<String, Ledger> sent = new HashMap<>();
	private static final Ledger incoming = new Ledger();
	private static final Ledger empty = new Ledger();

	private static final class Ledger {
		private final Map<Identifier, Counts> targets = new HashMap<>();
		private volatile Counts total = EMPTY;
		private int x, y, swaps;
		private long revision, previous, lastSwap;
		private String lastDigest, previousDigest;

		void add(CustomPacketPayload payload, String role) {
			var key = switch (payload) {
			case SkinAvatarUpdate avatar -> avatar.target();
			case SkinRemoteAvatarUpdate remote -> remote.target();
			case SkinModelUpdate model -> model.target();
			case SkinModelReference ref -> ref.target();
			default -> ((SkinUpdate) payload).target();
			};
			var before = targets.getOrDefault(key, EMPTY);
			var after = before.add(payload, role);
			if (Probe.HOT) {
				previous = revision;
				previousDigest = lastDigest;
				lastDigest = null;
				long version = 0;
				if (payload instanceof SkinRemoteAvatarUpdate remote) {
					version = remote.revision();
					lastDigest = remote.asset().digest();
					if (remote.asset().digest().equals(Probe.HASH_X)) x++;
					if (remote.asset().digest().equals(Probe.HASH_Y)) y++;
				} else if (payload instanceof SkinUpdate clear) version = clear.revision();
				if (version <= revision) after = after.invalid();
				revision = version;
			}
			targets.put(key, after);
			total = new Counts(total.models + after.models - before.models, total.references + after.references - before.references,
					total.clears + after.clears - before.clears,
					total.bytes + after.bytes - before.bytes, after.digest, total.valid && after.valid);
		}

		void swap(SkinRemoteAvatarSwap packet, String role) {
			var next = packet.next();
			if (!Probe.HOT || !Probe.A.equals(role) || previousDigest == null || previousDigest.equals(lastDigest)
					|| previous != packet.previousRevision() || revision != next.revision() || lastSwap >= revision
					|| !next.asset().digest().equals(lastDigest) || !SplitViews.TARGET.equals(next.target()))
				total = total.invalid();
			lastSwap = revision;
			swaps++;
		}

		Counts get(Identifier key) {
			total.checked();
			return targets.getOrDefault(key, EMPTY);
		}
	}

	private Receipt() {}

	private record Counts(int models, int references, int clears, long bytes, String digest, boolean valid) {
		Counts invalid() {
			return new Counts(models, references, clears, bytes, digest, false);
		}

		Counts add(CustomPacketPayload payload, String role) {
			if (payload instanceof SkinRemoteAvatarUpdate remote) {
				return new Counts(models + 1, references, clears, bytes + remote.asset().encodedSize(),
						remote.asset().digest(), valid && (Probe.REMOTE_PAIR || Probe.THREE) && remote.asset().isAvatar()
								&& expected(remote.adapter().toString(), remote.target())
								&& (Probe.HOT ? validHot(role, remote.asset().digest())
										: (Probe.SPLIT ? SplitViews.digest(role) : Probe.hash(remote.target())).equals(remote.asset().digest())));
			}
			if (payload instanceof SkinAvatarUpdate avatar) {
				return new Counts(models + 1, references, clears, bytes + avatar.asset().encodedSize(),
						avatar.asset().digest(), valid && Probe.AVATAR && !Probe.THREE && avatar.asset().isAvatar()
								&& expected(avatar.adapter().toString(), avatar.target()));
			}
			if (payload instanceof SkinModelReference ref) {
				return new Counts(models, references + 1, clears, bytes, ref.digest(), valid && (Probe.REUSE || Probe.SHARED)
						&& expected(ref.adapter().toString(), ref.target()) && Probe.hash(ref.target()).equals(ref.digest()));
			}
			if (payload instanceof SkinModelUpdate model) {
				byte[] encoded = model.asset().encoded();
				try {
					String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(encoded));
					return new Counts(models + 1, references, clears, bytes + encoded.length, hash,
							valid && !Probe.AVATAR && expected(model.adapter().toString(), model.target())
									&& (!Probe.BURST || model.revision() == 1)
									&& (!(Probe.CLUSTER || Probe.MANY || Probe.COMBINED) || Probe.hash(model.target()).equals(hash)));
				} catch (NoSuchAlgorithmException impossible) {
					throw new AssertionError(impossible);
				} finally {
					Arrays.fill(encoded, (byte) 0);
				}
			}
			var clear = (SkinUpdate) payload;
			return new Counts(models, references, clears + 1, bytes, digest, valid && clear.base() == null && clear.icon() == null
					&& (!Probe.BURST || clear.revision() == 2) && expected(clear.adapter().toString(), clear.target()));
		}

		private static boolean validHot(String role, String digest) {
			return Probe.A.equals(role) && (Probe.HASH_X.equals(digest) || Probe.HASH_Y.equals(digest))
					|| Probe.B.equals(role) && Probe.HASH_Y.equals(digest);
		}

		private static boolean expected(String adapter, Identifier target) {
			if (Probe.SPLIT || Probe.HOT) return adapter.equals("ysm:avatar") && SplitViews.TARGET.equals(target);
			if (Probe.SHARED) return adapter.equals("ysm:avatar") && SharedAvatars.KEYS.contains(target);
			if (Probe.AVATAR) return adapter.equals("ysm:avatar") && Probe.TARGET.equals(target);
			if (Probe.REMOTE_PAIR && adapter.equals("ysm:avatar")) return Combined.BODY.key().equals(target);
			if (Probe.MANY) return adapter.equals("tacz:display") && Probe.KEYS.contains(target);
			return adapter.equals("tacz:display") && (target.equals(Probe.TARGET) || Probe.TWO_GUNS && target.equals(Probe.OTHER));
		}

		// Latch errors for the test thread even when a network handler would catch an exception.
		Counts checked() {
			if (!valid) throw new AssertionError("Unexpected target, adapter or material");
			return this;
		}

		void assertEmpty(String role) {
			if (models != 0 || references != 0 || clears != 0)
				throw new AssertionError(role + " received " + models + " models, " + references + " refs, " + clears + " clears");
		}
	}

	public static boolean overfill() {
		return Probe.RETRY && models() == 1;
	}

	// The 25th reference is the only delivery in phase 7 before the NACK.
	public static boolean missOnce() {
		if (!Probe.REUSE || references() != 25 || missed) return false;
		return missed = true;
	}

	public static void beginRead(int index) {
		readStart.set(index);
	}

	public static synchronized void decoded(CustomPacketPayload payload, int end) {
		int size = end - readStart.get();
		readStart.remove();
		if (size <= 0) throw new AssertionError("Empty skin payload");
		if (payload instanceof SkinAvatarUpdate avatar) avatarRevision = avatar.revision();
		if (payload instanceof SkinRemoteAvatarUpdate remote) avatarRevision = remote.revision();
		if (payload instanceof SkinModelReference) referenceBytes += size;
		else fullBytes += size;
		incoming.add(payload, clientRole);
	}

	static synchronized String codecStats() {
		return "refs=" + references() + " fullCodecBytes=" + fullBytes + " refCodecBytes=" + referenceBytes + " miss=" + missed;
	}

	public static synchronized void decoded(CustomPacketPayload payload) {
		incoming.add(payload, clientRole);
	}

	// The nested update codec has already recorded the model and its wire bytes. Only the
	// previous-revision prefix belongs to the wrapper. sendTo, in contrast, is not nested.
	public static synchronized void decodedSwap(SkinRemoteAvatarSwap packet) {
		fullBytes += VarLong.getByteSize(packet.previousRevision());
		incoming.swap(packet, clientRole);
	}

	public static synchronized void sentSwap(String role, SkinRemoteAvatarSwap packet) {
		sent(role, packet.next());
		sent.get(role).swap(packet, role);
	}

	static synchronized int verifySwaps(String role, int phase, boolean server) {
		var ledger = server ? sent.getOrDefault(role, empty) : incoming;
		ledger.total.checked();
		int count = 0;
		if (Probe.A.equals(role)) {
			for (int step : new int[]{2, 3, 5, 6, 9, 11}) {
				if (step > phase) break;
				if (step == phase && ledger.lastSwap != ledger.revision)
					throw new AssertionError("Missing swap at revision " + ledger.revision);
				count++;
			}
		}
		if (ledger.swaps != count)
			throw new AssertionError("Wrong swap count " + ledger.swaps + " for " + role + " at phase " + phase);
		return count;
	}

	public static int models() { return incoming.total.checked().models; }
	static long avatarRevision() { return avatarRevision; }
	static synchronized HotSwap.Traffic hotTraffic(String viewer) {
		var ledger = viewer == null ? incoming : sent.getOrDefault(viewer, empty);
		var total = ledger.total.checked();
		if (total.references != 0 || total.models != ledger.x + ledger.y) throw new AssertionError("Unexpected hot swap traffic");
		return new HotSwap.Traffic(ledger.x, ledger.y, total.clears);
	}
	static int references() { return incoming.total.checked().references; }
	static boolean missed() { return missed; }
	public static int clears() { return incoming.total.checked().clears; }
	public static long bytes() { return incoming.total.checked().bytes; }
	public static String digest() { return incoming.total.checked().digest; }
	public static void assertEmpty() { incoming.total.assertEmpty("Client"); }

	static synchronized int models(Identifier key) { return incoming.get(key).models; }
	static synchronized int references(Identifier key) { return incoming.get(key).references; }
	static synchronized int clears(Identifier key) { return incoming.get(key).clears; }
	static synchronized long bytes(Identifier key) { return incoming.get(key).bytes; }
	static synchronized String digest(Identifier key) { return incoming.get(key).digest; }

	public static synchronized void sent(String name, CustomPacketPayload payload) {
		sent.computeIfAbsent(name, ignored -> new Ledger()).add(payload, name);
	}

	private static synchronized Counts outgoing(String name) {
		return sent.getOrDefault(name, empty).total.checked();
	}

	private static synchronized Counts outgoing(String name, Identifier key) {
		return sent.getOrDefault(name, empty).get(key);
	}

	static int sentModels(String name, Identifier key) { return outgoing(name, key).models; }
	static int sentReferences(String name, Identifier key) { return outgoing(name, key).references; }
	static int sentReferences(String name) { return outgoing(name).references; }
	static int sentClears(String name, Identifier key) { return outgoing(name, key).clears; }
	static long sentBytes(String name, Identifier key) { return outgoing(name, key).bytes; }
	static String sentDigest(String name, Identifier key) { return outgoing(name, key).digest; }
	public static int sentModels(String name) { return outgoing(name).models; }
	public static int sentClears(String name) { return outgoing(name).clears; }
	public static long sentBytes(String name) { return outgoing(name).bytes; }
	public static String sentDigest(String name) { return outgoing(name).digest; }
	public static void assertNotSent(String name) { outgoing(name).assertEmpty(name); }
}
