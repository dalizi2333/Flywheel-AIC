package dev.engine_room.flywheel.testmodel;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Minimal block entity for the test model block; the visual does all the work.
 */
public class TestModelBlockEntity extends BlockEntity {
	public TestModelBlockEntity(BlockPos pos, BlockState state) {
		super(TestModelBlockEntities.TEST_BLOCK.get(), pos, state);
	}
}
