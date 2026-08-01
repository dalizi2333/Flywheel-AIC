package dev.engine_room.flywheel.backend.engine;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import dev.engine_room.flywheel.api.material.CardinalLightingMode;
import dev.engine_room.flywheel.api.material.DepthTest;
import dev.engine_room.flywheel.api.material.Material;
import dev.engine_room.flywheel.api.material.Transparency;
import dev.engine_room.flywheel.api.material.WriteMask;
import dev.engine_room.flywheel.lib.material.CutoutShaders;
import dev.engine_room.flywheel.lib.material.FogShaders;
import dev.engine_room.flywheel.lib.material.LightShaders;
import dev.engine_room.flywheel.lib.material.SimpleMaterial;

/**
 * {@link CommonCrumbling#applyCrumblingProperties} 覆盖规则测试：
 * 9 个 crumble 专用字段被强制覆盖，其余字段从 base material 原样保留。
 */
class TestCommonCrumbling {
	@Test
	void overridesCrumblingFields() {
		var built = crumbleFrom(new StubMaterial());

		Assertions.assertSame(FogShaders.NONE, built.fog());
		Assertions.assertSame(CutoutShaders.ONE_TENTH, built.cutout());
		Assertions.assertSame(LightShaders.SMOOTH_WHEN_EMBEDDED, built.light());
		Assertions.assertTrue(built.polygonOffset());
		Assertions.assertEquals(Transparency.CRUMBLING, built.transparency());
		Assertions.assertEquals(WriteMask.COLOR, built.writeMask());
		Assertions.assertFalse(built.useOverlay());
		Assertions.assertFalse(built.useLight());
		Assertions.assertEquals(CardinalLightingMode.OFF, built.cardinalLightingMode());
	}

	@Test
	void preservesBaseMaterialFields() {
		var base = new StubMaterial();
		base.blur = true;
		base.mipmap = true;
		base.backfaceCulling = true;
		base.depthTest = DepthTest.NEVER;

		var built = crumbleFrom(base);

		Assertions.assertSame(base.shaders(), built.shaders());
		Assertions.assertSame(base.texture(), built.texture());
		Assertions.assertTrue(built.blur());
		Assertions.assertTrue(built.mipmap());
		Assertions.assertTrue(built.backfaceCulling());
		Assertions.assertEquals(DepthTest.NEVER, built.depthTest());
		Assertions.assertTrue(built.ambientOcclusion());
	}

	private static Material crumbleFrom(Material base) {
		var builder = SimpleMaterial.builder();
		CommonCrumbling.applyCrumblingProperties(builder, base);
		return builder.build();
	}
}
