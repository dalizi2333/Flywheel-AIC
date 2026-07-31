package dev.engine_room.flywheel.backend.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import com.mojang.blaze3d.opengl.GlBuffer;

@Mixin(value = GlBuffer.class, remap = false)
public interface GlBufferAccessor {
	@Accessor("handle")
	int flywheel$handle();
}
