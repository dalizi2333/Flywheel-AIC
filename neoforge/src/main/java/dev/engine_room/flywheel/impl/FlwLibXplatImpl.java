package dev.engine_room.flywheel.impl;

import org.jetbrains.annotations.UnknownNullability;

import dev.engine_room.flywheel.lib.internal.FlwLibXplat;
import dev.engine_room.flywheel.lib.model.SimpleModel;
import dev.engine_room.flywheel.lib.model.baked.BakedModelBuilder;
import dev.engine_room.flywheel.lib.model.baked.BlockModelBuilder;
import dev.engine_room.flywheel.lib.model.baked.ModelBuilderImpl;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.client.resources.model.ResolvedModel;
import net.minecraft.resources.Identifier;

public class FlwLibXplatImpl implements FlwLibXplat {
	@Override
	@UnknownNullability
	public ResolvedModel getBakedModel(ModelManager modelManager, Identifier location) {
		// TODO(26.1.2): ModelManager 不公开 standalone 模型访问（bakedStandaloneModels 为 private），
		// 需通过 NeoForge StandaloneModelLoader 注册机制或反射获取，PartialModel 解析暂未迁移。
		throw new UnsupportedOperationException("26.1.2: PartialModel resolution not yet migrated");
	}

	@Override
	public SimpleModel buildBakedModelBuilder(BakedModelBuilder builder) {
		return ModelBuilderImpl.buildBakedModelBuilder(builder);
	}

	@Override
	public SimpleModel buildBlockModelBuilder(BlockModelBuilder builder) {
		return ModelBuilderImpl.buildBlockModelBuilder(builder);
	}
}
