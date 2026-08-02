package dev.engine_room.flywheel.backend;

import java.io.IOException;

import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL32;

import com.mojang.blaze3d.opengl.GlStateManager;
import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.blaze3d.platform.NativeImage;

import dev.engine_room.flywheel.backend.gl.GlTextureUnit;
import dev.engine_room.flywheel.lib.util.ResourceUtil;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;

/**
 * 26.1.2 黑屏修复：噪声纹理改为懒加载。
 *
 * <p>此前在资源重载回调（apply 阶段）中创建/上传纹理并手动绑定+texParameter，
 * 与 MC 同期纹理上传存在 GL 状态竞态（概率性黑屏：主渲染目标全黑）。
 * 现在 reload 只标记"需要重建"，首次使用（渲染线程、OIT prepare）时才创建上传，
 * 并在 upload 后恢复 writeToTexture 留下的 UNPACK_* pixelStore。
 */
public class NoiseTextures {
	public static final Identifier NOISE_TEXTURE = ResourceUtil.rl("textures/flywheel/noise/blue.png");

	private static boolean needsReload = true;

	@Nullable
	private static DynamicTexture blueNoise;

	private NoiseTextures() {
	}

	public static void reload(ResourceManager manager) {
		// 只标记需要重建，不在此处触碰 GL（重载 apply 阶段的 GL 操作与 MC 纹理上传竞争）。
		needsReload = true;
	}

	/**
	 * 获取（并按需创建）蓝色噪声纹理。必须在渲染线程调用。
	 */
	public static DynamicTexture getBlueNoise() {
		if (needsReload || blueNoise == null) {
			load();
			needsReload = false;
		}
		return blueNoise;
	}

	private static void load() {
		if (blueNoise != null) {
			blueNoise.close();
			blueNoise = null;
		}

		var manager = net.minecraft.client.Minecraft.getInstance()
				.getResourceManager();
		var optional = manager.getResource(NOISE_TEXTURE);

		if (optional.isEmpty()) {
			return;
		}

		try (var is = optional.get()
				.open()) {
			var image = NativeImage.read(NativeImage.Format.LUMINANCE, is);

			blueNoise = new DynamicTexture(() -> "Flywheel blue noise", image);

			GlTextureUnit.T0.makeActive();
			blueNoise.upload();

			// writeToTexture 设置 UNPACK_* pixelStore 且不恢复，残留会污染后续
			// MC 纹理上传（ROW_LENGTH 变噪声纹理宽、ALIGNMENT 变 1），
			// 非 4 倍数宽度的纹理（字体/panorama 等）错位导致黑屏。
			GlStateManager._pixelStore(GL11.GL_UNPACK_ROW_LENGTH, 0);
			GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_PIXELS, 0);
			GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_ROWS, 0);
			GlStateManager._pixelStore(GL11.GL_UNPACK_ALIGNMENT, 4);

			GlStateManager._bindTexture(((GlTexture) blueNoise.getTexture()).glId());
			// 26.1.2: AbstractTexture.setFilter 已删除，过滤由 GpuSampler 管理，此处以 texParameter 近似
			GlStateManager._texParameter(GL32.GL_TEXTURE_2D, GL32.GL_TEXTURE_MIN_FILTER, GL32.GL_LINEAR);
			GlStateManager._texParameter(GL32.GL_TEXTURE_2D, GL32.GL_TEXTURE_MAG_FILTER, GL32.GL_LINEAR);
			GlStateManager._texParameter(GL32.GL_TEXTURE_2D, GL32.GL_TEXTURE_WRAP_S, GL32.GL_REPEAT);
			GlStateManager._texParameter(GL32.GL_TEXTURE_2D, GL32.GL_TEXTURE_WRAP_T, GL32.GL_REPEAT);

			GlStateManager._bindTexture(0);
		} catch (IOException e) {
			FlwBackend.LOGGER.error("Failed to load noise texture", e);
		}
	}
}
