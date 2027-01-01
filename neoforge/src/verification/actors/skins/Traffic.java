package dev.engine_room.flywheel.actorcheck;

import java.util.concurrent.atomic.AtomicInteger;

import dev.engine_room.flywheel.api.skin.SkinModelReference;
import dev.engine_room.flywheel.api.skin.SkinModelUpdate;
import dev.engine_room.flywheel.api.skin.SkinUpdate;
import net.minecraft.network.protocol.BundlePacket;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;

/** Observe decoded packets *before* any receiver, never store payloads. */
public final class Traffic {
	public static int computed, mixed, mixedShadows;
	public static int rigs, rigShadows, rigReleases, nodes, parts, layoutBytes;
	public static boolean mainLocal, shadowLocal;
	static final AtomicInteger models = new AtomicInteger(), references = new AtomicInteger(),
			bytes = new AtomicInteger(), removals = new AtomicInteger(), materials = new AtomicInteger();

	public static void accept(Packet<?> packet) {
		if (packet instanceof BundlePacket<?> bundle) bundle.subPackets().forEach(Traffic::accept);
		if (!(packet instanceof ClientboundCustomPayloadPacket message)) return;
		switch (message.payload()) {
		case SkinModelUpdate full -> {
			bytes.addAndGet(full.asset().encodedSize());
			if (full.asset().material() != null) materials.incrementAndGet();
			models.incrementAndGet();
		}
		case SkinModelReference reference -> references.incrementAndGet();
		case SkinUpdate clear -> {
			if (clear.base() == null) removals.incrementAndGet();
			else bytes.incrementAndGet();
		}
		default -> {}
		}
	}
}
