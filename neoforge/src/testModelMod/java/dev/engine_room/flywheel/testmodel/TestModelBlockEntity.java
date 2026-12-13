package dev.engine_room.flywheel.testmodel;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Minimal block entity for the test model blocks; the visual does all the work.
 */
public class TestModelBlockEntity extends BlockEntity {
	public TestModelBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
		super(type, pos, state);
	}

	/** Factory for the OIT iron cogwheel block. */
	public static TestModelBlockEntity createForOitBlock(BlockPos pos, BlockState state) {
		return new TestModelBlockEntity(TestModelBlockEntities.TEST_BLOCK.get(), pos, state);
	}

	/** Factory for the SOLID copper cogwheel block. */
	public static TestModelBlockEntity createForSolidBlock(BlockPos pos, BlockState state) {
		return new TestModelBlockEntity(TestModelBlockEntities.TEST_SOLID_BLOCK.get(), pos, state);
	}

	/** Factory for the blue near-opaque rotating block. */
	public static TestModelBlockEntity createForBlueBlock(BlockPos pos, BlockState state) {
		return new TestModelBlockEntity(TestModelBlockEntities.TEST_BLUE_BLOCK.get(), pos, state);
	}

	/** Factory for the red translucent slow-rotating block. */
	public static TestModelBlockEntity createForRedBlock(BlockPos pos, BlockState state) {
		return new TestModelBlockEntity(TestModelBlockEntities.TEST_RED_BLOCK.get(), pos, state);
	}
}
