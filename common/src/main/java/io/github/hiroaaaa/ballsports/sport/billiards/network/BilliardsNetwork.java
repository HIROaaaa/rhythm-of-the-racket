package io.github.hiroaaaa.ballsports.sport.billiards.network;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlockEntity;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableCoords;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsStanceLogic;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.ShotInput;
import io.github.hiroaaaa.ballsports.sport.billiards.item.BilliardsCueItem;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Dedicated-server-safe C2S/S2C networking for Chinese 8-Ball shots,
 * ball-in-hand cue ball placement, bridge stance sync, and remote stroke playback.
 */
public final class BilliardsNetwork {

	public static final Identifier C2S_SHOT_CHANNEL = BallSportsMod.id("billiards_shot");
	public static final Identifier C2S_PLACE_BALL_CHANNEL = BallSportsMod.id("billiards_place_ball");
	public static final Identifier C2S_STANCE_CHANNEL = BallSportsMod.id("billiards_stance");
	public static final Identifier C2S_TABLE_SETTINGS_CHANNEL = BallSportsMod.id("billiards_table_settings");
	public static final Identifier S2C_POSE_CHANNEL = BallSportsMod.id("billiards_pose");
	public static final Identifier S2C_OPEN_SETTINGS_CHANNEL = BallSportsMod.id("billiards_open_settings");

	private BilliardsNetwork() {
	}

	public static void registerCommon() {
		BallSportsServices.PLATFORM.registerC2S(C2S_SHOT_CHANNEL, (server, player, buf) -> {
			BlockPos tablePos = buf.readBlockPos();
			double yaw = buf.readDouble();
			double power = buf.readDouble();
			double tipX = buf.readDouble();
			double tipY = buf.readDouble();
			boolean reqRestCue = buf.readBoolean();
			server.execute(() -> handleShot(player, tablePos, yaw, power, tipX, tipY, reqRestCue));
		});

		BallSportsServices.PLATFORM.registerC2S(C2S_PLACE_BALL_CHANNEL, (server, player, buf) -> {
			BlockPos tablePos = buf.readBlockPos();
			double lx = buf.readDouble();
			double lz = buf.readDouble();
			server.execute(() -> handlePlaceBall(player, tablePos, lx, lz));
		});

		BallSportsServices.PLATFORM.registerC2S(C2S_STANCE_CHANNEL, (server, player, buf) -> {
			BlockPos tablePos = buf.readBlockPos();
			boolean active = buf.readBoolean();
			float localYaw = buf.readFloat();
			float power = buf.readFloat();
			boolean reqRestCue = buf.readBoolean();
			float tipX = buf.isReadable() ? buf.readFloat() : 0.0F;
			float tipY = buf.isReadable() ? buf.readFloat() : 0.0F;
			float anchorYaw = buf.isReadable() ? buf.readFloat() : localYaw;
			server.execute(() -> handleStance(player, tablePos, active, localYaw, power, reqRestCue, tipX, tipY, anchorYaw));
		});

		BallSportsServices.PLATFORM.registerC2S(C2S_TABLE_SETTINGS_CHANNEL, (server, player, buf) -> {
			BlockPos tablePos = buf.readBlockPos();
			int maidDiff = buf.readVarInt();
			server.execute(() -> handleTableSettings(player, tablePos, maidDiff));
		});
	}

	private static void handleTableSettings(ServerPlayerEntity player, BlockPos tablePos, int maidDiff) {
		if (player == null || tablePos == null || !player.getWorld().isChunkLoaded(tablePos)) {
			return;
		}
		if (player.squaredDistanceTo(tablePos.getX() + 0.5, tablePos.getY() + 0.5, tablePos.getZ() + 0.5) > 8.5 * 8.5) {
			return;
		}
		BlockEntity be = player.getWorld().getBlockEntity(tablePos);
		if (be instanceof BilliardsTableBlockEntity) {
			((BilliardsTableBlockEntity) be).setMaidDifficulty(maidDiff);
		}
	}

	private static void handleShot(ServerPlayerEntity player,
								   BlockPos tablePos,
								   double yaw,
								   double power,
								   double tipX,
								   double tipY,
								   boolean reqRestCue) {
		if (player == null || tablePos == null || !player.getWorld().isChunkLoaded(tablePos)) {
			return;
		}
		if (!BilliardsCueItem.isHoldingCue(player)) {
			return;
		}
		BlockEntity be = player.getWorld().getBlockEntity(tablePos);
		if (!(be instanceof BilliardsTableBlockEntity)) {
			return;
		}
		BilliardsTableBlockEntity table = (BilliardsTableBlockEntity) be;
		if (table.isRackingInProgress()) {
			return;
		}
		BallState cue = table.getRuleEngine().findBall(BallId.CUE_BALL);
		if (cue == null || cue.isPocketed()) {
			return;
		}
		boolean effRest = reqRestCue && BilliardsCueItem.isUsingRestCue(player);
		Vec3d cueWorld = BilliardsTableCoords.localToWorld(tablePos, table.getFacing(), cue.x(), cue.z());
		double horizDist = Math.hypot(player.getX() - cueWorld.x, player.getZ() - cueWorld.z);
		double maxWorldDist = BilliardsStanceLogic.maxCueReachMeters(effRest) * BilliardsTableCoords.RENDER_SCALE + 0.90;
		if (horizDist > maxWorldDist) {
			return;
		}
		double originX = cue.x();
		double originZ = cue.z();
		ShotInput input = new ShotInput(yaw, power, tipX, tipY, effRest);
		if (table.submitShot(input, player) && player.getWorld() instanceof ServerWorld) {
			broadcastPose((ServerWorld) player.getWorld(),
					player.getUuid(),
					player.getId(),
					tablePos,
					false,
					(float) input.yaw(),
					(float) input.power(),
					effRest,
					true,
					(float) input.tipX(),
					(float) input.tipY(),
					true,
					originX,
					originZ,
					(float) input.yaw(),
					null);
		}
	}

	private static void handlePlaceBall(ServerPlayerEntity player, BlockPos tablePos, double lx, double lz) {
		if (player == null || tablePos == null || !player.getWorld().isChunkLoaded(tablePos)) {
			return;
		}
		if (!BilliardsCueItem.isHoldingCue(player)) {
			return;
		}
		if (player.squaredDistanceTo(tablePos.getX() + 0.5, tablePos.getY() + 0.5, tablePos.getZ() + 0.5) > 6.5 * 6.5) {
			return;
		}
		BlockEntity be = player.getWorld().getBlockEntity(tablePos);
		if (be instanceof BilliardsTableBlockEntity) {
			((BilliardsTableBlockEntity) be).placeCueBall(lx, lz);
		}
	}

	private static void handleStance(ServerPlayerEntity player,
									 BlockPos tablePos,
									 boolean active,
									 float localYaw,
									 float power,
									 boolean reqRestCue,
									 float tipX,
									 float tipY,
									 float anchorYaw) {
		if (player == null || tablePos == null || !(player.getWorld() instanceof ServerWorld)) {
			return;
		}
		if (!player.getWorld().isChunkLoaded(tablePos)) {
			return;
		}
		if (active) {
			if (!BilliardsCueItem.isHoldingCue(player)) {
				return;
			}
			if (player.squaredDistanceTo(tablePos.getX() + 0.5, tablePos.getY() + 0.5, tablePos.getZ() + 0.5) > 7.5 * 7.5) {
				return;
			}
		}
		boolean effRest = active && reqRestCue && BilliardsCueItem.isUsingRestCue(player);
		float clampedPower = MathHelper.clamp(power, (float) BilliardsStanceLogic.MIN_POWER, 1.0F);
		ShotInput clampedTip = new ShotInput(localYaw, clampedPower, tipX, tipY, effRest);
		broadcastPose((ServerWorld) player.getWorld(),
				player.getUuid(),
				player.getId(),
				tablePos,
				active,
				localYaw,
				clampedPower,
				effRest,
				false,
				(float) clampedTip.tipX(),
				(float) clampedTip.tipY(),
				false,
				0.0,
				0.0,
				anchorYaw,
				player.getUuid());
	}

	public static void sendShot(BlockPos tablePos, double yaw, double power, double tipX, double tipY, boolean usingRestCue) {
		BallSportsServices.PLATFORM.sendToServer(C2S_SHOT_CHANNEL, buf -> {
			buf.writeBlockPos(tablePos);
			buf.writeDouble(yaw);
			buf.writeDouble(power);
			buf.writeDouble(tipX);
			buf.writeDouble(tipY);
			buf.writeBoolean(usingRestCue);
		});
	}

	public static void sendPlaceCueBall(BlockPos tablePos, double lx, double lz) {
		BallSportsServices.PLATFORM.sendToServer(C2S_PLACE_BALL_CHANNEL, buf -> {
			buf.writeBlockPos(tablePos);
			buf.writeDouble(lx);
			buf.writeDouble(lz);
		});
	}

	public static void sendStance(BlockPos tablePos, boolean active, float localYaw, float power, boolean usingRestCue) {
		sendStance(tablePos, active, localYaw, power, usingRestCue, 0.0F, 0.0F);
	}

	public static void sendStance(BlockPos tablePos, boolean active, float localYaw, float power,
								  boolean usingRestCue, float tipX, float tipY) {
		sendStance(tablePos, active, localYaw, power, usingRestCue, tipX, tipY, localYaw);
	}

	public static void sendStance(BlockPos tablePos, boolean active, float localYaw, float power,
								  boolean usingRestCue, float tipX, float tipY, float anchorYaw) {
		BallSportsServices.PLATFORM.sendToServer(C2S_STANCE_CHANNEL, buf -> {
			buf.writeBlockPos(tablePos);
			buf.writeBoolean(active);
			buf.writeFloat(localYaw);
			buf.writeFloat(power);
			buf.writeBoolean(usingRestCue);
			buf.writeFloat(tipX);
			buf.writeFloat(tipY);
			buf.writeFloat(anchorYaw);
		});
	}

	public static void sendTableSettings(BlockPos tablePos, int maidDifficulty) {
		if (tablePos == null) {
			return;
		}
		BallSportsServices.PLATFORM.sendToServer(C2S_TABLE_SETTINGS_CHANNEL, buf -> {
			buf.writeBlockPos(tablePos);
			buf.writeVarInt(maidDifficulty);
		});
	}

	public static void sendOpenSettings(ServerPlayerEntity player, BlockPos tablePos, int maidDifficulty) {
		if (player == null || tablePos == null
				|| !BallSportsServices.PLATFORM.canSendToPlayer(player, S2C_OPEN_SETTINGS_CHANNEL)) {
			return;
		}
		BallSportsServices.PLATFORM.sendToPlayer(player, S2C_OPEN_SETTINGS_CHANNEL, buf -> {
			buf.writeBlockPos(tablePos);
			buf.writeVarInt(maidDifficulty);
		});
	}

	public static void broadcastPose(ServerWorld world,
									 UUID actorUuid,
									 int entityId,
									 BlockPos tablePos,
									 boolean active,
									 float localYaw,
									 float power,
									 boolean usingRestCue,
									 boolean strokeTrigger,
									 UUID excludeUuid) {
		broadcastPose(world, actorUuid, entityId, tablePos, active, localYaw, power,
				usingRestCue, strokeTrigger, 0.0F, 0.0F, false, 0.0, 0.0, localYaw, excludeUuid);
	}

	public static void broadcastPose(ServerWorld world,
									 UUID actorUuid,
									 int entityId,
									 BlockPos tablePos,
									 boolean active,
									 float localYaw,
									 float power,
									 boolean usingRestCue,
									 boolean strokeTrigger,
									 float tipX,
									 float tipY,
									 boolean hasOrigin,
									 double originX,
									 double originZ,
									 UUID excludeUuid) {
		broadcastPose(world, actorUuid, entityId, tablePos, active, localYaw, power,
				usingRestCue, strokeTrigger, tipX, tipY, hasOrigin, originX, originZ, localYaw, excludeUuid);
	}

	public static void broadcastPose(ServerWorld world,
									 UUID actorUuid,
									 int entityId,
									 BlockPos tablePos,
									 boolean active,
									 float localYaw,
									 float power,
									 boolean usingRestCue,
									 boolean strokeTrigger,
									 float tipX,
									 float tipY,
									 boolean hasOrigin,
									 double originX,
									 double originZ,
									 float anchorYaw,
									 UUID excludeUuid) {
		if (world == null || actorUuid == null || tablePos == null) {
			return;
		}
		Set<ServerPlayerEntity> targets = new HashSet<ServerPlayerEntity>();
		for (ServerPlayerEntity p : world.getPlayers()) {
			if (excludeUuid != null && excludeUuid.equals(p.getUuid())) {
				continue;
			}
			if (p.squaredDistanceTo(tablePos.getX() + 0.5, tablePos.getY() + 0.5, tablePos.getZ() + 0.5) <= 64.0 * 64.0) {
				targets.add(p);
			}
		}
		for (ServerPlayerEntity p : targets) {
			if (!BallSportsServices.PLATFORM.canSendToPlayer(p, S2C_POSE_CHANNEL)) {
				continue;
			}
			BallSportsServices.PLATFORM.sendToPlayer(p, S2C_POSE_CHANNEL, buf -> {
				buf.writeUuid(actorUuid);
				buf.writeVarInt(entityId);
				buf.writeBlockPos(tablePos);
				buf.writeBoolean(active);
				buf.writeFloat(localYaw);
				buf.writeFloat(power);
				buf.writeBoolean(usingRestCue);
				buf.writeBoolean(strokeTrigger);
				buf.writeFloat(tipX);
				buf.writeFloat(tipY);
				buf.writeBoolean(hasOrigin);
				buf.writeDouble(originX);
				buf.writeDouble(originZ);
				buf.writeFloat(anchorYaw);
			});
		}
	}
}
