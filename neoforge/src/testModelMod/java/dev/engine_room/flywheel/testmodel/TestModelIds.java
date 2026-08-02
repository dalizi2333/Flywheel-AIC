package dev.engine_room.flywheel.testmodel;

import net.minecraft.resources.ResourceLocation;

/**
 * Resource locations for the test model mod's assets.
 *
 * <p>This is the only file that differs between the 1.21.1 and 26.1.2
 * branches: 26.1.2 renamed {@link ResourceLocation} to {@code Identifier}.
 * When merging, change the import and the factory call in {@link #id(String)}.
 */
public final class TestModelIds {
	private TestModelIds() {
	}

	/** A cogwheel with a shaft, good for spotting rotation. */
	public static final ResourceLocation COGWHEEL = id("block/cogwheel");

	/** A cogwheel without a shaft. */
	public static final ResourceLocation SHAFTLESS_COGWHEEL = id("block/shaftless_cogwheel");

	public static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath("flywheel_testmodelmod", path);
	}
}
