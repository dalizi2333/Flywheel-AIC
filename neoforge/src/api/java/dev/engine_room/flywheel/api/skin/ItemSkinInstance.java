package dev.engine_room.flywheel.api.skin;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.concurrent.ConcurrentMap;

import org.jetbrains.annotations.Nullable;

import com.google.common.collect.MapMaker;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/**
 * Server-assigned, public item identity. The marker is copied with the stack, including on
 * drop and pickup. It neither conveys a grant nor contains a model, digest or owner.
 */
public final class ItemSkinInstance {
	private static final String MARKER = "flywheel:skin_instance";
	// Stack copies share immutable CustomData. Avoid copying all gun NBT on every hand/GUI pass.
	private static final ConcurrentMap<CustomData, Marker> PARSED = new MapMaker().weakKeys().makeMap();

	private record Marker(String adapter, String content, @Nullable Identifier target) {}

	private static final ConcurrentMap<Identifier, Function<ItemStack, @Nullable Identifier>> HOSTS = new ConcurrentHashMap<>();

	private static final Set<Identifier> DISPLAY_HOSTS = ConcurrentHashMap.newKeySet();

	private ItemSkinInstance() {}

	/** Also inspect tracked non-player hands, item frames and subclasses (e.g. sword stands). */
	public static void registerDisplayHost(Identifier adapter, Function<ItemStack, @Nullable Identifier> content) {
		registerHost(adapter, content);
		DISPLAY_HOSTS.add(adapter);
	}

	public static boolean displays(Identifier adapter) {
		return DISPLAY_HOSTS.contains(adapter);
	}

	/** Register once from the common mod entry point. Inspect the server stack, not a client item ID. */
	public static void registerHost(Identifier adapter, Function<ItemStack, @Nullable Identifier> content) {
		if (HOSTS.putIfAbsent(adapter, content) != null) throw new IllegalStateException("Duplicate item adapter " + adapter);
	}

	public static boolean hasHost(Identifier adapter) {
		return HOSTS.containsKey(adapter);
	}

	public static Set<Identifier> hosts() {
		return Set.copyOf(HOSTS.keySet());
	}

	public static @Nullable Identifier content(Identifier adapter, ItemStack stack) {
		var host = HOSTS.get(adapter);
		return host == null || stack.getCount() != 1 || stack.getMaxStackSize() != 1 ? null : host.apply(stack);
	}

	public static boolean marked(ItemStack stack) {
		var data = stack.get(DataComponents.CUSTOM_DATA);
		return data != null && data.contains(MARKER);
	}

	/** Database and wire target. Use a fresh UUID when minting a distinct physical item. */
	public static Identifier key(UUID instance) {
		return Identifier.fromNamespaceAndPath("flywheel", "instance/" + instance);
	}

	/** Call on the logical server before issuing a single, non-stackable item. */
	public static void mark(ItemStack stack, Identifier adapter, Identifier content, UUID instance) {
		if (stack.getCount() != 1 || stack.getMaxStackSize() != 1)
			throw new IllegalArgumentException("Expected one non-stackable item");
		var marker = new CompoundTag();
		marker.putString("adapter", adapter.toString());
		marker.putString("content", content.toString());
		marker.putString("id", instance.toString());
		CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.put(MARKER, marker));
	}

	/** Only an exact adapter and host match may select this item's binding. */
	public static @Nullable Identifier target(ItemStack stack, Identifier adapter, Identifier content) {
		if (stack.getCount() != 1) return null;
		var data = stack.get(DataComponents.CUSTOM_DATA);
		if (data == null || !data.contains(MARKER) || stack.getMaxStackSize() != 1) return null;
		var marker = PARSED.computeIfAbsent(data, ItemSkinInstance::parse);
		return marker.adapter.equals(adapter.toString()) && marker.content.equals(content.toString()) ? marker.target : null;
	}

	private static Marker parse(CustomData data) {
		var tag = data.copyTag().getCompoundOrEmpty(MARKER);
		var id = tag.getStringOr("id", "");
		Identifier target = null;
		if (id.length() == 36) {
			try {
				var uuid = UUID.fromString(id);
				if (uuid.toString().equals(id)) target = key(uuid);
			} catch (IllegalArgumentException ignored) {
				// Malformed custom data never creates a binding.
			}
		}
		return new Marker(tag.getStringOr("adapter", ""), tag.getStringOr("content", ""), target);
	}
}
