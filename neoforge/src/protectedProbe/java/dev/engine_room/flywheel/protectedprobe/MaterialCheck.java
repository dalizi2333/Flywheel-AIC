package dev.engine_room.flywheel.protectedprobe;

import static org.lwjgl.opengl.GL33C.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

import org.lwjgl.system.MemoryStack;

import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.logging.LogUtils;
import com.tacz.guns.client.renderer.item.ItemSkins;
import cn.sh1rocu.tacz.compat.meshloader.render.PolyMeshGpuRenderer.DrawEntry;
import dev.engine_room.flywheel.api.skin.SkinPixels;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/** Check actual pixels on the GPU and samplers in the linked pack program, not only Java ids. */
final class MaterialCheck {
	private static GunCheck.Image normal, specular;
	private static Object borrowedPair;
	private static int albedo;
	private static final Set<String> seen = new HashSet<>();

	static void mounted(ItemSkins.DisplayModel model) {
		var maps = model.asset.material();
		if (!Probe.MATERIAL) {
			if (maps != null) throw new AssertionError("Unexpected item material");
			return;
		}
		if (maps == null) throw new AssertionError("FWS2 lost its material");
		var n = model.texture.withSuffix("_n");
		var s = model.texture.withSuffix("_s");
		var nextN = GunCheck.image(n, maps.normal());
		var nextS = GunCheck.image(s, maps.specular());
		if (normal != null && (normal.gpu() != nextN.gpu() || specular.gpu() != nextS.gpu())) {
			if (Probe.REUSE) throw new AssertionError("Retained item maps replaced before the last clear");
			released();
		}
		if (normal != null) return;
		normal = nextN;
		specular = nextS;
		pixels(normal, maps.normal());
		pixels(specular, maps.specular());
		if (Probe.SHADERS) {
			var texture = Minecraft.getInstance().getTextureManager().getTexture(model.texture).getTexture();
			albedo = ((GlTexture) texture).glId();
			verifyHolder(true);
		}
		for (var id : new Identifier[]{model.texture, model.texture.withSuffix("_icon"), n, s}) noDebugDump(id);
		LogUtils.getLogger().info("ITEM_MAPS_PASS normal=256 specular=256 debugDump=0");
	}

	// The optional Iris JAR is present only on A's runtime classpath. Neither session map
	// should be enqueued for file loading, retained across retirement, or owned by Iris.
	private static void verifyHolder(boolean live) {
		try {
			var manager = Class.forName("net.irisshaders.iris.pbr.texture.PBRTextureManager");
			var instance = manager.getField("INSTANCE").get(null);
			var lookup = manager.getMethod(live ? "getOrLoadHolder" : "getHolder", int.class);
			var pair = lookup.invoke(instance, albedo);
			if (live) {
				var holder = Class.forName("net.irisshaders.iris.pbr.texture.PBRTextureHolder");
				if (((AbstractTexture) holder.getMethod("normalTexture").invoke(pair)).getTexture() != normal.gpu()
						|| ((AbstractTexture) holder.getMethod("specularTexture").invoke(pair)).getTexture() != specular.gpu())
					throw new AssertionError("Incorrect borrowed Iris pair");
				borrowedPair = pair;
			} else {
				if (pair == borrowedPair) throw new AssertionError("Iris kept a retired session pair");
				borrowedPair = null;
			}
			var queue = manager.getDeclaredField("toLoadNextFrame");
			queue.setAccessible(true);
			if (((Set<?>) queue.get(instance)).contains(albedo)) throw new AssertionError("Iris queued a session id");
			LogUtils.getLogger().info("ITEM_MAPS_IRIS live={} pending=false", live);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("Cannot verify Iris material ownership", e);
		}
	}

	private static void noDebugDump(Identifier id) {
		var directory = Path.of("probe-dump");
		try {
			var texture = (DynamicTexture) Minecraft.getInstance().getTextureManager().getTexture(id);
			Files.createDirectories(directory);
			texture.dumpContents(id, directory);
			try (var entries = Files.list(directory)) {
				if (entries.findAny().isPresent()) throw new AssertionError("Session texture exported in a debug dump");
			}
		} catch (IOException e) {
			throw new AssertionError("Texture dump check failed", e);
		}
	}

	private static void pixels(GunCheck.Image image, SkinPixels expected) {
		int saved = glGetInteger(GL_TEXTURE_BINDING_2D);
		try (var stack = MemoryStack.stackPush()) {
			glBindTexture(GL_TEXTURE_2D, ((GlTexture) image.gpu()).glId());
			var data = stack.malloc(16 * 16 * 4);
			glGetTexImage(GL_TEXTURE_2D, 0, GL_RGBA, GL_UNSIGNED_BYTE, data);
			for (int i = 0; i < 256; i++) {
				int rgba = Integer.rotateLeft(expected.argb(i % 16, i / 16), 8);
				for (int c = 0; c < 4; c++) if ((byte) (rgba >>> (24 - 8 * c)) != data.get(i * 4 + c))
					throw new AssertionError("Bad material texel " + i + " channel " + c);
			}
		} finally {
			glBindTexture(GL_TEXTURE_2D, saved);
		}
	}

	static void range(int program, DrawEntry entry) {
		range(program, entry.world() == null ? "hand" : OpticCheck.narrow() ? "scope" : entry.world().context().name());
	}

	static void range(int program, String view) {
		if (!Probe.MATERIAL) return;
		if (normal == null || !normal.open() || !specular.open()) throw new AssertionError("Missing live FWS2 maps");
		boolean n = bound(program, "normals", normal);
		boolean s = bound(program, "specular", specular);
		if (seen.add(program + ":" + view))
			LogUtils.getLogger().info("ITEM_MAPS_PROGRAM view={} normals={} specular={} program={}", view, n, s, program);
	}

	private static boolean bound(int program, String name, GunCheck.Image expected) {
		int location = glGetUniformLocation(program, name);
		if (location < 0) location = glGetUniformLocation(program, "iris_" + name);
		if (location < 0) return false;
		int unit = glGetUniformi(program, location);
		glActiveTexture(GL_TEXTURE0 + unit);
		int actual = glGetInteger(GL_TEXTURE_BINDING_2D);
		int texture = ((GlTexture) expected.gpu()).glId();
		if (actual != texture)
			throw new AssertionError(name + " sampler=" + unit + " program=" + program + " expected=" + texture + " actual=" + actual);
		return true;
	}

	static void released() {
		if (normal == null) return;
		normal.assertClosed();
		specular.assertClosed();
		if (borrowedPair != null) verifyHolder(false);
		normal = specular = null;
		LogUtils.getLogger().info("ITEM_MAPS_RELEASE closed=2");
	}
}
