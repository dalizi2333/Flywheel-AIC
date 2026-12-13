package dev.engine_room.flywheel.testmodel;

import dev.engine_room.flywheel.lib.model.baked.PartialModel;

/**
 * Partial models used by the test model mod.
 *
 * <p>The models are registered eagerly (static initializer) so that they are
 * known to the model baker before it runs. On 1.21.1 partial models are
 * registered during resource reload; creating them at runtime (e.g. in a
 * visual constructor) would miss the registration window and bake to the
 * missing model.
 */
public final class TestModelPartials {
	public static final PartialModel COGWHEEL = PartialModel.of(TestModelIds.COGWHEEL);
	public static final PartialModel SHAFTLESS_COGWHEEL = PartialModel.of(TestModelIds.SHAFTLESS_COGWHEEL);
	public static final PartialModel COPPER_COGWHEEL = PartialModel.of(TestModelIds.COPPER_COGWHEEL);

	private TestModelPartials() {
	}

	/**
	 * Triggers the static initializer so the partial models are registered
	 * before the first resource reload. Call once at mod construction time.
	 */
	public static void init() {
	}
}
