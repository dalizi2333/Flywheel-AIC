package dev.engine_room.flywheel.impl.mixin.neoforge;

import com.mojang.blaze3d.opengl.GlBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Bind the same device-owned buffer for compute output and vertex fetch. */
@Mixin(GlBuffer.class)
public interface GlBufferAccessor {
	@Accessor("handle")
	int flywheel_aic$handle();
}
