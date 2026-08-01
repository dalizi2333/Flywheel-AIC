package dev.engine_room.flywheel.backend.engine;

import dev.engine_room.flywheel.api.material.CardinalLightingMode;
import dev.engine_room.flywheel.api.material.CutoutShader;
import dev.engine_room.flywheel.api.material.DepthTest;
import dev.engine_room.flywheel.api.material.FogShader;
import dev.engine_room.flywheel.api.material.LightShader;
import dev.engine_room.flywheel.api.material.Material;
import dev.engine_room.flywheel.api.material.MaterialShaders;
import dev.engine_room.flywheel.api.material.Transparency;
import dev.engine_room.flywheel.api.material.WriteMask;
import net.minecraft.resources.Identifier;

/**
 * 可逐字段变异的 Material 实现，供引擎单元测试使用。
 *
 * <p>默认取值使 {@link MaterialRenderState#materialIsAllNonNull} 通过。
 * useOverlay/useLight/ambientOcclusion 不参与 {@link MaterialRenderState} 的比较与判等，
 * 但参与 {@link MaterialEncoder#packProperties} 位打包，同样以可变字段暴露。
 */
final class StubMaterial implements Material {
	static final Identifier VERTEX = Identifier.parse("flywheel_test:vertex");
	static final Identifier FRAGMENT = Identifier.parse("flywheel_test:fragment");
	static final Identifier FOG = Identifier.parse("flywheel_test:fog");
	static final Identifier CUTOUT = Identifier.parse("flywheel_test:cutout");
	static final Identifier LIGHT = Identifier.parse("flywheel_test:light");
	static final Identifier TEXTURE = Identifier.parse("flywheel_test:texture");

	MaterialShaders shaders = new StubMaterialShaders(VERTEX, FRAGMENT);
	FogShader fog = () -> FOG;
	CutoutShader cutout = () -> CUTOUT;
	LightShader light = () -> LIGHT;
	Identifier texture = TEXTURE;
	boolean blur = false;
	boolean mipmap = false;
	boolean backfaceCulling = false;
	boolean polygonOffset = false;
	DepthTest depthTest = DepthTest.LESS;
	Transparency transparency = Transparency.OPAQUE;
	WriteMask writeMask = WriteMask.COLOR_DEPTH;
	CardinalLightingMode cardinalLightingMode = CardinalLightingMode.CHUNK;
	boolean useOverlay = false;
	boolean useLight = true;
	boolean ambientOcclusion = true;

	StubMaterial() {
	}

	StubMaterial(StubMaterial o) {
		shaders = o.shaders;
		fog = o.fog;
		cutout = o.cutout;
		light = o.light;
		texture = o.texture;
		blur = o.blur;
		mipmap = o.mipmap;
		backfaceCulling = o.backfaceCulling;
		polygonOffset = o.polygonOffset;
		depthTest = o.depthTest;
		transparency = o.transparency;
		writeMask = o.writeMask;
		cardinalLightingMode = o.cardinalLightingMode;
		useOverlay = o.useOverlay;
		useLight = o.useLight;
		ambientOcclusion = o.ambientOcclusion;
	}

	@Override
	public MaterialShaders shaders() {
		return shaders;
	}

	@Override
	public FogShader fog() {
		return fog;
	}

	@Override
	public CutoutShader cutout() {
		return cutout;
	}

	@Override
	public LightShader light() {
		return light;
	}

	@Override
	public Identifier texture() {
		return texture;
	}

	@Override
	public boolean blur() {
		return blur;
	}

	@Override
	public boolean mipmap() {
		return mipmap;
	}

	@Override
	public boolean backfaceCulling() {
		return backfaceCulling;
	}

	@Override
	public boolean polygonOffset() {
		return polygonOffset;
	}

	@Override
	public DepthTest depthTest() {
		return depthTest;
	}

	@Override
	public Transparency transparency() {
		return transparency;
	}

	@Override
	public WriteMask writeMask() {
		return writeMask;
	}

	@Override
	public boolean useOverlay() {
		return useOverlay;
	}

	@Override
	public boolean useLight() {
		return useLight;
	}

	@Override
	public boolean ambientOcclusion() {
		return ambientOcclusion;
	}

	@Override
	public CardinalLightingMode cardinalLightingMode() {
		return cardinalLightingMode;
	}

	record StubMaterialShaders(Identifier vertexSource, Identifier fragmentSource) implements MaterialShaders {
	}
}
