package dev.engine_room.flywheel.backend.engine.uniform;

import org.joml.Vector3f;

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
	private static final int SIZE = 16 * 4 + 4 * 12;
	static final UniformBuffer BUFFER = new UniformBuffer(Uniforms.LEVEL_INDEX, SIZE);

	public static final Vector3f LIGHT0_DIRECTION = new Vector3f();
	public static final Vector3f LIGHT1_DIRECTION = new Vector3f();

	private LevelUniforms() {
	}

	public static void update(RenderContext context) {
		long ptr = BUFFER.ptr();

		ClientLevel level = context.level();
		float partialTick = context.partialTick();
		var probe = context.camera().attributeProbe();

		// 26.1.2: 天空/云颜色从 EnvironmentAttributeProbe 获取（ARGB int）
		int skyColorInt = probe.getValue(EnvironmentAttributes.SKY_COLOR, partialTick);
		int cloudColorInt = probe.getValue(EnvironmentAttributes.CLOUD_COLOR, partialTick);
		Vec3 skyColor = new Vec3(ARGB.red(skyColorInt) / 255f, ARGB.green(skyColorInt) / 255f, ARGB.blue(skyColorInt) / 255f);
		Vec3 cloudColor = new Vec3(ARGB.red(cloudColorInt) / 255f, ARGB.green(cloudColorInt) / 255f, ARGB.blue(cloudColorInt) / 255f);
		ptr = writeVec4(ptr, (float) skyColor.x, (float) skyColor.y, (float) skyColor.z, 1f);
		ptr = writeVec4(ptr, (float) cloudColor.x, (float) cloudColor.y, (float) cloudColor.z, 1f);

		ptr = writeVec3(ptr, LIGHT0_DIRECTION);
		ptr = writeVec3(ptr, LIGHT1_DIRECTION);

		// 26.1.2: ClientLevelData 仅暴露 getGameTime()（long ticks），日内时间自行换算
		long dayTime = level.getLevelData().getGameTime() % 24000L;
		ptr = writeInt(ptr, 0); // levelDay
		ptr = writeFloat(ptr, dayTime / 24000f);

		ptr = writeInt(ptr, level.dimensionType().hasSkyLight() ? 1 : 0);

		ptr = writeFloat(ptr, probe.getValue(EnvironmentAttributes.SUN_ANGLE, partialTick));

		// 26.1.2: 月相亮度用 MOON_BRIGHTNESS_PER_PHASE 表（与 1.21.1 getMoonBrightness 一致）
		ptr = writeFloat(ptr, DimensionType.MOON_BRIGHTNESS_PER_PHASE[probe.getValue(EnvironmentAttributes.MOON_PHASE, partialTick).index()]);
		ptr = writeInt(ptr, probe.getValue(EnvironmentAttributes.MOON_PHASE, partialTick).index());

		ptr = writeInt(ptr, level.isRaining() ? 1 : 0);
		ptr = writeFloat(ptr, level.getRainLevel(partialTick));
		ptr = writeInt(ptr, level.isThundering() ? 1 : 0);
		ptr = writeFloat(ptr, level.getThunderLevel(partialTick));

		ptr = writeFloat(ptr, level.getSkyDarken());

		// 26.1.2: constantAmbientLight 等价于 Nether 维度的 cardinalLighting（DimensionEffects 已并入 EnvironmentAttributes）
		ptr = writeInt(ptr, level.dimensionType().cardinalLightType() == CardinalLighting.Type.NETHER ? 1 : 0);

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
        ptr = writeInt(ptr, dimensionId);

		BUFFER.markDirty();
    }
}
