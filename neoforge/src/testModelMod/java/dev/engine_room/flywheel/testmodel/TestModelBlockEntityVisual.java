package dev.engine_room.flywheel.testmodel;

import java.util.function.Consumer;

import org.jetbrains.annotations.Nullable;

import dev.engine_room.flywheel.api.instance.Instance;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import dev.engine_room.flywheel.lib.instance.InstanceTypes;
import dev.engine_room.flywheel.lib.instance.TransformedInstance;
import dev.engine_room.flywheel.lib.material.Materials;
import dev.engine_room.flywheel.lib.model.Models;
import dev.engine_room.flywheel.lib.model.SingleMeshModel;
import dev.engine_room.flywheel.lib.visual.AbstractBlockEntityVisual;
import dev.engine_room.flywheel.lib.visual.SimpleDynamicVisual;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;

/**
 * Renders a spinning cogwheel on the test model block, using an
 * {@link dev.engine_room.flywheel.api.material.Transparency#ORDER_INDEPENDENT}
 * material so the OIT rendering path can be verified by eye.
 *
 * <p>Implements {@link #collectCrumblingInstances} so breaking the block also
 * exercises the crumbling overlay path.</p>
 */
public class TestModelBlockEntityVisual extends AbstractBlockEntityVisual<TestModelBlockEntity> implements SimpleDynamicVisual {
	private final TransformedInstance instance;

	public TestModelBlockEntityVisual(VisualizationContext ctx, TestModelBlockEntity blockEntity, float partialTick) {
		super(ctx, blockEntity, partialTick);

		// OIT material gear: wrap the cogwheel mesh in a model with the
		// ORDER_INDEPENDENT material (material is chosen per-model).
		var cogwheel = Models.partial(TestModelPartials.COGWHEEL);
		var mesh = cogwheel.meshes().get(0).mesh();
		var oitModel = new SingleMeshModel(mesh, Materials.TRANSLUCENT_BLOCK);

		instance = instancerProvider().instancer(InstanceTypes.TRANSFORMED, oitModel)
				.createInstance();
	}

	@Override
	public void beginFrame(Context ctx) {
		Level level = blockEntity.getLevel();
		if (level == null) {
			return;
		}

		float partialTick = ctx.partialTick();

		// Spin continuously so the animation is clearly visible.
		float angle = Mth.DEG_TO_RAD * ((level.getGameTime() + partialTick) * 60);

		instance.setIdentityTransform()
				// cogwheel 模型自身中心在 16 网格 (8,8,8)，translate 到角坐标即自动居中（与 BellVisual 一致，勿加 +0.5）
				.translate(getVisualPosition().getX(), getVisualPosition().getY(), getVisualPosition().getZ())
				.rotateYCentered(angle)
				.light(computePackedLight())
				.setChanged();
	}

	@Override
	public void updateLight(float partialTick) {
		instance.light(computePackedLight())
				.setChanged();
	}

	@Override
	public void collectCrumblingInstances(Consumer<@Nullable Instance> consumer) {
		consumer.accept(instance);
	}

	@Override
	public void _delete() {
		instance.delete();
	}
}
