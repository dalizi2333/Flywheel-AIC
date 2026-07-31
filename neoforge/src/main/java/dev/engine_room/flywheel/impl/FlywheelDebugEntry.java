package dev.engine_room.flywheel.impl;

import java.util.ArrayList;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.debug.DebugScreenDisplayer;
import net.minecraft.client.gui.components.debug.DebugScreenEntry;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * 26.1.2: F3 调试文本注入。CustomizeGuiOverlayEvent.DebugText 已删除，
 * 新体系为 DebugScreenEntries + DebugScreenEntry，经 RegisterDebugEntriesEvent 注册。
 */
public final class FlywheelDebugEntry implements DebugScreenEntry {
	public static final FlywheelDebugEntry INSTANCE = new FlywheelDebugEntry();

	private FlywheelDebugEntry() {
	}

	@Override
	public void display(DebugScreenDisplayer displayer, @Nullable Level serverOrClientLevel, @Nullable LevelChunk clientChunk, @Nullable LevelChunk serverChunk) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			// 主菜单无可视化数据（DebugScreenOverlay 对 level 允许 null）
			return;
		}

		List<String> lines = new ArrayList<>();
		FlwDebugInfo.addDebugInfo(mc, lines);
		for (String line : lines) {
			displayer.addLine(line);
		}
	}
}
