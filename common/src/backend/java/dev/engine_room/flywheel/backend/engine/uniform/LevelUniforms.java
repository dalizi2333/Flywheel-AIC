package dev.engine_room.flywheel.backend.engine.uniform;

import org.joml.Vector3f;

import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.buffers.Std140SizeCalculator;

import dev.engine_room.flywheel.api.backend.RenderContext;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.ARGB;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.phys.Vec3;

public final class LevelUniforms extends UniformWriter {
	private static final int SIZE = new Std140SizeCalculator()
			.putVec4()
			.putVec4()
			.putVec3()
			.putVec3()
			.putInt()
			.putFloat()
			.putInt()
			.putFloat()
			.putFloat()
			.putInt()
			.putInt()
			.putFloat()
			.putInt()
			.putFloat()
			.putFloat()
			.putInt()
			.putInt()
			.get();
	static final UniformBuffer BUFFER = new UniformBuffer(Uniforms.LEVEL_INDEX, SIZE);

	// 26.1.2: Lighting.setupLevelDiffuseLighting 已删，光源方向从 MC Lighting 常量复制（值同 1.21.1）
	private static final Vector3f DIFFUSE_LIGHT_0 = new Vector3f(0.2F, 1.0F, -0.7F).normalize();
	private static final Vector3f DIFFUSE_LIGHT_1 = new Vector3f(-0.2F, 1.0F, 0.7F).normalize();
	private static final Vector3f NETHER_DIFFUSE_LIGHT_0 = new Vector3f(0.2F, 1.0F, -0.7F).normalize();
	private static final Vector3f NETHER_DIFFUSE_LIGHT_1 = new Vector3f(-0.2F, -1.0F, 0.7F).normalize();

	private LevelUniforms() {
	}

	public static void update(RenderContext context) {
		Std140Builder b = BUFFER.builder();

		ClientLevel level = context.level();
		float partialTick = context.partialTick();
		var probe = context.camera().attributeProbe();

		// 26.1.2: Nether 维度用 NETHER_DIFFUSE_LIGHT 变体（对应 Lighting.updateLevel 的 cardinalLightType 分支）
		boolean nether = level.dimensionType().cardinalLightType() == CardinalLighting.Type.NETHER;

		// 26.1.2: 天空/云颜色从 EnvironmentAttributeProbe 获取（ARGB int）
		int skyColorInt = probe.getValue(EnvironmentAttributes.SKY_COLOR, partialTick);
		int cloudColorInt = probe.getValue(EnvironmentAttributes.CLOUD_COLOR, partialTick);
		Vec3 skyColor = new Vec3(ARGB.red(skyColorInt) / 255f, ARGB.green(skyColorInt) / 255f, ARGB.blue(skyColorInt) / 255f);
		Vec3 cloudColor = new Vec3(ARGB.red(cloudColorInt) / 255f, ARGB.green(cloudColorInt) / 255f, ARGB.blue(cloudColorInt) / 255f);
		b = writeVec4(b, (float) skyColor.x, (float) skyColor.y, (float) skyColor.z, 1f);
		b = writeVec4(b, (float) cloudColor.x, (float) cloudColor.y, (float) cloudColor.z, 1f);

		if (nether) {
			b = writeVec3(b, NETHER_DIFFUSE_LIGHT_0);
			b = writeVec3(b, NETHER_DIFFUSE_LIGHT_1);
		} else {
			b = writeVec3(b, DIFFUSE_LIGHT_0);
			b = writeVec3(b, DIFFUSE_LIGHT_1);
		}

		// 26.1.2: ClientLevelData 仅暴露 getGameTime()（long ticks），日内时间自行换算
		long dayTime = level.getLevelData().getGameTime() % 24000L;
		b = writeInt(b, 0); // levelDay
		b = writeFloat(b, dayTime / 24000f);

		b = writeInt(b, level.dimensionType().hasSkyLight() ? 1 : 0);

		b = writeFloat(b, probe.getValue(EnvironmentAttributes.SUN_ANGLE, partialTick));

		// 26.1.2: 月相亮度用 MOON_BRIGHTNESS_PER_PHASE 表（与 1.21.1 getMoonBrightness 一致）
		b = writeFloat(b, DimensionType.MOON_BRIGHTNESS_PER_PHASE[probe.getValue(EnvironmentAttributes.MOON_PHASE, partialTick).index()]);
		b = writeInt(b, probe.getValue(EnvironmentAttributes.MOON_PHASE, partialTick).index());

		b = writeInt(b, level.isRaining() ? 1 : 0);
		b = writeFloat(b, level.getRainLevel(partialTick));
		b = writeInt(b, level.isThundering() ? 1 : 0);
		b = writeFloat(b, level.getThunderLevel(partialTick));

		b = writeFloat(b, level.getSkyDarken());

		// 26.1.2: constantAmbientLight 等价于 Nether 维度的 cardinalLighting（DimensionEffects 已并入 EnvironmentAttributes）
		b = writeInt(b, nether ? 1 : 0);

		// TODO: use defines for custom dimension ids
        int dimensionId;
        ResourceKey<Level> dimension = level.dimension();
        if (Level.OVERWORLD.equals(dimension)) {
            dimensionId = 0;
        } else if (Level.NETHER.equals(dimension)) {
            dimensionId = 1;
        } else if (Level.END.equals(dimension)) {
            dimensionId = 2;
        } else {
            dimensionId = -1;
        }
        b = writeInt(b, dimensionId);

		BUFFER.markDirty();
    }
}