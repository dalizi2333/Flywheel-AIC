package dev.engine_room.flywheel.protectedprobe;

import static org.lwjgl.opengl.GL33C.*;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import com.tacz.guns.client.renderer.item.ItemSkins;
import dev.engine_room.flywheel.backend.item.RigidPartMesh;
import net.minecraft.client.Minecraft;

/** Match actual indexed draws to the panel, then follow the VBO through re-open and revocation. */
public final class WorkbenchMeshCheck {
	private static boolean expected;
	private static int draws, samples, total, buffers;
	private static GpuBuffer vbo;

	private WorkbenchMeshCheck() {}

	static void begin(boolean mesh) {
		expected = mesh;
		draws = samples = 0;
	}

	public static void measured(RigidPartMesh mesh, int count, int instances, int passed) {
		var mc = Minecraft.getInstance();
		var color = RenderSystem.outputColorTextureOverride;
		var depth = RenderSystem.outputDepthTextureOverride;
		int scale = mc.getWindow().getGuiScale();
		if (!expected || ++draws != 1 || mesh.vertexCount() != GunCheck.MARE || instances != 1
				|| count != GunCheck.MARE / 4 * 6 || passed <= 0 || color == null || depth == null
				|| color == mc.getMainRenderTarget().getColorTextureView() || depth == mc.getMainRenderTarget().getDepthTextureView()
				|| color.getWidth(0) != 128 * scale || color.getHeight(0) != 99 * scale
				|| depth.getWidth(0) != color.getWidth(0) || depth.getHeight(0) != color.getHeight(0))
			throw new AssertionError("Bad workbench mesh draw, vertices=" + mesh.vertexCount() + " samples=" + passed);
		var live = ItemSkins.model(Probe.TARGET);
		if (live == null || !(mc.getTextureManager().getTexture(live.texture).getTexture() instanceof GlTexture texture))
			throw new AssertionError("Missing workbench material");
		int active = glGetInteger(GL_ACTIVE_TEXTURE);
		try {
			glActiveTexture(GL_TEXTURE0);
			if (glGetInteger(GL_TEXTURE_BINDING_2D) != texture.glId() || texture.isClosed())
				throw new AssertionError("Wrong workbench texture");
		} finally {
			glActiveTexture(active);
		}
		// The naked rigid pass precedes attachment extraction. A positive occlusion query
		// on an RGB-only pipeline can still leave a fully transparent preview.
		var surface = SurfacePixels.inspect(((GlTexture)color.texture()).glId(), color.getWidth(0), color.getHeight(0));
		if (surface.visible() < 64 * scale * scale) throw new AssertionError("Invisible workbench body " + surface);
		LogUtils.getLogger().info("WORKBENCH_ALPHA_PASS body={} guiScale={}", surface.visible(), scale);
		if (Probe.SHADERS && total == 4) {
			if (vbo == null || !vbo.isClosed()) throw new AssertionError("Old workbench layout retained after shader toggle");
			vbo = null;
		}
		if (vbo != null && mesh.vertexBuffer() != vbo || mesh.vertexBuffer().isClosed())
			throw new AssertionError("Changed or retired preview VBO");
		if (vbo == null) buffers++;
		vbo = mesh.vertexBuffer();
		samples = passed;
		total++;
	}

	static boolean bodyReady() {
		return expected && samples > 0;
	}

	static int end() {
		if (draws != (expected ? 1 : 0)) throw new AssertionError("Wrong workbench GPU draw count " + draws);
		return samples;
	}

	static void reloaded() {
		if (total != (Probe.SHADERS ? 6 : 4) || vbo == null || !vbo.isClosed() || ItemSkins.model(Probe.TARGET) == null)
			throw new AssertionError("Expected reload to release the VBO and retain the authorized model");
		vbo = null;
		LogUtils.getLogger().info("WORKBENCH_RELOAD_PASS oldBufferClosed=true grantRetained=true");
	}

	static void revoked() {
		if (total != (Probe.SHADERS ? 8 : 6) || buffers != (Probe.SHADERS ? 3 : 2)
				|| vbo == null || !vbo.isClosed() || ItemSkins.model(Probe.TARGET) != null)
			throw new AssertionError("Workbench VBO not released on server revoke");
		LogUtils.getLogger().info("WORKBENCH_VBO_PASS draws={} vertices={} buffers={} revoked=true", total, GunCheck.MARE, buffers);
		vbo = null;
	}
}
