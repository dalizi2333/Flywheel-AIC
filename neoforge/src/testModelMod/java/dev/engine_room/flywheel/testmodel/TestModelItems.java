package dev.engine_room.flywheel.testmodel;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Item registrations for the test model mod.
 */
public final class TestModelItems {
	public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("flywheel_testmodelmod");

	/** Spawns a test entity on right click. */
	public static final DeferredItem<TestModelItem> TEST_MODEL = ITEMS.register("test_model",
			id -> new TestModelItem(new Item.Properties()
					.setId(ResourceKey.create(Registries.ITEM, id))));

	private TestModelItems() {
	}
}
