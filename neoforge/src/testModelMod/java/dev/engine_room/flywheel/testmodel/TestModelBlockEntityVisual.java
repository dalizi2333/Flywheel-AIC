package dev.engine_room.flywheel.testmodel;

import java.util.function.Consumer;

import org.jetbrains.annotations.Nullable;

import dev.engine_room.flywheel.api.instance.Instance;
import dev.engine_room.flywheel.api.material.Material;
import dev.engine_room.flywheel.api.model.Model;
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
import net.minecraft.world.level.block.Blocks;

/**
 * Renders a spinning cogwheel on the test model block. Four factory variants:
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
 * <li>{@link #createBlue}: blue near-opaque spinning block (OIT path, alpha≈0.95)
 * — paired with the red one to verify OIT blending between different opacities.</li>
 * <li>{@link #createRed}: red translucent slow-spinning block (OIT path,
 * alpha=0.5, 18°/tick) — the slow speed makes the interleaving blend easy
 * to observe by eye.</li>
 * </ul>
 */
public class TestModelBlockEntityVisual extends AbstractBlockEntityVisual<TestModelBlockEntity> implements SimpleDynamicVisual {
	private static final boolean OIT_GLASS_PROBE = Boolean.getBoolean("flywheel.testmodelmod.oitGlassProbe");
	private final TransformedInstance instance;
	private final float speedPerTick;

	/**
	 * OIT iron cogwheel visual (verify the OIT path; no crumbling cracks by design).
	 */
	public static TestModelBlockEntityVisual create(VisualizationContext ctx, TestModelBlockEntity blockEntity, float partialTick) {
		return new TestModelBlockEntityVisual(ctx, blockEntity, partialTick, Models.partial(TestModelPartials.COGWHEEL), Materials.TRANSLUCENT_BLOCK, 0xFFFFFFFF, 60f);
	}

	/**
	 * SOLID copper cogwheel visual (verify the crumbling path; cracks render).
	 */
	public static TestModelBlockEntityVisual createSolid(VisualizationContext ctx, TestModelBlockEntity blockEntity, float partialTick) {
		return new TestModelBlockEntityVisual(ctx, blockEntity, partialTick, Models.partial(TestModelPartials.COPPER_COGWHEEL), Materials.SOLID_BLOCK, 0xFFFFFFFF, 60f);
	}

	/**
	 * 蓝色近不透明旋转方块（OIT 路径，alpha≈0.95）：方块模型比齿轮更易观察
	 * 透明度差异；与红色半透明方块并排时验证 OIT 的遮挡/透叠。
	 */
	public static TestModelBlockEntityVisual createBlue(VisualizationContext ctx, TestModelBlockEntity blockEntity, float partialTick) {
		var block = OIT_GLASS_PROBE ? Blocks.TINTED_GLASS : Blocks.BLUE_ICE;
		return new TestModelBlockEntityVisual(ctx, blockEntity, partialTick, Models.block(block.defaultBlockState()), Materials.TRANSLUCENT_BLOCK, 0xF23380FF, 60f);
	}

	/**
	 * 红色半透明慢速旋转方块（OIT 路径，alpha=0.5）：18°/tick（每秒一转）
	 * 便于目视观察交错透叠。
	 */
	public static TestModelBlockEntityVisual createRed(VisualizationContext ctx, TestModelBlockEntity blockEntity, float partialTick) {
		var block = OIT_GLASS_PROBE ? Blocks.TINTED_GLASS : Blocks.RED_WOOL;
		return new TestModelBlockEntityVisual(ctx, blockEntity, partialTick, Models.block(block.defaultBlockState()), Materials.TRANSLUCENT_BLOCK, 0x80FF3333, 18f);
	}

	private TestModelBlockEntityVisual(VisualizationContext ctx, TestModelBlockEntity blockEntity, float partialTick, Model model, Material material, int colorArgb, float speedPerTick) {
		super(ctx, blockEntity, partialTick);

		// Wrap the cogwheel mesh in a model with the given material
		// (material is chosen per-model).
		var mesh = model.meshes().get(0).mesh();
		var wrapped = new SingleMeshModel(mesh, material);

		instance = instancerProvider().instancer(InstanceTypes.TRANSFORMED, wrapped)
				.createInstance();
		instance.colorArgb(colorArgb);
		this.speedPerTick = speedPerTick;
	}

	@Override
	public void beginFrame(Context ctx) {
		Level level = blockEntity.getLevel();
		if (level == null) {
			return;
		}

		float partialTick = ctx.partialTick();

		// Spin continuously so the animation is clearly visible.
		float angle = Mth.DEG_TO_RAD * ((level.getGameTime() + partialTick) * speedPerTick);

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
