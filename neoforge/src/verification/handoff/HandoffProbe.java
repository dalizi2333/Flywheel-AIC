package dev.engine_room.flywheel.api.skin;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.sql.Array;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletionException;

import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;

/** Two isolated JVMs share only an ordinary saved item and its expected public UUID. */
public final class HandoffProbe {
	private static final Identifier ADAPTER = Identifier.parse("handoff:display");
	private static final Identifier CONTENT = Identifier.parse("minecraft:bow");
	private static final String MARKER = "flywheel:skin_instance";

	public static void main(String[] args) throws Exception {
		boolean source = switch (args[0]) {
			case "source" -> true;
			case "destination" -> false;
			default -> throw new IllegalArgumentException("Expected source or destination");
		};
		var instance = UUID.fromString(args[1]);
		var viewer = new UUID(0, source ? 1 : 2);
		var file = Path.of("item.nbt");
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		var lookup = VanillaRegistries.createLookup();
		BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(lookup).forEach(pending -> pending.apply());
		var ops = lookup.createSerializationContext(NbtOps.INSTANCE);
		ItemStack stack;
		if (source) {
			stack = new ItemStack(Items.BOW);
			stack.setDamageValue(17);
			CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putInt("host:serial", 42));
			var before = stack.copy();
			ItemSkinInstance.mark(stack, ADAPTER, CONTENT, instance);
			if (!ItemStack.matchesIgnoringComponents(before, stack, type -> type == DataComponents.CUSTOM_DATA))
				throw new AssertionError("Unexpected change outside CUSTOM_DATA");
			try (var output = new DataOutputStream(Files.newOutputStream(file, StandardOpenOption.CREATE_NEW))) {
				NbtIo.write((CompoundTag) ItemStack.CODEC.encodeStart(ops, stack).getOrThrow(), output);
			}
		} else {
			try (var input = new DataInputStream(Files.newInputStream(file))) {
				var saved = NbtIo.read(input, NbtAccounter.create(64 * 1024));
				if (input.read() != -1) throw new AssertionError("Unexpected trailing bytes");
				stack = ItemStack.CODEC.parse(ops, saved).getOrThrow();
			}
		}
		var target = ItemSkinInstance.target(stack, ADAPTER, CONTENT);
		if (!stack.is(Items.BOW) || stack.getDamageValue() != 17 || !ItemSkinInstance.key(instance).equals(target) ||
				!target.toString().equals("flywheel:instance/" + instance))
			throw new AssertionError("Lost item state or instance identity");
		var marker = new CompoundTag();
		marker.putString("adapter", ADAPTER.toString());
		marker.putString("content", CONTENT.toString());
		marker.putString("id", instance.toString());
		var expected = new CompoundTag();
		expected.putInt("host:serial", 42);
		expected.put(MARKER, marker);
		if (!expected.equals(stack.get(DataComponents.CUSTOM_DATA).copyTag()))
			throw new AssertionError("Expected only host state and the three public marker fields");

		checkLookup("handoff_" + args[0], viewer, target);
		if (!source) checkInvalidMarkers(stack);
		System.out.println("ITEM_HANDOFF_PASS realm=" + SkinDatabase.realm() + " viewer=" + viewer + " target=" + target);
	}

	private static void checkInvalidMarkers(ItemStack stack) {
		if (ItemSkinInstance.target(stack, Identifier.parse("other:display"), CONTENT) != null ||
				ItemSkinInstance.target(stack, ADAPTER, Identifier.parse("minecraft:crossbow")) != null)
			throw new AssertionError("Accepted unrelated adapter or host");
		stack.setCount(2);
		if (ItemSkinInstance.target(stack, ADAPTER, CONTENT) != null) throw new AssertionError("Accepted multiple items");
		stack.setCount(1);
		CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.getCompoundOrEmpty(MARKER).putString("id", "bad"));
		if (ItemSkinInstance.target(stack, ADAPTER, CONTENT) != null) throw new AssertionError("Accepted bad UUID");
		stack.remove(DataComponents.CUSTOM_DATA);
		if (ItemSkinInstance.target(stack, ADAPTER, CONTENT) != null) throw new AssertionError("Accepted missing marker");
	}

	// Capture the production lookup at the JDBC boundary. No driver, grants, rows or database emulator.
	private static void checkLookup(String realm, UUID viewer, Identifier target) throws Exception {
		var stop = new SQLException("Offline probe reached executeQuery");
		var bound = new Object[6];
		var statement = proxy(PreparedStatement.class, (_, method, args) -> switch (method.getName()) {
			case "setArray", "setString" -> {
				bound[(int) args[0] - 1] = args[1] instanceof Array array ? array.getArray() : args[1];
				yield null;
			}
			case "executeQuery" -> throw stop;
			case "close" -> null;
			default -> throw new AssertionError(method);
		});
		var recorder = proxy(Connection.class, (_, method, args) -> switch (method.getName()) {
			case "createArrayOf" -> proxy(Array.class, (_, _, _) -> args[1]);
			case "prepareStatement" -> statement;
			case "close" -> null;
			default -> throw new AssertionError(method);
		});
		try (var registry = SkinRegistry.postgres()) {
			var store = SkinRegistry.class.getDeclaredField("store");
			var connection = PostgresSkinStore.class.getDeclaredField("connection");
			store.setAccessible(true);
			connection.setAccessible(true);
			connection.set(store.get(registry), recorder);
			var key = new SkinRegistry.Target(viewer, target.toString());
			try {
				registry.resolveTargets(ADAPTER.toString(), Map.of(key, "")).join();
				throw new AssertionError("Lookup skipped");
			} catch (CompletionException failure) {
				if (failure.getCause() != stop) throw failure;
			}
		}
		Object[] expected = { new UUID[]{viewer}, new String[]{target.toString()}, new String[]{null},
				realm, ADAPTER.toString(), realm };
		if (!Arrays.deepEquals(expected, bound)) throw new AssertionError("Wrong query parameters " + Arrays.deepToString(bound));
	}

	private static <T> T proxy(Class<T> type, InvocationHandler handler) {
		return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{ type }, handler));
	}
}
