package dev.engine_room.flywheel.testmodel;

import net.minecraft.resources.Identifier;

/**
 * Resource locations for the test model mod's assets.
 */
public final class TestModelIds {
	private TestModelIds() {
	}

	/** A cogwheel with a shaft, good for spotting rotation. */
	public static final Identifier COGWHEEL = id("block/cogwheel");

	/** A cogwheel without a shaft. */
	public static final Identifier SHAFTLESS_COGWHEEL = id("block/shaftless_cogwheel");

	/** A copper-textured cogwheel for the SOLID material visual (distinct from the iron OIT cogwheel). */
	public static final Identifier COPPER_COGWHEEL = id("block/copper_cogwheel");

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath("flywheel_testmodelmod", path);
	}
}
