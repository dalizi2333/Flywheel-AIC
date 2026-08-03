package dev.engine_room.flywheel.backend.engine.uniform;

import com.mojang.blaze3d.buffers.Std140SizeCalculator;

import net.minecraft.client.Options;

public final class OptionsUniforms extends UniformWriter {
	private static final int SIZE = new Std140SizeCalculator()
			.putFloat()
			.putInt()
			.putFloat()
			.putFloat()
			.putFloat()
			.putInt()
			.putInt()
			.putInt()
			.putInt()
			.putFloat()
			.putInt()
			.putFloat()
			.putFloat()
			.putInt()
			.get();
	static final UniformBuffer BUFFER = new UniformBuffer(Uniforms.OPTIONS_INDEX, SIZE);

	public static void update(Options options) {
		UniformWriterCursor c = UniformWriter.cursor(BUFFER);

		c.putFloat(options.gamma().get().floatValue());
		c.putInt(options.fov().get());
		c.putFloat(options.screenEffectScale().get().floatValue());
		c.putFloat(options.glintSpeed().get().floatValue());
		c.putFloat(options.glintStrength().get().floatValue());
		c.putInt(options.biomeBlendRadius().get());
		c.putInt(options.ambientOcclusion().get() ? 1 : 0);
		c.putInt(options.bobView().get() ? 1 : 0);
		c.putInt(options.highContrast().get() ? 1 : 0);
		c.putFloat(options.textBackgroundOpacity().get().floatValue());
		c.putInt(options.backgroundForChatOnly().get() ? 1 : 0);
		c.putFloat(options.darknessEffectScale().get().floatValue());
		c.putFloat(options.damageTiltStrength().get().floatValue());
		c.putInt(options.hideLightningFlash().get() ? 1 : 0);

		BUFFER.markDirty();
	}
}