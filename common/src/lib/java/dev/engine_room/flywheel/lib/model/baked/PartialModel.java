package dev.engine_room.flywheel.lib.model.baked;

import java.util.Collection;
import java.util.concurrent.ConcurrentMap;

import org.jetbrains.annotations.Nullable;

import com.google.common.collect.MapMaker;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.client.model.standalone.StandaloneModelKey;

/**
 * A helper class for loading and accessing JSON models not directly used by any blocks or items.
 * <br>
 * Creating a PartialModel will make Minecraft automatically load the associated modelLocation.
 * <br>
 * 26.1.2: PartialModel 通过 NeoForge StandaloneModelLoader 注册为独立模型，
 * 烘焙完成后经 {@link net.minecraft.client.resources.model.ModelManager#getStandaloneModel(StandaloneModelKey)} 获取 {@link QuadCollection}。
 */
public final class PartialModel {
	static final ConcurrentMap<Identifier, PartialModel> ALL = new MapMaker().weakValues().makeMap();

	/**
	 * StandaloneModelLoader 按 key 实例身份（IdentityHashMap）存取模型。
	 * ALL 是 weakValues 缓存，实例被 GC 后重建会生成新 key 导致 getStandaloneModel 永远 miss——
	 * 因此 key 必须按 modelLocation 全局复用（强引用，模型数量有限）。
	 */
	private static final ConcurrentMap<Identifier, StandaloneModelKey<QuadCollection>> KEYS = new MapMaker().makeMap();

	private final Identifier modelLocation;
	private final StandaloneModelKey<QuadCollection> key;

	private PartialModel(Identifier modelLocation) {
		this.modelLocation = modelLocation;
		this.key = KEYS.computeIfAbsent(modelLocation, loc -> new StandaloneModelKey<>(() -> "flywheel_partial:" + loc));
	}

	public static PartialModel of(Identifier modelLocation) {
		return ALL.computeIfAbsent(modelLocation, PartialModel::new);
	}

	/**
	 * Get the baked quads for this partial model, or {@code null} if the model has not been baked yet
	 * (e.g. before the first resource reload completes).
	 */
	@Nullable
	public QuadCollection get() {
		return Minecraft.getInstance().getModelManager().getStandaloneModel(key);
	}

	public Identifier modelLocation() {
		return modelLocation;
	}

	/**
	 * The key used to register and retrieve this model via the standalone model system.
	 */
	public StandaloneModelKey<QuadCollection> key() {
		return key;
	}

	public static Collection<PartialModel> all() {
		return ALL.values();
	}
}
