package dev.engine_room.flywheel.testmodel;

import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Block registrations for the test model mod.
 *
 * <p>{@code TEST_BLOCK} is a plain block used as the crumbling verification
 * carrier: breaking it triggers {@link TestModelBlockEntityVisual#collectCrumblingInstances}
 * so the crumbling overlay can be verified by eye. Its model is invisible so the
 * instanced gear is the only visible object.
 */
public final class TestModelBlocks {
	public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks("flywheel_testmodelmod");

	/** Plain block hosting a {@link TestModelBlockEntity}. */
	public static final DeferredBlock<TestModelBlock> TEST_BLOCK = BLOCKS.registerBlock("test_model_block",
			TestModelBlock::new, () -> BlockBehaviour.Properties.of()
					// 镂空齿轮模型：非完整形状（TestModelBlock.getShape）→ 天光穿透 + 相邻面不剔除（Create 齿轮同款机制）
					.sound(SoundType.WOOD)
					.strength(2.0F));

	/** Block item so the block can be placed in survival/creative. */
	public static final DeferredItem<BlockItem> TEST_BLOCK_ITEM = TestModelItems.ITEMS.registerSimpleBlockItem("test_model_block",
			TEST_BLOCK, () -> new Item.Properties());

	/**
	 * SOLID copper cogwheel carrier: same shape/block logic as {@link #TEST_BLOCK},
	 * but its visual uses the default opaque material so the crumbling overlay
	 * renders (matching Create's cogwheel). Breaking it verifies the crumbling
	 * path without the OIT material limitation.
	 */
	public static final DeferredBlock<TestModelBlock> TEST_SOLID_BLOCK = BLOCKS.registerBlock("test_solid_block",
			TestModelBlock::new, () -> BlockBehaviour.Properties.of()
					// 与 TEST_BLOCK 同款：镂空齿轮模型 → 非完整形状 → 天光穿透 + 相邻面不剔除
					.sound(SoundType.COPPER)
					.strength(2.0F));

	/** Block item for the SOLID copper cogwheel carrier. */
	public static final DeferredItem<BlockItem> TEST_SOLID_BLOCK_ITEM = TestModelItems.ITEMS.registerSimpleBlockItem("test_solid_block",
			TEST_SOLID_BLOCK, () -> new Item.Properties());

	/**
	 * 蓝色近不透明旋转方块载体（OIT 路径，alpha≈0.95）：与红色半透明方块并排时
	 * 验证 OIT 下不同透明度内容的遮挡/透叠。
	 */
	public static final DeferredBlock<TestModelBlock> TEST_BLUE_BLOCK = BLOCKS.registerBlock("test_blue_block",
			TestModelBlock::new, () -> BlockBehaviour.Properties.of()
					.sound(SoundType.METAL)
					.strength(2.0F));

	/** Block item for the blue near-opaque block carrier. */
	public static final DeferredItem<BlockItem> TEST_BLUE_BLOCK_ITEM = TestModelItems.ITEMS.registerSimpleBlockItem("test_blue_block",
			TEST_BLUE_BLOCK, () -> new Item.Properties());

	/**
	 * 红色半透明慢速旋转方块载体（OIT 路径，alpha=0.5）：18°/tick 慢速便于
	 * 目视观察交错透叠。
	 */
	public static final DeferredBlock<TestModelBlock> TEST_RED_BLOCK = BLOCKS.registerBlock("test_red_block",
			TestModelBlock::new, () -> BlockBehaviour.Properties.of()
					.sound(SoundType.METAL)
					.strength(2.0F));

	/** Block item for the red translucent block carrier. */
	public static final DeferredItem<BlockItem> TEST_RED_BLOCK_ITEM = TestModelItems.ITEMS.registerSimpleBlockItem("test_red_block",
			TEST_RED_BLOCK, () -> new Item.Properties());

	private TestModelBlocks() {
	}
}
