package dev.engine_room.flywheel.backend.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import com.mojang.blaze3d.opengl.GlBuffer;

/**
 * C10 恢复：访问 MC GpuBuffer 原始 GL 句柄（从 R6 删除的 26.1.2 适配版恢复，仅 OIT 裸 GL 段使用）。
 * MC 26.1.2 的 {@link GlBuffer#handle} 是 protected final int，裸 GL 绑定需要原始句柄。
 */
@Mixin(value = GlBuffer.class, remap = false)
public interface GlBufferAccessor {
	@Accessor("handle")
	int flywheel$handle();
}
