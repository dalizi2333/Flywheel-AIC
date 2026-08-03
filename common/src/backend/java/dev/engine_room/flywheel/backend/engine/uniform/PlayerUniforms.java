package dev.engine_room.flywheel.backend.engine.uniform;

import org.jetbrains.annotations.Nullable;

import com.mojang.blaze3d.buffers.Std140SizeCalculator;

import dev.engine_room.flywheel.api.backend.RenderContext;
import dev.engine_room.flywheel.backend.FlwBackendXplat;
import dev.engine_room.flywheel.backend.mixin.AbstractClientPlayerAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.ARGB;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;

public final class PlayerUniforms extends UniformWriter {
	private static final int SIZE = new Std140SizeCalculator()
			.putVec3()
			.putVec4()
			.putVec2()
			.putFloat()
			.putIVec2()
			.putInt()
			.putInt()
			.putInt()
			.putInt()
			.putInt()
			.putInt()
			.get();
	static final UniformBuffer BUFFER = new UniformBuffer(Uniforms.PLAYER_INDEX, SIZE);

	private PlayerUniforms() {
	}

	public static void update(RenderContext context) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null) {
			BUFFER.clear();
			return;
		}

		UniformWriterCursor c = UniformWriter.cursor(BUFFER);

		PlayerInfo info = ((AbstractClientPlayerAccessor) player).flywheel$getPlayerInfo();

		Vec3 eyePos = player.getEyePosition(context.partialTick());
		c.putVec3((float) eyePos.x, (float) eyePos.y, (float) eyePos.z);

		writeTeamColor(c, info == null ? null : info.getTeam());

		writeEyeBrightness(c, player);

		writeHeldLight(c, player);
		writeEyeIn(c, player);

		c.putInt(player.isCrouching() ? 1 : 0);
		c.putInt(player.isSleeping() ? 1 : 0);
		c.putInt(player.isSwimming() ? 1 : 0);
		c.putInt(player.isFallFlying() ? 1 : 0);

		c.putInt(player.isShiftKeyDown() ? 1 : 0);

		c.putInt(info == null ? 0 : info.getGameMode()
				.getId());

		BUFFER.markDirty();
	}

	private static void writeTeamColor(UniformWriterCursor c, @Nullable PlayerTeam team) {
		if (team != null) {
			Integer color = team.getColor().getColor();

			if (color != null) {
				int red = ARGB.red(color);
				int green = ARGB.green(color);
				int blue = ARGB.blue(color);
				c.putVec4(red / 255f, green / 255f, blue / 255f, 1f);
			} else {
				c.putVec4(1f, 1f, 1f, 1f);
			}
		} else {
			c.putVec4(1f, 1f, 1f, 0f);
		}
	}

	private static void writeEyeBrightness(UniformWriterCursor c, LocalPlayer player) {
		ClientLevel level = (ClientLevel) player.level();
		int blockBrightness = level.getBrightness(LightLayer.BLOCK, player.blockPosition());
		int skyBrightness = level.getBrightness(LightLayer.SKY, player.blockPosition());
		// 26.1.2: getMaxLightLevel 已删除，光照最大值为 15
		int maxBrightness = 15;

		c.putVec2((float) blockBrightness / (float) maxBrightness,
				(float) skyBrightness / (float) maxBrightness);
	}

	private static void writeHeldLight(UniformWriterCursor c, LocalPlayer player) {
		int heldLight = 0;

		for (InteractionHand hand : InteractionHand.values()) {
			Item handItem = player.getItemInHand(hand).getItem();
			if (handItem instanceof BlockItem blockItem) {
				Block block = blockItem.getBlock();
				int blockLight = FlwBackendXplat.INSTANCE
						.getLightEmission(block.defaultBlockState(), (ClientLevel) player.level(), player.blockPosition());
				if (heldLight < blockLight) {
					heldLight = blockLight;
				}
			}
		}

		c.putFloat((float) heldLight / 15);
	}

	private static void writeEyeIn(UniformWriterCursor c, LocalPlayer player) {
		ClientLevel level = (ClientLevel) player.level();
		Vec3 eyePos = player.getEyePosition();
		BlockPos blockPos = BlockPos.containing(eyePos);
		c.putInFluidAndBlock(level, blockPos, eyePos);
	}
}