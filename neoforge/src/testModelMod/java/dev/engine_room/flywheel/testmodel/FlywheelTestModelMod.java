package dev.engine_room.flywheel.testmodel;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.engine_room.flywheel.api.visualization.VisualizationManager;
import dev.engine_room.flywheel.lib.visualization.SimpleBlockEntityVisualizer;
import dev.engine_room.flywheel.lib.visualization.SimpleEntityVisualizer;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;

/**
 * Test mod that renders {@link ArmorStand}s with Flywheel instancing so that
 * rendering can be verified by eye in a dev client run. Use the test model
 * item to spawn a stand anywhere, in any dimension.
 *
 * <p>Render verification is opt-in via the system property
 * {@code flywheel.testmodelmod.render}. CI runs (which load this mod alongside
 * the test mod for the mixin audit) must not set it: the mod then does nothing.
 */
@Mod("flywheel_testmodelmod")
public class FlywheelTestModelMod {
	public static final String NAME = "Flywheel Test Model Mod";
	private static final Logger LOGGER = LoggerFactory.getLogger(NAME);

	private static final boolean RENDER_MODE = Boolean.getBoolean("flywheel.testmodelmod.render");

	private int tickCount;

	public FlywheelTestModelMod(IEventBus modEventBus) {
		LOGGER.info("Starting {} (render mode: {})", NAME, RENDER_MODE);

		TestModelItems.ITEMS.register(modEventBus);
		TestModelBlocks.BLOCKS.register(modEventBus);
		TestModelBlockEntities.BLOCK_ENTITIES.register(modEventBus);
		modEventBus.addListener((BuildCreativeModeTabContentsEvent e) -> {
			if (e.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
				e.accept(TestModelItems.TEST_MODEL.get());
				e.accept(TestModelBlocks.TEST_BLOCK_ITEM.get());
				e.accept(TestModelBlocks.TEST_SOLID_BLOCK_ITEM.get());
				e.accept(TestModelBlocks.TEST_BLUE_BLOCK_ITEM.get());
				e.accept(TestModelBlocks.TEST_RED_BLOCK_ITEM.get());
			}
		});

		if (!RENDER_MODE) {
			return;
		}

		// Register the partial models eagerly (see TestModelPartials): on 1.21.1
		// they are baked during resource reload, so they must exist before the
		// first reload, not at visual creation time.
		TestModelPartials.init();

		SimpleEntityVisualizer.builder(EntityType.ARMOR_STAND)
				.factory(TestModelVisual::new)
				.apply();

		// Block entity visuals: OIT iron cogwheel + SOLID copper cogwheel on the
		// two test blocks (see TestModelBlockEntityVisual). Registered on
		// FMLClientSetupEvent: DeferredHolder values are not bound during
		// mod construction (they bind on the RegisterEvent), so accessing
		// TestModelBlockEntities.TEST_BLOCK.get() in the constructor would throw.
		modEventBus.addListener((FMLClientSetupEvent e) -> {
			SimpleBlockEntityVisualizer.builder(TestModelBlockEntities.TEST_BLOCK.get())
					.factory(TestModelBlockEntityVisual::create)
					.apply();
			SimpleBlockEntityVisualizer.builder(TestModelBlockEntities.TEST_SOLID_BLOCK.get())
					.factory(TestModelBlockEntityVisual::createSolid)
					.apply();
			// 蓝/红透明度对照方块（OIT 路径）：createBlue = 近不透明快转，createRed = 半透明慢转
			SimpleBlockEntityVisualizer.builder(TestModelBlockEntities.TEST_BLUE_BLOCK.get())
					.factory(TestModelBlockEntityVisual::createBlue)
					.apply();
			SimpleBlockEntityVisualizer.builder(TestModelBlockEntities.TEST_RED_BLOCK.get())
					.factory(TestModelBlockEntityVisual::createRed)
					.apply();
		});

		NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> this.onClientTick());
	}

	private void onClientTick() {
		tickCount++;

		if (tickCount % 100 == 0) {
			// Minecraft.getInstance() may be null during mod construction, so
			// resolve it lazily on each diagnostic tick.
			Minecraft mc = Minecraft.getInstance();
			int visualCount = 0;
			if (mc != null && mc.level != null) {
				var manager = VisualizationManager.get(mc.level);
				visualCount = manager != null ? manager.entities()
						.visualCount() : -1;
			}
			LOGGER.info("[{}] tick={} fps={} visualCount={}", NAME, tickCount, mc.getFps(), visualCount);
		}
	}
}
