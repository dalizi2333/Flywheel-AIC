package dev.engine_room.flywheel.impl;

import dev.engine_room.flywheel.api.event.ReloadLevelRendererEvent;
import dev.engine_room.flywheel.impl.visualization.VisualizationManagerImpl;
import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;

public class FlwImplXplatImpl implements FlwImplXplat {
	@Override
	public boolean isModLoaded(String modId) {
		return ModList.get().getModFileById(modId) != null;
	}

	@Override
	public void dispatchReloadLevelRendererEvent(ClientLevel level) {
		NeoForge.EVENT_BUS.post(new ReloadLevelRendererEvent(level));
	}

	@Override
	public String getVersionStr() {
		return FlywheelNeoForge.version().toString();
	}

	@Override
	public FlwConfig getConfig() {
		return NeoForgeFlwConfig.INSTANCE;
	}

	@Override
	public AttachmentType<VisualizationManagerImpl> visualizationManagerAttachment() {
		return FlywheelNeoForge.visualizationManagerAttachment();
	}
}
