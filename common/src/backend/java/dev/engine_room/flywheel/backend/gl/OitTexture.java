package dev.engine_room.flywheel.backend.gl;

import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;

/**
 * 裸 GL 浮点纹理的 GpuTexture 桥（OIT 中间纹理：RG32F/RGBA16F 无法用 MC {@link TextureFormat}
 * 表达，只能裸 GL 创建）——以 fake RGBA8 元数据包装真实 glId，使 MC 的
 * {@code createTextureView}/RenderPass 体系可绑定（委托前置）。
 *
 * <p>元数据仅影响 stencil 判定（RGBA8 无 stencil ✓）与 texel-buffer 绑定（OIT 不走该路径 ✓）；
 * {@link #close()} 为 no-op——GL 纹理生命周期仍归 {@code OitFramebuffer.deleteTextures}（防双删）。</p>
 */
public class OitTexture extends GlTexture {
	private GpuTextureView view;

	public OitTexture(String label, int width, int height, int id) {
		super(GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING, label,
				TextureFormat.RGBA8, width, height, 1, 1, id);
	}

	public GpuTextureView view() {
		if (view == null) {
			view = RenderSystem.getDevice().createTextureView(this);
		}
		return view;
	}

	@Override
	public void close() {
		// no-op：生命周期归 OitFramebuffer.deleteTextures
	}

	@Override
	public boolean isClosed() {
		return false;
	}
}
