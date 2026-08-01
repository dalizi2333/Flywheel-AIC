package dev.engine_room.flywheel.backend.engine;

import java.util.function.Consumer;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import dev.engine_room.flywheel.api.material.CardinalLightingMode;
import dev.engine_room.flywheel.api.material.DepthTest;
import dev.engine_room.flywheel.api.material.Transparency;
import dev.engine_room.flywheel.api.material.WriteMask;

/**
 * {@link MaterialEncoder#packProperties} 位打包测试。
 * 期望值锚定与 "flywheel:flywheel/internal/packed_material.glsl" 对应的布局：
 * ambientOcclusion[17] | cardinalLightingMode[15..16] | useLight[14] | useOverlay[13] |
 * writeMask[11..12] | transparency[8..10] | depthTest[4..7] | polygonOffset[3] |
 * backfaceCulling[2] | mipmap[1] | blur[0]。
 *
 * <p>不测 packUberShader：未知 source 首调会触发 PipelineCompiler.deleteAll 全局副作用。
 */
class TestMaterialEncoder {
	/**
	 * 默认 StubMaterial 的打包值：depthTest=LESS(2)<<4 | useLight(1)<<14 |
	 * cardinalLightingMode=CHUNK(1)<<15 | ambientOcclusion(1)<<17。
	 */
	private static final int BASE = 0x2C020;

	@Test
	void defaultMaterialPacksToSnapshot() {
		Assertions.assertEquals(BASE, MaterialEncoder.packProperties(new StubMaterial()));
	}

	@Test
	void booleanFieldsFlipSingleBits() {
		assertPacking(0x2C021, m -> m.blur = true);
		assertPacking(0x2C022, m -> m.mipmap = true);
		assertPacking(0x2C024, m -> m.backfaceCulling = true);
		assertPacking(0x2C028, m -> m.polygonOffset = true);
		assertPacking(0x2E020, m -> m.useOverlay = true);
		assertPacking(0x28020, m -> m.useLight = false);
		assertPacking(0xC020, m -> m.ambientOcclusion = false);
	}

	@Test
	void enumFieldsOccupyDocumentedOffsets() {
		// depthTest[4..7]：BASE 中为 LESS(2)
		assertPacking(0x2C000, m -> m.depthTest = DepthTest.OFF);
		assertPacking(0x2C080, m -> m.depthTest = DepthTest.ALWAYS);
		// transparency[8..10]：BASE 中为 OPAQUE(0)
		assertPacking(0x2C520, m -> m.transparency = Transparency.TRANSLUCENT);
		assertPacking(0x2C620, m -> m.transparency = Transparency.ORDER_INDEPENDENT);
		// writeMask[11..12]：BASE 中为 COLOR_DEPTH(0)
		assertPacking(0x2C820, m -> m.writeMask = WriteMask.COLOR);
		assertPacking(0x2D020, m -> m.writeMask = WriteMask.DEPTH);
		// cardinalLightingMode[15..16]：BASE 中为 CHUNK(1)
		assertPacking(0x24020, m -> m.cardinalLightingMode = CardinalLightingMode.OFF);
		assertPacking(0x34020, m -> m.cardinalLightingMode = CardinalLightingMode.ENTITY);
	}

	@Test
	void everyFieldChangeChangesPackedValue() {
		// 与 TestMaterialRenderState 的字段敏感性互补：打包值必须对任一字段差异敏感
		assertPackedDiffers(m -> m.blur = true);
		assertPackedDiffers(m -> m.mipmap = true);
		assertPackedDiffers(m -> m.backfaceCulling = true);
		assertPackedDiffers(m -> m.polygonOffset = true);
		assertPackedDiffers(m -> m.depthTest = DepthTest.NEVER);
		assertPackedDiffers(m -> m.transparency = Transparency.ADDITIVE);
		assertPackedDiffers(m -> m.writeMask = WriteMask.COLOR);
		assertPackedDiffers(m -> m.useOverlay = true);
		assertPackedDiffers(m -> m.useLight = false);
		assertPackedDiffers(m -> m.cardinalLightingMode = CardinalLightingMode.ENTITY);
		assertPackedDiffers(m -> m.ambientOcclusion = false);
	}

	private static void assertPacking(int expected, Consumer<StubMaterial> mutate) {
		var m = new StubMaterial();
		mutate.accept(m);
		Assertions.assertEquals(expected, MaterialEncoder.packProperties(m));
	}

	private static void assertPackedDiffers(Consumer<StubMaterial> mutate) {
		var m = new StubMaterial();
		mutate.accept(m);
		Assertions.assertNotEquals(BASE, MaterialEncoder.packProperties(m));
	}
}
