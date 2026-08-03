package dev.engine_room.flywheel.impl;

import dev.engine_room.flywheel.api.internal.DependencyInjection;
import dev.engine_room.flywheel.impl.visualization.VisualizationManagerImpl;
import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.neoforge.attachment.AttachmentType;

public interface FlwImplXplat {
	FlwImplXplat INSTANCE = DependencyInjection.load(FlwImplXplat.class, "dev.engine_room.flywheel.impl.FlwImplXplatImpl");

	boolean isModLoaded(String modId);

	void dispatchReloadLevelRendererEvent(ClientLevel level);

	String getVersionStr();

	FlwConfig getConfig();

	/**
	 * C11: 返回存储 VisualizationManagerImpl 的 level 附件类型（NeoForge AttachmentHolder）。
	 */
	AttachmentType<VisualizationManagerImpl> visualizationManagerAttachment();
}
