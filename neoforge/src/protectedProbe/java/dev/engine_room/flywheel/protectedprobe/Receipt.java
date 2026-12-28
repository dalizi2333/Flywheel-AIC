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

/** Process lifetime audit. Count decoded payloads before client filtering, and successful sendTo calls separately. */
public final class Receipt {
	private static final Counts EMPTY = new Counts(0, 0, 0, "none", true);
	private static final Map<String, Counts> sent = new HashMap<>();
	private static volatile Counts incoming = EMPTY;

	private Receipt() {}

	private record Counts(int models, int clears, long bytes, String digest, boolean valid) {
		Counts add(CustomPacketPayload payload) {
			if (payload instanceof SkinModelUpdate model) {
				byte[] encoded = model.asset().encoded();
				try {
					String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(encoded));
					return new Counts(models + 1, clears, bytes + encoded.length, hash,
							valid && expected(model.adapter().toString(), model.target().toString()));
				} catch (NoSuchAlgorithmException impossible) {
					throw new AssertionError(impossible);
				} finally {
					Arrays.fill(encoded, (byte) 0);
				}
			}
			var clear = (SkinUpdate) payload;
			return new Counts(models, clears + 1, bytes, digest, valid && clear.base() == null && clear.icon() == null
					&& expected(clear.adapter().toString(), clear.target().toString()));
		}

		private static boolean expected(String adapter, String target) {
			return adapter.equals("tacz:display") && target.equals("fwprobe:gear");
		}

		// Latch errors for the test thread even when a network handler would catch an exception.
		Counts checked() {
			if (!valid) throw new AssertionError("Expected only tacz:display fwprobe:gear models and clears");
			return this;
		}

		void assertEmpty(String role) {
			if (models != 0 || clears != 0) throw new AssertionError(role + " received " + models + " models and " + clears + " updates");
		}
	}

	public static synchronized void decoded(CustomPacketPayload payload) {
		incoming = incoming.add(payload);
	}

	public static int models() { return incoming.checked().models; }
	public static int clears() { return incoming.checked().clears; }
	public static long bytes() { return incoming.checked().bytes; }
	public static String digest() { return incoming.checked().digest; }
	public static void assertEmpty() { incoming.assertEmpty("Client"); }

	public static synchronized void sent(String name, CustomPacketPayload payload) {
		sent.put(name, sent.getOrDefault(name, EMPTY).add(payload));
	}

	private static synchronized Counts outgoing(String name) {
		return sent.getOrDefault(name, EMPTY).checked();
	}

	public static int sentModels(String name) { return outgoing(name).models; }
	public static int sentClears(String name) { return outgoing(name).clears; }
	public static long sentBytes(String name) { return outgoing(name).bytes; }
	public static String sentDigest(String name) { return outgoing(name).digest; }
	public static void assertNotSent(String name) { outgoing(name).assertEmpty(name); }
}
