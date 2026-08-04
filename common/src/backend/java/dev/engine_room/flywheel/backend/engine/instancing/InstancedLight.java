package dev.engine_room.flywheel.backend.engine.instancing;

import org.jetbrains.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderSystem;

import dev.engine_room.flywheel.backend.Samplers;
import dev.engine_room.flywheel.backend.engine.LightStorage;
import dev.engine_room.flywheel.backend.gl.TextureBuffer;
import dev.engine_room.flywheel.backend.mixin.GlBufferAccessor;
import dev.engine_room.flywheel.lib.memory.MemoryBlock;

/**
 * 26.1.2 C 组: 光照数据 texel buffer（RenderPipeline 委托路径）。
 * lut/sections 均为 RED8I texel buffer（GpuBuffer），经 RenderPass.setUniform 绑定，
 * shader 侧位组装（见 instancing/light.glsl）。
 */
public class InstancedLight {
	@Nullable
	private GpuBuffer lut;
	@Nullable
	private GpuBuffer sections;
	/** C10: 裸 GL OIT 路径的 texel 绑定纹理（RenderPipeline 委托路径经 setUniform，不经此类）。 */
	private final TextureBuffer lutTexture;
	private final TextureBuffer sectionsTexture;

	public InstancedLight() {
		lutTexture = new TextureBuffer();
		sectionsTexture = new TextureBuffer();
	}

	@Nullable
	public GpuBuffer lut() {
		return lut;
	}

	@Nullable
	public GpuBuffer sections() {
		return sections;
	}

	/**
	 * C10: 裸 GL OIT 路径的光照 texel 绑定（T5/T6，句柄每帧解析，适配 lut/sections 重建）。
	 */
	public void bind() {
		if (lut != null) {
			Samplers.LIGHT_LUT.makeActive();
			lutTexture.bind(((GlBufferAccessor) lut).flywheel$handle());
		}
		if (sections != null) {
			Samplers.LIGHT_SECTIONS.makeActive();
			sectionsTexture.bind(((GlBufferAccessor) sections).flywheel$handle());
		}
	}

	public void flush(LightStorage light, CommandEncoder encoder) {
		if (light.capacity() == 0) {
			// 首帧/无光照 section 时 lut/sections 可能尚未创建，但 RenderPipeline
			// 声明了这两个 TEXEL_BUFFER uniform，缺绑会在 draw 时抛
			// "Missing uniform"——创建零占位 buffer 保底（下一帧有数据后会被替换/覆写）。
			if (sections == null) {
				sections = createZeroBuffer(encoder, "flw_light_sections");
			}
			if (lut == null) {
				lut = createZeroBuffer(encoder, "flw_light_lut");
			}
			return;
		}

		if (sections == null) {
			sections = RenderSystem.getDevice()
					.createBuffer(() -> "flw_light_sections", GpuBuffer.USAGE_UNIFORM_TEXEL_BUFFER | GpuBuffer.USAGE_MAP_WRITE | GpuBuffer.USAGE_COPY_DST, light.capacity() * LightStorage.SECTION_SIZE_BYTES);
		}
		light.upload(sections, encoder);

		if (light.checkNeedsLutRebuildAndClear()) {
			var lut = light.createLut();

			var up = MemoryBlock.malloc((long) lut.size() * Integer.BYTES);

			long ptr = up.ptr();

			for (int i = 0; i < lut.size(); i++) {
				MemoryUtil.memPutInt(ptr + (long) Integer.BYTES * i, lut.getInt(i));
			}

			if (this.lut == null || this.lut.size() < up.size()) {
				if (this.lut != null) {
					this.lut.close();
				}
				this.lut = RenderSystem.getDevice()
						.createBuffer(() -> "flw_light_lut", GpuBuffer.USAGE_UNIFORM_TEXEL_BUFFER | GpuBuffer.USAGE_MAP_WRITE | GpuBuffer.USAGE_COPY_DST, up.size());
			}
			// 26.1.2 C4: mapBuffer 持久映射直写，零拷贝。
			try (var mapped = encoder.mapBuffer(this.lut, false, true)) {
				MemoryUtil.memCopy(up.ptr(), MemoryUtil.memAddress(mapped.data()), up.size());
			}

			up.free();
		}
	}

	/**
	 * 创建 4 字节零占位 buffer（1 个 uint32），仅作 uniform 绑定保底。
	 */
	private static GpuBuffer createZeroBuffer(CommandEncoder encoder, String label) {
		var buffer = RenderSystem.getDevice()
				.createBuffer(() -> label, GpuBuffer.USAGE_UNIFORM_TEXEL_BUFFER | GpuBuffer.USAGE_MAP_WRITE | GpuBuffer.USAGE_COPY_DST, Integer.BYTES);
		// 26.1.2 C4: mapBuffer 持久映射直写，零拷贝。
		try (var mapped = encoder.mapBuffer(buffer, false, true)) {
			MemoryUtil.memSet(MemoryUtil.memAddress(mapped.data()), 0, Integer.BYTES);
		}
		return buffer;
	}

	public void delete() {
		if (lut != null) {
			lut.close();
			lut = null;
		}
		if (sections != null) {
			sections.close();
			sections = null;
		}
		lutTexture.delete();
		sectionsTexture.delete();
	}
}
