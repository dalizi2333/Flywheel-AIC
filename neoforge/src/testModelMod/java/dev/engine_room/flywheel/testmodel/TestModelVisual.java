package dev.engine_room.flywheel.testmodel;

import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import dev.engine_room.flywheel.lib.instance.InstanceTypes;
import dev.engine_room.flywheel.lib.instance.TransformedInstance;
import dev.engine_room.flywheel.lib.model.Models;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import dev.engine_room.flywheel.lib.visual.AbstractEntityVisual;
import dev.engine_room.flywheel.lib.visual.SimpleDynamicVisual;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.decoration.ArmorStand;

/**
 * Renders a spinning cogwheel on an {@link ArmorStand} so that Flywheel's
 * instanced rendering can be verified by eye in a dev run.
 */
public class TestModelVisual extends AbstractEntityVisual<ArmorStand> implements SimpleDynamicVisual {
	private final TransformedInstance instance;

	public TestModelVisual(VisualizationContext ctx, ArmorStand entity, float partialTick) {
		super(ctx, entity, partialTick);

		instance = instancerProvider().instancer(InstanceTypes.TRANSFORMED,
				Models.partial(PartialModel.of(TestModelIds.COGWHEEL)))
				.createInstance();
	}

	@Override
	public void beginFrame(Context ctx) {
		float partialTick = ctx.partialTick();

		// Spin continuously so the animation is clearly visible; the entity id
		// offsets the angle so each test entity rotates out of phase.
		float angle = Mth.DEG_TO_RAD * ((entity.tickCount + partialTick) * 60 + entity.getId() * 30);

		instance.setIdentityTransform()
				.translate(getVisualPosition(partialTick))
				.rotateYCentered(angle)
				.light(computePackedLight(partialTick))
				.setChanged();
	}

	@Override
	public void _delete() {
		instance.delete();
	}
}
