package dev.engine_room.flywheel.backend.engine.instancing;

import org.jetbrains.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderSystem;

import dev.engine_room.flywheel.backend.engine.LightStorage;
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

	public InstancedLight() {
	}

	@Nullable
	public GpuBuffer lut() {
		return lut;
	}

	@Nullable
	public GpuBuffer sections() {
		return sections;
	}

	public void flush(LightStorage light, CommandEncoder encoder) {
		if (light.capacity() == 0) {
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
			encoder.writeToBuffer(this.lut.slice(), up.asBuffer());

			up.free();
		}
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
	}
}
