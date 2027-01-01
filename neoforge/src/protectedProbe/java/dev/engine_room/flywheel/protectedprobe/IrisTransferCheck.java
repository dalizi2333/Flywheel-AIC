package dev.engine_room.flywheel.protectedprobe;

import java.util.Arrays;
import java.util.IdentityHashMap;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.logging.LogUtils;
import com.tacz.guns.client.renderer.item.ItemSkins;
import cn.sh1rocu.tacz.compat.meshloader.render.PolyMeshGpuRenderer.DrawEntry;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;

/** Measure the live handoff, including frames for which the server has not yet posted a barrier. */
final class IrisTransferCheck {
	private static final int HAND = 0, FLOOR = 1, PEER = 2;
	private final boolean first;
	private final ItemSkins.DisplayModel grant;
	private final long revision;
	private final int initialModels, initialClears;
	private final IdentityHashMap<GpuBuffer, Boolean> buffers = new IdentityHashMap<>();
	private final int[] ranges = new int[3], vertices = new int[3], samples = new int[3];
	private final int[] seen = new int[3];
	private final boolean[] indirect = new boolean[3];
	private int visible, frames, gaps, misses, occluded, overlap, fallback, collectors, previous = -1;
	private boolean armed;
	private int pending, blank;

	IrisTransferCheck(boolean first) {
		this.first = first;
		grant = ItemSkins.model(Probe.TARGET);
		revision = ItemSkins.revision(Probe.TARGET);
		if (first != (grant != null) || first != (revision > 0)) throw new AssertionError("Unexpected transfer grant");
		initialModels = Probe.HANDOFF ? Receipt.models(Probe.TARGET) : first ? 1 : 0;
		initialClears = Probe.HANDOFF ? Receipt.clears(Probe.TARGET) : 0;
		if (first && !Probe.HANDOFF) ShaderCheck.toggle(true);
	}

	void beginFrame() {
		Arrays.fill(indirect, false);
		Arrays.fill(ranges, 0);
		Arrays.fill(vertices, 0);
		Arrays.fill(samples, 0);
		visible = 0;
	}

	void upload(boolean world, GpuBuffer buffer) {
		if (!first || buffers.put(buffer, world) != null) throw new AssertionError("Invalid transfer upload");
	}

	private static int channel(DrawEntry entry) {
		if (entry.world() == null) return HAND;
		if (!Probe.TARGET.equals(entry.world().key())) throw new AssertionError("Other transfer key");
		return switch (entry.world().context()) {
			case GROUND -> FLOOR;
			case THIRD_PERSON_RIGHT_HAND -> PEER;
			default -> throw new AssertionError("Unexpected transfer view");
		};
	}

	void before(DrawEntry entry, int offset) {
		if (!Boolean.valueOf(entry.world() != null).equals(buffers.get(entry.bone().vertexBuffer))
				|| offset != vertices[channel(entry)]) throw new AssertionError("Discontinuous transfer ranges");
	}

	void after(DrawEntry entry, int passed) {
		int i = channel(entry);
		ranges[i]++;
		vertices[i] += entry.bone().indexCount / 6 * 4;
		samples[i] += passed;
	}

	void indirect(boolean ground, int count, int passed) {
		int i = ground ? FLOOR : PEER;
		if (!first || ranges[i] != 0 || count != GunCheck.MARE)
			throw new AssertionError("Unexpected or duplicate world submission");
		indirect[i] = true;
		ranges[i] = 1;
		vertices[i] = count;
		samples[i] = passed;
	}

	void collector() {
		if (armed) collectors++;
	}

	void pending() {
		if (!first) throw new AssertionError("B queued a protected pickup");
		pending++;
	}

	private static boolean marked(ItemStack item) {
		return !item.isEmpty() && Probe.TARGET.equals(ItemSkins.displayKey(item));
	}

	private int sources(Minecraft mc) {
		int mask = marked(mc.player.getMainHandItem()) ? 1 << HAND : 0;
		for (var entity : mc.level.entitiesForRendering())
			if (entity instanceof ItemEntity item && !item.isRemoved() && marked(item.getItem())) mask |= 1 << FLOOR;
		for (var player : mc.level.players())
			if (player != mc.player && !player.isRemoved() && marked(player.getMainHandItem())) mask |= 1 << PEER;
		return mask;
	}

	void observe(Minecraft mc, int hand, int ground, int remote, int handSamples, int groundSamples, int remoteSamples) {
		if (first) ShaderCheck.verify(true);
		if (ItemSkins.model(Probe.TARGET) != grant || ItemSkins.revision(Probe.TARGET) != revision
				|| Receipt.models(Probe.TARGET) != initialModels || Receipt.clears(Probe.TARGET) != initialClears)
			throw new AssertionError("Transfer changed the grant or received another packet");
		if (mc.level == null || mc.player == null) throw new AssertionError("Transfer lost its level");
		// During an equip animation the submitted stack may trail the selected slot.
		// Only the marked gun carries all three attachments. World callbacks already filter by exact key.
		int markedHand = PartCheck.markedHand() || hand == GunCheck.MARE ? hand : 0;
		if (!first) {
			if (hand > GunCheck.ORIGINAL || remote > GunCheck.ORIGINAL || ground > GunCheck.ORIGINAL)
				throw new AssertionError("B rendered a non-host gun");
			samples[HAND] = handSamples;
			samples[FLOOR] = groundSamples;
			samples[PEER] = remoteSamples;
		}
		int drawn = 0;
		for (int i = 0; i < 3; i++) {
			int count = i == HAND ? markedHand : i == FLOOR ? ground : remote;
			int expected = indirect[i] ? 1 : 3;
			if (first && (vertices[i] != 0 || ranges[i] != 0) && (count != GunCheck.MARE
					|| vertices[i] != count || ranges[i] != expected)) throw new AssertionError("Partial transfer mesh");
			if (count == 0) continue;
			drawn |= 1 << i;
			if (first && (count != GunCheck.MARE || ranges[i] != expected)) {
				if (armed) fallback++;
			} else if (samples[i] > 0) visible |= 1 << i;
		}
		int source = sources(mc);
		if (!armed) {
			int start = 1 << (first ? HAND : PEER);
			if (source != start || visible != start) return;
			armed = true;
		}
		frames++;
		if (visible == 0) blank++;
		if (source == 0) gaps++;
		if (drawn == 0 && source != 0) misses++;
		if (visible == 0 && drawn != 0) occluded++;
		if (Integer.bitCount(drawn) > 1) overlap++;
		for (int i = 0; i < 3; i++) if ((visible & 1 << i) != 0) seen[i]++;
		int state = source << 6 | drawn << 3 | visible;
		if (previous != state) {
			LogUtils.getLogger().info("IRIS_MOVE frame={} source={} drawn={} visible={} samples={}",
					frames, source, drawn, visible, Arrays.toString(samples));
			previous = state;
		}
	}

	private int expected(int phase) {
		return phase == 4 ? FLOOR : (phase == 3) == first ? HAND : PEER;
	}

	boolean matches(int phase) {
		return armed && visible == 1 << expected(phase);
	}

	int uploads() {
		return buffers.size();
	}

	void checkpoint(int phase, int stable) {
		if (first && !Probe.HANDOFF) ColorwheelCheck.check(phase, true);
		if (first && phase >= 4 && Probe.has("poly-shadows")) GunIndirect.checkShadow(phase);
		int view = expected(phase);
		LogUtils.getLogger().info("IRIS_MOVE_PASS phase={} view={} vertices={} stable={} samples={} uploads={}",
				phase, view, first ? GunCheck.MARE : GunCheck.ORIGINAL, stable, samples[view], buffers.size());
		if (phase != 5) return;
		LogUtils.getLogger().info("IRIS_TRANSFER frames={} fallback={} collector={} blank={} pending={} noSource={} missed={} occluded={} overlap={} seen={}",
				frames, fallback, collectors, blank, pending, gaps, misses, occluded, overlap, Arrays.toString(seen));
		if (fallback != 0 || collectors != 0 || first && blank != 0 || Arrays.stream(seen).min().orElseThrow() < 12)
			throw new AssertionError("Transfer fell back or was not visible in each context");
		if (first && !Probe.HANDOFF) ShaderCheck.toggle(false);
	}
}
