package dev.engine_room.flywheel.protectedprobe;

import java.lang.foreign.Arena;
import java.lang.ref.WeakReference;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import com.mojang.blaze3d.platform.NativeImage;
import dev.engine_room.flywheel.api.skin.SkinAsset;
import net.minecraft.client.Minecraft;

/** Test-only rendezvous after CPU preparation, before the YSM future can complete. */
public final class BakeGate {
	private static final long TIMEOUT = TimeUnit.SECONDS.toNanos(120);
	private static final AtomicReference<AssertionError> FAILURE = new AtomicReference<>();
	private static volatile Attempt current;

	private static final class Attempt {
		final int phase;
		final String digest;
		final Attempt previous;
		final CountDownLatch resume = new CountDownLatch(1);
		volatile WeakReference<Object> result;
		volatile long since = System.nanoTime();
		volatile boolean closed, taken, uploaded;

		Attempt(int phase, String digest, Attempt previous) {
			this.phase = phase;
			this.digest = digest;
			this.previous = previous;
		}
	}

	static void arm(int phase, String digest) {
		check();
		var mc = Minecraft.getInstance();
		if (!Probe.HOT || !mc.isSameThread() || !Probe.A.equals(mc.getUser().getName()) || !HotSwap.held(phase)
				|| !HotSwap.digest(HotSwap.selected(Probe.A, phase)).equals(digest))
			throw new AssertionError("Invalid remote bake barrier " + phase);
		var last = current;
		if (last != null && last.phase == phase) return;
		if (last != null && (!last.closed || last.phase > phase))
			throw new AssertionError("Unfinished or repeated bake barrier " + phase);
		current = new Attempt(phase, digest, last);
	}

	static boolean blocked(int phase) {
		var gate = current;
		return gate != null && gate.phase == phase && gate.result != null && gate.resume.getCount() != 0;
	}

	static void release(int phase) {
		check();
		var gate = current;
		if (gate == null || gate.phase != phase || gate.result == null)
			throw new AssertionError("No prepared bake to release for phase " + phase);
		if (gate.resume.getCount() == 0) return;
		gate.since = System.nanoTime();
		gate.resume.countDown();
	}

	static boolean discarded(int phase) {
		for (var gate = current; gate != null; gate = gate.previous)
			if (gate.phase == phase) return gate.closed && !gate.taken && !gate.uploaded;
		return false;
	}

	static void abort() {
		var gate = current;
		if (gate != null) gate.resume.countDown();
	}

	static void check() {
		var gate = current;
		if (gate != null && !gate.closed && System.nanoTime() - gate.since > TIMEOUT)
			fail(gate, "Timed out waiting for the bake or its disposal");
		var error = FAILURE.get();
		if (error != null) throw error;
	}

	static String status() {
		var status = new StringBuilder("bakes");
		for (var gate = current; gate != null; gate = gate.previous) {
			String state = gate.closed ? "discarded" : gate.result == null ? "armed"
					: gate.resume.getCount() == 0 ? "released" : "blocked";
			status.append(' ').append(gate.phase).append('=').append(state)
					.append(",taken=").append(gate.taken).append(",uploaded=").append(gate.uploaded);
		}
		return status.toString();
	}

	/** The only wait in this probe. A future running inline on the client must fail, never stall it. */
	public static void prepared(SkinAsset asset, boolean arms, Object prepared) {
		var gate = current;
		if (gate == null || arms || gate.resume.getCount() == 0 || !gate.digest.equals(asset.digest())) return;
		if (!Thread.currentThread().isVirtual() || Minecraft.getInstance().isSameThread() || gate.result != null) {
			fail(gate, "Unexpected worker or duplicate preparation");
			return;
		}
		try {
			verifyBuffers(prepared, true);
			gate.since = System.nanoTime();
			gate.result = new WeakReference<>(prepared);
			if (!gate.resume.await(TIMEOUT, TimeUnit.NANOSECONDS)) fail(gate, "Timed out on the bake barrier");
		} catch (InterruptedException interrupted) {
			Thread.currentThread().interrupt();
			fail(gate, "Interrupted on the bake barrier");
		} catch (RuntimeException | AssertionError invalid) {
			fail(gate, "Expected a live CPU bake");
		}
	}

	private static void verifyBuffers(Object prepared, boolean live) {
		var image = (NativeImage) AvatarCheck.field(prepared, "image");
		var body = AvatarCheck.field(AvatarCheck.field(prepared, "geometry"), "body");
		var storage = (Arena) AvatarCheck.field(body, "storage");
		if ((image.getPointer() != 0) != live || storage.scope().isAlive() != live)
			throw new AssertionError("Unexpected native image or vertex arena lifetime");
	}

	// Keep old identities across reconnects without retaining any protected bytes or model resources.
	private static Attempt identify(Object prepared) {
		// The local vanilla selection returns null. A cleared WeakReference also refersTo(null).
		if (prepared == null) return null;
		for (var gate = current; gate != null; gate = gate.previous)
			if (gate.result != null && gate.result.refersTo(prepared)) return gate;
		return null;
	}

	public static void adopted(Object prepared, boolean uploaded) {
		var gate = identify(prepared);
		if (gate == null) return;
		if (uploaded) gate.uploaded = true;
		else gate.taken = true;
		fail(gate, "A superseded bake reached the render path");
	}

	public static void closed(Object prepared) {
		var gate = identify(prepared);
		if (gate == null) return;
		if (gate.closed || gate.resume.getCount() != 0 || gate.taken || gate.uploaded) {
			fail(gate, "Unexpected disposal of a superseded bake");
			return;
		}
		try {
			verifyBuffers(prepared, false);
			gate.closed = true;
		} catch (RuntimeException | AssertionError invalid) {
			fail(gate, "CPU bake retained native resources after close");
		}
	}

	private static void fail(Attempt gate, String reason) {
		FAILURE.compareAndSet(null, new AssertionError(reason + " at phase " + gate.phase));
		abort();
	}
}
