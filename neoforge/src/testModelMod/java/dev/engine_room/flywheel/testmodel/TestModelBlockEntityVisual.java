package dev.engine_room.flywheel.testmodel;

import java.util.function.Consumer;

import org.jetbrains.annotations.Nullable;

import dev.engine_room.flywheel.api.instance.Instance;
import dev.engine_room.flywheel.api.material.Material;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import dev.engine_room.flywheel.lib.instance.InstanceTypes;
import dev.engine_room.flywheel.lib.instance.TransformedInstance;
import dev.engine_room.flywheel.lib.material.Materials;
import dev.engine_room.flywheel.lib.model.Models;
import dev.engine_room.flywheel.lib.model.SingleMeshModel;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import dev.engine_room.flywheel.lib.visual.AbstractBlockEntityVisual;
import dev.engine_room.flywheel.lib.visual.SimpleDynamicVisual;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;

/**
 * Renders a spinning cogwheel on the test model block. Two factory variants:
 *
 * <ul>
 * <li>{@link #create}: iron cogwheel with an
 * {@link dev.engine_room.flywheel.api.material.Transparency#ORDER_INDEPENDENT}
 * (OIT) material so the OIT rendering path can be verified by eye. Note that
 * OIT materials do not render the crumbling overlay (the embedded crumbling
 * shader path hard-codes OitMode.OFF), so breaking this block shows no cracks.</li>
 * <li>{@link #createSolid}: copper cogwheel with the default opaque material, so
 * the crumbling overlay renders normally (matching Create's cogwheel). Breaking
 * this block is the crumbling verification carrier.</li>
 * </ul>
 */
public class TestModelBlockEntityVisual extends AbstractBlockEntityVisual<TestModelBlockEntity> implements SimpleDynamicVisual {
	private final TransformedInstance instance;

	/**
	 * OIT iron cogwheel visual (verify the OIT path; no crumbling cracks by design).
	 */
	public static TestModelBlockEntityVisual create(VisualizationContext ctx, TestModelBlockEntity blockEntity, float partialTick) {
		return new TestModelBlockEntityVisual(ctx, blockEntity, partialTick, TestModelPartials.COGWHEEL, Materials.TRANSLUCENT_BLOCK);
	}

	/**
	 * SOLID copper cogwheel visual (verify the crumbling path; cracks render).
	 */
	public static TestModelBlockEntityVisual createSolid(VisualizationContext ctx, TestModelBlockEntity blockEntity, float partialTick) {
		return new TestModelBlockEntityVisual(ctx, blockEntity, partialTick, TestModelPartials.COPPER_COGWHEEL, Materials.SOLID_BLOCK);
	}

	private TestModelBlockEntityVisual(VisualizationContext ctx, TestModelBlockEntity blockEntity, float partialTick, PartialModel model, Material material) {
		super(ctx, blockEntity, partialTick);

		// Wrap the cogwheel mesh in a model with the given material
		// (material is chosen per-model).
		var cogwheel = Models.partial(model);
		var mesh = cogwheel.meshes().get(0).mesh();
		var wrapped = new SingleMeshModel(mesh, material);

		instance = instancerProvider().instancer(InstanceTypes.TRANSFORMED, wrapped)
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
