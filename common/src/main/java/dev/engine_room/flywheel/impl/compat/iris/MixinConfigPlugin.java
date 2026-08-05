package dev.engine_room.flywheel.impl.compat.iris;

import java.util.List;
import java.util.Set;

import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * PLAN_IRIS_EMBEDDING.md S2：Iris mixin 条件加载门控。
 * <p>
 * {@code flywheel.iris.mixins.json} 引用的目标类全部在 Iris 内；runTest（无 Iris）
 * 环境 Iris 类不在 classpath，未门控时 mixin 应用会直接崩溃。Iris 未加载时本插件
 * 让所有 Iris mixin 跳过应用（shouldApplyMixin 返回 false）。
 * <p>
 * 注意：onLoad 在游戏启动早期（ModList 尚未就绪）执行，禁止经 ModList/CompatMod
 * 探测——用纯 classpath 类探测，避免阻塞死锁。
 */
public class MixinConfigPlugin implements IMixinConfigPlugin {
	private boolean irisLoaded;

	@Override
	public void onLoad(String mixinPackage) {
		irisLoaded = isClassPresent("net.irisshaders.iris.Iris");
	}

	private static boolean isClassPresent(String className) {
		try {
			Class.forName(className, false, MixinConfigPlugin.class.getClassLoader());
			return true;
		} catch (Throwable e) {
			return false;
		}
	}

	@Override
	public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
		return irisLoaded;
	}

	@Override
	public String getRefMapperConfig() {
		return null;
	}

	@Override
	public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
	}

	@Override
	public List<String> getMixins() {
		return null;
	}

	@Override
	public void preApply(String targetClassName, org.objectweb.asm.tree.ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
	}

	@Override
	public void postApply(String targetClassName, org.objectweb.asm.tree.ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
	}
}
