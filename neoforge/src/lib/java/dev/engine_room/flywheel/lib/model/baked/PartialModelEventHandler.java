package dev.engine_room.flywheel.lib.model.baked;

import org.jetbrains.annotations.ApiStatus;

import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.standalone.SimpleUnbakedStandaloneModel;

@ApiStatus.Internal
public final class PartialModelEventHandler {
	private PartialModelEventHandler() {
	}

	/**
	 * 26.1.2: 注册所有 PartialModel 为 standalone 模型，烘焙为 {@link QuadCollection}，
	 * 经 {@link net.minecraft.client.resources.model.ModelManager#getStandaloneModel(net.neoforged.neoforge.client.model.standalone.StandaloneModelKey)} 获取。
	 */
	public static void onRegisterStandalone(ModelEvent.RegisterStandalone event) {
		for (PartialModel partial : PartialModel.all()) {
			event.register(partial.key(), SimpleUnbakedStandaloneModel.quadCollection(partial.modelLocation()));
		}
	}
}
