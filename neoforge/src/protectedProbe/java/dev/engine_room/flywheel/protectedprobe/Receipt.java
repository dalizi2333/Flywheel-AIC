package dev.engine_room.flywheel.protectedprobe;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;

import dev.engine_room.flywheel.api.skin.SkinModelUpdate;
import dev.engine_room.flywheel.api.skin.SkinUpdate;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Process lifetime audit. Count decoded payloads before client filtering, and successful sendTo calls separately. */
public final class Receipt {
	private static final Counts EMPTY = new Counts(0, 0, 0, "none", true);
	private static final Map<String, Ledger> sent = new HashMap<>();
	private static final Ledger incoming = new Ledger();
	private static final Ledger empty = new Ledger();

	private static final class Ledger {
		private final Map<Identifier, Counts> targets = new HashMap<>();
		private volatile Counts total = EMPTY;

		void add(CustomPacketPayload payload) {
			var key = payload instanceof SkinModelUpdate model ? model.target() : ((SkinUpdate) payload).target();
			var before = targets.getOrDefault(key, EMPTY);
			var after = before.add(payload);
			targets.put(key, after);
			total = new Counts(total.models + after.models - before.models, total.clears + after.clears - before.clears,
					total.bytes + after.bytes - before.bytes, after.digest, total.valid && after.valid);
		}

		Counts get(Identifier key) {
			total.checked();
			return targets.getOrDefault(key, EMPTY);
		}
	}

	private Receipt() {}

	private record Counts(int models, int clears, long bytes, String digest, boolean valid) {
		Counts add(CustomPacketPayload payload) {
			if (payload instanceof SkinModelUpdate model) {
				byte[] encoded = model.asset().encoded();
				try {
					String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(encoded));
					return new Counts(models + 1, clears, bytes + encoded.length, hash,
							valid && expected(model.adapter().toString(), model.target())
									&& (!Probe.BURST || model.revision() == 1)
									&& (!(Probe.CLUSTER || Probe.BURST) || Probe.hash(model.target()).equals(hash)));
				} catch (NoSuchAlgorithmException impossible) {
					throw new AssertionError(impossible);
				} finally {
					Arrays.fill(encoded, (byte) 0);
				}
			}
			var clear = (SkinUpdate) payload;
			return new Counts(models, clears + 1, bytes, digest, valid && clear.base() == null && clear.icon() == null
					&& (!Probe.BURST || clear.revision() == 2) && expected(clear.adapter().toString(), clear.target()));
		}

		private static boolean expected(String adapter, Identifier target) {
			if (Probe.BURST) return adapter.equals("tacz:display") && Probe.KEYS.contains(target);
			return adapter.equals("tacz:display") && (target.equals(Probe.TARGET) || Probe.CLUSTER && target.equals(Probe.OTHER));
		}

		// Latch errors for the test thread even when a network handler would catch an exception.
		Counts checked() {
			if (!valid) throw new AssertionError("Unexpected target, adapter or material");
			return this;
		}

		void assertEmpty(String role) {
			if (models != 0 || clears != 0) throw new AssertionError(role + " received " + models + " models and " + clears + " updates");
		}
	}

	public static boolean overfill() {
		return Probe.RETRY && models() == 1;
	}

	public static synchronized void decoded(CustomPacketPayload payload) {
		incoming.add(payload);
	}

	public static int models() { return incoming.total.checked().models; }
	public static int clears() { return incoming.total.checked().clears; }
	public static long bytes() { return incoming.total.checked().bytes; }
	public static String digest() { return incoming.total.checked().digest; }
	public static void assertEmpty() { incoming.total.assertEmpty("Client"); }

	static synchronized int models(Identifier key) { return incoming.get(key).models; }
	static synchronized int clears(Identifier key) { return incoming.get(key).clears; }
	static synchronized long bytes(Identifier key) { return incoming.get(key).bytes; }
	static synchronized String digest(Identifier key) { return incoming.get(key).digest; }

	public static synchronized void sent(String name, CustomPacketPayload payload) {
		sent.computeIfAbsent(name, ignored -> new Ledger()).add(payload);
	}

	private static synchronized Counts outgoing(String name) {
		return sent.getOrDefault(name, empty).total.checked();
	}

	private static synchronized Counts outgoing(String name, Identifier key) {
		return sent.getOrDefault(name, empty).get(key);
	}

	static int sentModels(String name, Identifier key) { return outgoing(name, key).models; }
	static int sentClears(String name, Identifier key) { return outgoing(name, key).clears; }
	static long sentBytes(String name, Identifier key) { return outgoing(name, key).bytes; }
	static String sentDigest(String name, Identifier key) { return outgoing(name, key).digest; }
	public static int sentModels(String name) { return outgoing(name).models; }
	public static int sentClears(String name) { return outgoing(name).clears; }
	public static long sentBytes(String name) { return outgoing(name).bytes; }
	public static String sentDigest(String name) { return outgoing(name).digest; }
	public static void assertNotSent(String name) { outgoing(name).assertEmpty(name); }
}
