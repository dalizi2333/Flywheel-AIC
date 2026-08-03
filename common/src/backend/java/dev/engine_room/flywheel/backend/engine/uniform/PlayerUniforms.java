package dev.engine_room.flywheel.backend.engine.uniform;

import org.jetbrains.annotations.Nullable;

import com.mojang.blaze3d.buffers.Std140Builder;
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

		Std140Builder b = BUFFER.builder();

		PlayerInfo info = ((AbstractClientPlayerAccessor) player).flywheel$getPlayerInfo();

		Vec3 eyePos = player.getEyePosition(context.partialTick());
		b = writeVec3(b, (float) eyePos.x, (float) eyePos.y, (float) eyePos.z);

		b = writeTeamColor(b, info == null ? null : info.getTeam());

		b = writeEyeBrightness(b, player);

		b = writeHeldLight(b, player);
		b = writeEyeIn(b, player);

		b = writeInt(b, player.isCrouching() ? 1 : 0);
		b = writeInt(b, player.isSleeping() ? 1 : 0);
		b = writeInt(b, player.isSwimming() ? 1 : 0);
		b = writeInt(b, player.isFallFlying() ? 1 : 0);

		b = writeInt(b, player.isShiftKeyDown() ? 1 : 0);

		b = writeInt(b, info == null ? 0 : info.getGameMode()
				.getId());

		BUFFER.markDirty();
	}

	private static Std140Builder writeTeamColor(Std140Builder b, @Nullable PlayerTeam team) {
		if (team != null) {
			Integer color = team.getColor().getColor();

			if (color != null) {
				int red = ARGB.red(color);
				int green = ARGB.green(color);
				int blue = ARGB.blue(color);
				return writeVec4(b, red / 255f, green / 255f, blue / 255f, 1f);
			} else {
				return writeVec4(b, 1f, 1f, 1f, 1f);
			}
		} else {
			return writeVec4(b, 1f, 1f, 1f, 0f);
		}
	}

	private static Std140Builder writeEyeBrightness(Std140Builder b, LocalPlayer player) {
		ClientLevel level = (ClientLevel) player.level();
		int blockBrightness = level.getBrightness(LightLayer.BLOCK, player.blockPosition());
		int skyBrightness = level.getBrightness(LightLayer.SKY, player.blockPosition());
		// 26.1.2: getMaxLightLevel 已删除，光照最大值为 15
		int maxBrightness = 15;

		return writeVec2(b, (float) blockBrightness / (float) maxBrightness,
				(float) skyBrightness / (float) maxBrightness);
	}

	private static Std140Builder writeHeldLight(Std140Builder b, LocalPlayer player) {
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

		return writeFloat(b, (float) heldLight / 15);
	}

	private static Std140Builder writeEyeIn(Std140Builder b, LocalPlayer player) {
		ClientLevel level = (ClientLevel) player.level();
		Vec3 eyePos = player.getEyePosition();
		BlockPos blockPos = BlockPos.containing(eyePos);
		return writeInFluidAndBlock(b, level, blockPos, eyePos);
	}
}