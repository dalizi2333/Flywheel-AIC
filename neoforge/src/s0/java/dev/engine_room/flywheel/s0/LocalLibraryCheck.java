package dev.engine_room.flywheel.s0;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;

import com.mojang.logging.LogUtils;

import dev.engine_room.flywheel.api.database.LocalAssetDatabase;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;

/** Two real client launches. Only the operator process imports and revokes the local file. */
final class LocalLibraryCheck {
	private final boolean restart = Boolean.getBoolean("flywheel.test.restore");
	private final Method active, drawn, revision;
	private boolean started, installed, finished;
	private int frames, ticks;

	LocalLibraryCheck() {
		var dir = Path.of("").toAbsolutePath();
		if (!dir.getFileName().toString().equals(System.getProperty("flywheel.test.library")) ||
				!Files.isRegularFile(dir.resolve("library-probe"))) throw new IllegalStateException("Unisolated test run");
		try {
			var models = Class.forName("com.elfmcys.ysm.client.render.gpu.PlayerModels", false, getClass().getClassLoader());
			active = models.getMethod("sessionModelActive");
			drawn = models.getMethod("sessionBodyDrawn");
			revision = models.getMethod("sessionRevision");
		} catch (ReflectiveOperationException missing) {
			throw new IllegalStateException("Expected YSM session support", missing);
		}
	}

	void tick(Minecraft mc) {
		if (finished) return;
		try {
			if (++ticks > 1600 || mc.getSingleplayerServer() == null || mc.getSingleplayerServer().isDedicatedServer())
				throw new AssertionError("No integrated server or library timed out");
			if (!started) {
				if (!Files.isRegularFile(LocalAssetDatabase.file(mc.gameDirectory.toPath())))
					throw new AssertionError("No shared owner library");
				mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
				started = true;
				LogUtils.getLogger().info("LIBRARY_READY uuid={} restart={}", mc.player.getUUID(), restart);
			}
			boolean live = (boolean) active.invoke(null);
			boolean rendered = (boolean) drawn.invoke(null);
			long version = (long) revision.invoke(null);
			if (!installed) {
				frames = live && rendered && version > 0 ? frames + 1 : 0;
				if (frames < 20) return;
				LogUtils.getLogger().info("LIBRARY_DRAW_PASS restart={} revision={} ticks={}", restart, version, frames);
				installed = true;
				frames = 0;
				if (restart) return;
			} else {
				frames = !live && !rendered ? frames + 1 : 0;
				if (frames < 20) return;
				LogUtils.getLogger().info("LIBRARY_REVOKE_PASS ticks={}", frames);
			}
			finished = true;
			mc.disconnectWithSavingScreen();
			mc.stop();
		} catch (ReflectiveOperationException failure) {
			throw new AssertionError("YSM observability failed", failure);
		}
	}
}
