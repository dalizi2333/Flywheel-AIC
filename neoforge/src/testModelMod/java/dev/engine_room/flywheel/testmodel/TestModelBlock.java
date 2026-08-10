package dev.engine_room.flywheel.testmodel;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Test block mimicking Create's cogwheel block shape handling: a non-full-block
 * shape so that (1) skylight propagates through the block (lightBlock = 0) and
 * (2) the occlusion shape is not a full cube, so adjacent faces (e.g. the
 * ground's top face under the hollow gear model) are not culled.
 *
 * <p>Implements {@link EntityBlock} so placing it creates the
 * {@link TestModelBlockEntity} that hosts the visual.</p>
 */
public class TestModelBlock extends Block implements EntityBlock {
	/** Axis column approximation of the cogwheel's shaft; non-full-block on purpose. */
	private static final VoxelShape SHAPE = Shapes.box(0.25, 0, 0.25, 0.75, 1, 0.75);

	public TestModelBlock(BlockBehaviour.Properties properties) {
		super(properties);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		// All test blocks share this class; pick the matching block entity type.
		if (this == TestModelBlocks.TEST_SOLID_BLOCK.get()) {
			return TestModelBlockEntity.createForSolidBlock(pos, state);
		} else if (this == TestModelBlocks.TEST_BLUE_BLOCK.get()) {
			return TestModelBlockEntity.createForBlueBlock(pos, state);
		} else if (this == TestModelBlocks.TEST_RED_BLOCK.get()) {
			return TestModelBlockEntity.createForRedBlock(pos, state);
		}

		return TestModelBlockEntity.createForOitBlock(pos, state);
	}

	@Override
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}
}
