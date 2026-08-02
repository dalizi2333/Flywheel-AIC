package dev.engine_room.flywheel.testmodel;

import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Item registrations for the test model mod.
 */
public final class TestModelItems {
	public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("flywheel_testmodelmod");

	/** Spawns a test entity on right click. */
	public static final DeferredHolder<Item, TestModelItem> TEST_MODEL = ITEMS.register("test_model",
			() -> new TestModelItem(new Item.Properties()));

	private TestModelItems() {
	}
}
