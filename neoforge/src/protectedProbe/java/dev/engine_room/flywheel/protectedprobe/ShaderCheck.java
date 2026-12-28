package dev.engine_room.flywheel.protectedprobe;

import java.util.Optional;

import com.mojang.logging.LogUtils;
import com.tacz.guns.compat.iris.IrisCompat;

/** Exercise Iris on the live client without making it a dependency of the other probes. */
final class ShaderCheck {
	private static final String API = "net.irisshaders.iris.api.v0.IrisApi";

	private ShaderCheck() {}

	static void toggle(boolean enabled) {
		verify(!enabled);
		try {
			var api = Class.forName(API);
			var config = api.getMethod("getConfig").invoke(api.getMethod("getInstance").invoke(null));
			Class.forName(API + "Config").getMethod("setShadersEnabledAndApply", boolean.class).invoke(config, enabled);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("Cannot toggle Iris shaders", e);
		}
		// Iris can log a load error and return normally. Check the active world pipeline too.
		verify(enabled);
		LogUtils.getLogger().info("WORKBENCH_SHADER_TOGGLE enabled={} pack={}", enabled, Probe.read("shaderpack"));
	}

	static void verify(boolean enabled) {
		try {
			var api = Class.forName(API);
			var instance = api.getMethod("getInstance").invoke(null);
			var config = api.getMethod("getConfig").invoke(instance);
			boolean configured = (boolean) Class.forName(API + "Config").getMethod("areShadersEnabled").invoke(config);
			boolean active = (boolean) api.getMethod("isShaderPackInUse").invoke(instance);
			boolean tacz = IrisCompat.isUsingRenderPack();
			var iris = Class.forName("net.irisshaders.iris.Iris");
			boolean loaded = ((Optional<?>) iris.getMethod("getCurrentPack").invoke(null)).isPresent();
			String pack = (String) iris.getMethod("getCurrentPackName").invoke(null);
			if (configured != enabled || loaded != enabled || active != enabled || tacz != enabled
					|| enabled && !Probe.read("shaderpack").equals(pack))
				throw new AssertionError("Expected shaders=" + enabled + ", configured=" + configured
						+ ", loaded=" + loaded + ", active=" + active + ", TaCZ=" + tacz + ", pack=" + pack);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("Cannot inspect Iris shader state", e);
		}
	}
}
