package dev.engine_room.flywheel.backend.engine.uniform;

import com.mojang.blaze3d.buffers.Std140Builder;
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
		Std140Builder b = BUFFER.builder();

		b = writeFloat(b, options.gamma().get().floatValue());
		b = writeInt(b, options.fov().get());
		b = writeFloat(b, options.screenEffectScale().get().floatValue());
		b = writeFloat(b, options.glintSpeed().get().floatValue());
		b = writeFloat(b, options.glintStrength().get().floatValue());
		b = writeInt(b, options.biomeBlendRadius().get());
		b = writeInt(b, options.ambientOcclusion().get() ? 1 : 0);
		b = writeInt(b, options.bobView().get() ? 1 : 0);
		b = writeInt(b, options.highContrast().get() ? 1 : 0);
		b = writeFloat(b, options.textBackgroundOpacity().get().floatValue());
		b = writeInt(b, options.backgroundForChatOnly().get() ? 1 : 0);
		b = writeFloat(b, options.darknessEffectScale().get().floatValue());
		b = writeFloat(b, options.damageTiltStrength().get().floatValue());
		b = writeInt(b, options.hideLightningFlash().get() ? 1 : 0);

		BUFFER.markDirty();
	}
}