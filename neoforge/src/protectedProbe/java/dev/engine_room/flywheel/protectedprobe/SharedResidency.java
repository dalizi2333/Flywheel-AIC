package dev.engine_room.flywheel.protectedprobe;

import java.util.Map;

import dev.engine_room.flywheel.api.skin.ClientSkins;
import dev.engine_room.flywheel.api.skin.SkinAsset;
import dev.engine_room.flywheel.api.skin.SkinAvatarUpdate;
import net.minecraft.resources.Identifier;

/** Inspect Flywheel's actual frame-boundary bindings and check complete residency at stable barriers. */
final class SharedResidency {
	// Inspect the binding published in RenderFrameEvent.Pre, not the network inbox or YSM's visible entry.
	static SkinAsset activeAvatar(Identifier target) {
		var active = (Map<?, ?>) field(field(null, "ACTIVE"), "active");
		if (active.size() != 1) throw new AssertionError("Expected a single published avatar");
		var entry = active.entrySet().iterator().next();
		if (!SkinAvatarUpdate.ADAPTER.equals(field(entry.getKey(), "adapter")) || !target.equals(field(entry.getKey(), "target"))
				|| !(field(entry.getValue(), "model") instanceof SkinAsset asset) || !asset.isAvatar())
			throw new AssertionError("Wrong published avatar for " + target);
		return asset;
	}

	static void verify(int count) {
		var cache = field(null, "ACTIVE");
		var grants = (Map<?, ?>) field(cache, "granted");
		var active = (Map<?, ?>) field(cache, "active");
		var models = (Map<?, ?>) field(cache, "models");
		long used = (long) field(cache, "used");
		if (active.size() != count || !active.equals(grants) || models.size() != (count == 0 ? 0 : 1)
				|| (count == 0 ? used != 0 : used <= 0))
			throw new AssertionError("Unexpected client residency: grants=" + grants.size() + " active=" + active.size()
					+ " models=" + models.size() + " bytes=" + used + " expected=" + count);
		if (count == 0) return;
		var model = models.values().iterator().next();
		if (active.values().stream().anyMatch(value -> value != model) || (int) field(model, "grants") != count
				|| (int) field(model, "references") != count)
			throw new AssertionError("Expected a single shared model with " + count + " live bindings");
	}

	private static Object field(Object owner, String name) {
		try {
			var member = (owner == null ? ClientSkins.class : owner.getClass()).getDeclaredField(name);
			if (!member.trySetAccessible()) throw new AssertionError("Cannot access " + name);
			return member.get(owner);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("Missing client residency field " + name, e);
		}
	}
}
