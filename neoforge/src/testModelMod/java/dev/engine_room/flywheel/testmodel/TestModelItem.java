package dev.engine_room.flywheel.testmodel;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Spawns a test {@link ArmorStand} at the position the player is looking at.
 * In render mode the stand is rendered with Flywheel instancing, so rendering
 * can be verified in any dimension.
 */
public class TestModelItem extends Item {
	public TestModelItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (!level.isClientSide()) {
			Vec3 look = player.getLookAngle();
			double x = player.getX() + look.x * 2;
			double y = player.getEyeY() - 0.5;
			double z = player.getZ() + look.z * 2;

			ArmorStand stand = new ArmorStand(level, x, y, z);
			stand.setNoGravity(true);
			level.addFreshEntity(stand);
		}
		return InteractionResult.SUCCESS_SERVER;
	}
}
