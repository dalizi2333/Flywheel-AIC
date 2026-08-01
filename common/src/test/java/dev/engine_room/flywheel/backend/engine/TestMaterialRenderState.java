package dev.engine_room.flywheel.backend.engine;

import java.util.function.Consumer;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import dev.engine_room.flywheel.api.material.DepthTest;
import dev.engine_room.flywheel.api.material.Transparency;
import dev.engine_room.flywheel.api.material.WriteMask;
import net.minecraft.resources.Identifier;

/**
 * {@link MaterialRenderState} 三个纯静态方法的聚焦测试：判等、非空校验、排序。
 * GL 状态路径（setup/reset）不在单测范围内，由 runTestCompat/runClient 覆盖。
 */
class TestMaterialRenderState {
	@Test
	void equalsReflexive() {
		var a = new StubMaterial();
		Assertions.assertTrue(MaterialRenderState.materialEquals(a, a));
	}

	@Test
	void equalsOnIdenticalMaterials() {
		var a = new StubMaterial();
		var b = new StubMaterial(a);
		Assertions.assertTrue(MaterialRenderState.materialEquals(a, b));
		Assertions.assertTrue(MaterialRenderState.materialEquals(b, a));
	}

	@Test
	void equalsFieldSensitivity() {
		assertUnequalWhen(m -> m.blur = true);
		assertUnequalWhen(m -> m.mipmap = true);
		assertUnequalWhen(m -> m.backfaceCulling = true);
		assertUnequalWhen(m -> m.polygonOffset = true);
		assertUnequalWhen(m -> m.depthTest = DepthTest.ALWAYS);
		assertUnequalWhen(m -> m.transparency = Transparency.TRANSLUCENT);
		assertUnequalWhen(m -> m.writeMask = WriteMask.DEPTH);
		assertUnequalWhen(m -> m.light = () -> id("flywheel_test:light2"));
		assertUnequalWhen(m -> m.texture = id("flywheel_test:texture2"));
		assertUnequalWhen(m -> m.cutout = () -> id("flywheel_test:cutout2"));
		assertUnequalWhen(m -> m.shaders = new StubMaterial.StubMaterialShaders(StubMaterial.VERTEX, id("flywheel_test:fragment2")));
		assertUnequalWhen(m -> m.shaders = new StubMaterial.StubMaterialShaders(id("flywheel_test:vertex2"), StubMaterial.FRAGMENT));
	}

	@Test
	void isAllNonNullRejectsNullMaterial() {
		Assertions.assertFalse(MaterialRenderState.materialIsAllNonNull(null));
	}

	@Test
	void isAllNonNullAcceptsCompleteMaterial() {
		Assertions.assertTrue(MaterialRenderState.materialIsAllNonNull(new StubMaterial()));
	}

	@Test
	void isAllNonNullFieldSensitivity() {
		assertInvalidWhen(m -> m.shaders = null);
		assertInvalidWhen(m -> m.shaders = new StubMaterial.StubMaterialShaders(StubMaterial.VERTEX, null));
		assertInvalidWhen(m -> m.shaders = new StubMaterial.StubMaterialShaders(null, StubMaterial.FRAGMENT));
		assertInvalidWhen(m -> m.fog = null);
		assertInvalidWhen(m -> m.fog = () -> null);
		assertInvalidWhen(m -> m.cutout = null);
		assertInvalidWhen(m -> m.cutout = () -> null);
		assertInvalidWhen(m -> m.light = null);
		assertInvalidWhen(m -> m.light = () -> null);
		assertInvalidWhen(m -> m.texture = null);
		assertInvalidWhen(m -> m.depthTest = null);
		assertInvalidWhen(m -> m.transparency = null);
		assertInvalidWhen(m -> m.writeMask = null);
		assertInvalidWhen(m -> m.cardinalLightingMode = null);
	}

	@Test
	void compareEqualMaterialsIsZero() {
		var a = new StubMaterial();
		Assertions.assertEquals(0, MaterialRenderState.compare(a, a));
		Assertions.assertEquals(0, MaterialRenderState.compare(a, new StubMaterial(a)));
	}

	/**
	 * 排序字段优先级：高优先级字段的差异必须压过低优先级字段的差异。
	 * 每组变异让 rhs 在高优先级字段"更大"、lhs 在低优先级字段"更大"，结果必须由高优先级字段决定。
	 */
	@Test
	void compareFieldPriority() {
		// transparency > light.source
		assertPriorityWins(
				rhs -> rhs.transparency = Transparency.TRANSLUCENT,
				lhs -> lhs.light = () -> id("flywheel_test:zzz"));
		// light.source > cutout.source
		assertPriorityWins(
				rhs -> rhs.light = () -> id("flywheel_test:zzz"),
				lhs -> lhs.cutout = () -> id("flywheel_test:zzz"));
		// cutout.source > shaders.fragmentSource
		assertPriorityWins(
				rhs -> rhs.cutout = () -> id("flywheel_test:zzz"),
				lhs -> lhs.shaders = new StubMaterial.StubMaterialShaders(StubMaterial.VERTEX, id("flywheel_test:zzz")));
		// shaders.fragmentSource > shaders.vertexSource
		assertPriorityWins(
				rhs -> rhs.shaders = new StubMaterial.StubMaterialShaders(StubMaterial.VERTEX, id("flywheel_test:zzz")),
				lhs -> lhs.shaders = new StubMaterial.StubMaterialShaders(id("flywheel_test:zzz"), StubMaterial.FRAGMENT));
		// shaders.vertexSource > texture
		assertPriorityWins(
				rhs -> rhs.shaders = new StubMaterial.StubMaterialShaders(id("flywheel_test:zzz"), StubMaterial.FRAGMENT),
				lhs -> lhs.texture = id("flywheel_test:zzz"));
		// texture > blur
		assertPriorityWins(
				rhs -> rhs.texture = id("flywheel_test:zzz"),
				lhs -> lhs.blur = true);
		// blur > mipmap
		assertPriorityWins(
				rhs -> rhs.blur = true,
				lhs -> lhs.mipmap = true);
		// mipmap > backfaceCulling
		assertPriorityWins(
				rhs -> rhs.mipmap = true,
				lhs -> lhs.backfaceCulling = true);
		// backfaceCulling > polygonOffset
		assertPriorityWins(
				rhs -> rhs.backfaceCulling = true,
				lhs -> lhs.polygonOffset = true);
		// polygonOffset > depthTest
		assertPriorityWins(
				rhs -> rhs.polygonOffset = true,
				lhs -> lhs.depthTest = DepthTest.ALWAYS);
		// depthTest > writeMask
		assertPriorityWins(
				rhs -> rhs.depthTest = DepthTest.ALWAYS,
				lhs -> lhs.writeMask = WriteMask.DEPTH);
	}

	private static void assertUnequalWhen(Consumer<StubMaterial> mutate) {
		var a = new StubMaterial();
		var b = new StubMaterial(a);
		mutate.accept(b);
		Assertions.assertFalse(MaterialRenderState.materialEquals(a, b));
		Assertions.assertFalse(MaterialRenderState.materialEquals(b, a));
		// compare 与 materialEquals 覆盖同一字段集，任一字段差异都必须反映到排序
		Assertions.assertNotEquals(0, MaterialRenderState.compare(a, b));
	}

	private static void assertInvalidWhen(Consumer<StubMaterial> mutate) {
		var m = new StubMaterial();
		mutate.accept(m);
		Assertions.assertFalse(MaterialRenderState.materialIsAllNonNull(m));
	}

	private static void assertPriorityWins(Consumer<StubMaterial> increaseRhsInHighField, Consumer<StubMaterial> increaseLhsInLowField) {
		var lhs = new StubMaterial();
		var rhs = new StubMaterial();
		increaseRhsInHighField.accept(rhs);
		increaseLhsInLowField.accept(lhs);
		Assertions.assertTrue(MaterialRenderState.compare(lhs, rhs) < 0, "高优先级字段未决定排序结果");
		Assertions.assertTrue(MaterialRenderState.compare(rhs, lhs) > 0, "高优先级字段未决定排序结果（反向）");
	}

	private static Identifier id(String id) {
		return Identifier.parse(id);
	}
}
