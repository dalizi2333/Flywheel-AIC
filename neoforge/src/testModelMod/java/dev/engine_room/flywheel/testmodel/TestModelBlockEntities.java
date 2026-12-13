package dev.engine_room.flywheel.testmodel;

import java.util.Set;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Block entity registrations for the test model mod.
 */
public final class TestModelBlockEntities {
	public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, "flywheel_testmodelmod");

	/** Minimal block entity hosting the OIT iron cogwheel visual. */
	public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TestModelBlockEntity>> TEST_BLOCK = BLOCK_ENTITIES.register("test_model_block",
			id -> new BlockEntityType<>(TestModelBlockEntity::createForOitBlock, Set.of(TestModelBlocks.TEST_BLOCK.get())));

	/** Minimal block entity hosting the SOLID copper cogwheel visual. */
	public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TestModelBlockEntity>> TEST_SOLID_BLOCK = BLOCK_ENTITIES.register("test_solid_block",
			id -> new BlockEntityType<>(TestModelBlockEntity::createForSolidBlock, Set.of(TestModelBlocks.TEST_SOLID_BLOCK.get())));

	/** Block entity hosting the blue near-opaque rotating block visual. */
	public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TestModelBlockEntity>> TEST_BLUE_BLOCK = BLOCK_ENTITIES.register("test_blue_block",
			id -> new BlockEntityType<>(TestModelBlockEntity::createForBlueBlock, Set.of(TestModelBlocks.TEST_BLUE_BLOCK.get())));

	/** Block entity hosting the red translucent slow-rotating block visual. */
	public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TestModelBlockEntity>> TEST_RED_BLOCK = BLOCK_ENTITIES.register("test_red_block",
			id -> new BlockEntityType<>(TestModelBlockEntity::createForRedBlock, Set.of(TestModelBlocks.TEST_RED_BLOCK.get())));

	private TestModelBlockEntities() {
	}
}
