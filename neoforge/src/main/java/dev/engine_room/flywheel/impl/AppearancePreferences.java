package dev.engine_room.flywheel.impl;

import org.jetbrains.annotations.Nullable;

import dev.engine_room.flywheel.api.skin.SkinChoices;
import dev.engine_room.flywheel.api.skin.SkinChoices.Option;
import dev.engine_room.flywheel.api.skin.SkinRegistry.Target;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/** Server player preference only. Never put a digest, model, grant or a menu on a player or gun. */
final class AppearancePreferences {
	private static final String KEY = "flywheel_aic:preferences";

	private AppearancePreferences() {}

	static @Nullable Option get(ServerPlayer player, Identifier adapter, Identifier target) {
		var root = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).orElse(null);
		if (root == null) return null;
		var entries = root.getCompound(KEY).orElse(null);
		if (entries == null) return null;
		var saved = entries.getCompound(adapter + "|" + target).orElse(null);
		if (saved == null) return null;
		try {
			String label = saved.getStringOr("label", "");
			String scope = saved.getStringOr("scope", "");
			return new Option(adapter.toString(), new Target(player.getUUID(), target.toString()),
					SkinChoices.key(scope, label), label, saved.getLongOr("revision", 0));
		} catch (IllegalArgumentException stale) {
			return null;
		}
	}

	static void set(ServerPlayer player, Identifier adapter, Identifier target, Identifier content, @Nullable Option option) {
		var data = player.getPersistentData();
		var root = data.getCompoundOrEmpty(Player.PERSISTED_NBT_TAG);
		var entries = root.getCompoundOrEmpty(KEY);
		String id = adapter + "|" + target;
		if (option == null) {
			entries.remove(id);
			return;
		}
		var value = new net.minecraft.nbt.CompoundTag();
		String scope = option.key().equals(SkinChoices.key(target.toString(), option.label()))
				? target.toString() : content.toString();
		value.putString("scope", scope);
		value.putString("label", option.label());
		value.putLong("revision", option.revision());
		entries.put(id, value);
		root.put(KEY, entries);
		data.put(Player.PERSISTED_NBT_TAG, root);
	}
}
