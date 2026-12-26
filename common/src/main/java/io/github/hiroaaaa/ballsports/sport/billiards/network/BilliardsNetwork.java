package io.github.hiroaaaa.ballsports.sport.billiards.network;

import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsMaidStateLogic;
import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsMaidStateLogic.Phase;
import io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry;
import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlockEntity;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableCoords;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsCueGeometry;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsStanceLogic;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.ShotInput;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsGameMode;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsMatchFormat;
import io.github.hiroaaaa.ballsports.sport.billiards.item.BilliardsCueItem;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Dedicated-server-safe C2S/S2C networking for multi-mode billiards shots,
 * ball-in-hand placement, bridge stance sync, settings UI & maid binding, and remote strokes.
 */
public final class BilliardsNetwork {

	public static final byte OP_DIFFICULTY = 0;
	public static final byte OP_GAME_MODE = 1;
	public static final byte OP_MATCH_FORMAT = 2;
	public static final byte OP_BIND_MAID = 3;
	public static final byte OP_GLOBAL_DIFFICULTY = 4;
	public static final byte OP_PRACTICE = 5;
	public static final byte OP_SHOT_CLOCK = 6;
	public static final byte OP_PRACTICE_RERACK = 7;
	public static final byte OP_REQUEST_SETTINGS = 8;

	public static final Identifier C2S_SHOT_CHANNEL = BallSportsMod.id("billiards_shot");
	public static final Identifier C2S_PLACE_BALL_CHANNEL = BallSportsMod.id("billiards_place_ball");
	public static final Identifier C2S_STANCE_CHANNEL = BallSportsMod.id("billiards_stance");
	public static final Identifier C2S_TABLE_SETTINGS_CHANNEL = BallSportsMod.id("billiards_table_settings");
	public static final Identifier C2S_SNOOKER_DECISION_CHANNEL = BallSportsMod.id("billiards_snooker_decision");
	public static final Identifier S2C_POSE_CHANNEL = BallSportsMod.id("billiards_pose");
	public static final Identifier S2C_OPEN_SETTINGS_CHANNEL = BallSportsMod.id("billiards_open_settings");

	private BilliardsNetwork() {
	}

	public static void registerCommon() {
		ScoreboardMatchRegistry.registerBilliardsMaidLookup(BilliardsMaidBridge::tryResolveMaidName);
		BallSportsServices.PLATFORM.registerC2S(C2S_SHOT_CHANNEL, (server, player, buf) -> {
			BlockPos tablePos = buf.readBlockPos();
			double yaw = buf.readDouble();
			double power = buf.readDouble();
			double tipX = buf.readDouble();
			double tipY = buf.readDouble();
			boolean reqRestCue = buf.readBoolean();
			double elevation = buf.readableBytes() >= Double.BYTES ? buf.readDouble() : 0.0;
			int shotSequence = buf.isReadable() ? buf.readVarInt() : -1;
			server.execute(() -> handleShot(player, tablePos, yaw, power, tipX, tipY, reqRestCue, elevation, shotSequence));
		});

		BallSportsServices.PLATFORM.registerC2S(C2S_PLACE_BALL_CHANNEL, (server, player, buf) -> {
			BlockPos tablePos = buf.readBlockPos();
			double lx = buf.readDouble();
			double lz = buf.readDouble();
			boolean nudge = buf.isReadable() && buf.readBoolean();
			server.execute(() -> handlePlaceBall(player, tablePos, lx, lz, nudge));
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
			float elevation = buf.readableBytes() >= Float.BYTES ? buf.readFloat() : 0.0F;
			server.execute(() -> handleStance(player, tablePos, active, localYaw, power, reqRestCue, tipX, tipY, anchorYaw, elevation));
		});

		BallSportsServices.PLATFORM.registerC2S(C2S_TABLE_SETTINGS_CHANNEL, (server, player, buf) -> {
			BlockPos tablePos = buf.readBlockPos();
			byte op = buf.readByte();
			int argA = buf.readVarInt();
			boolean bind = op == OP_BIND_MAID && buf.readBoolean();
			UUID maidUuid = bind ? buf.readUuid() : null;
			String maidName = bind ? buf.readString(64) : "";
			server.execute(() -> handleTableSettings(player, tablePos, op, argA, bind, maidUuid, maidName));
		});

		BallSportsServices.PLATFORM.registerC2S(C2S_SNOOKER_DECISION_CHANNEL, (server, player, buf) -> {
			BlockPos tablePos = buf.readBlockPos();
			boolean replay = buf.readBoolean();
			int shotSequence = buf.readVarInt();
			server.execute(() -> handleSnookerMissDecision(player, tablePos, replay, shotSequence));
		});
	}

	private static void handleSnookerMissDecision(ServerPlayerEntity player,
												  BlockPos tablePos,
												  boolean replay,
												  int shotSequence) {
		if (player == null || player.isSpectator() || !player.isAlive()
				|| tablePos == null || !player.getWorld().isChunkLoaded(tablePos)) {
			return;
		}
		if (player.squaredDistanceTo(tablePos.getX() + 0.5, tablePos.getY() + 0.5, tablePos.getZ() + 0.5) > 11.0 * 11.0) {
			return;
		}
		BlockEntity be = player.getWorld().getBlockEntity(tablePos);
		if (!(be instanceof BilliardsTableBlockEntity)) {
			return;
		}
		((BilliardsTableBlockEntity) be).resolveSnookerMissDecision(replay, player, shotSequence);
	}

	private static void handleTableSettings(ServerPlayerEntity player,
											BlockPos tablePos,
											byte op,
											int argA,
											boolean bind,
											UUID maidUuid,
											String maidName) {
		if (player == null || player.isSpectator() || !player.isAlive()
				|| tablePos == null || !player.getWorld().isChunkLoaded(tablePos)) {
			return;
		}
		if (player.squaredDistanceTo(tablePos.getX() + 0.5, tablePos.getY() + 0.5, tablePos.getZ() + 0.5) > 11.0 * 11.0) {
			return;
		}
		BlockEntity be = player.getWorld().getBlockEntity(tablePos);
		if (!(be instanceof BilliardsTableBlockEntity)) {
			return;
		}
		BilliardsTableBlockEntity table = (BilliardsTableBlockEntity) be;
		if (op != OP_REQUEST_SETTINGS && op != OP_GLOBAL_DIFFICULTY
				&& !table.isParticipantOrVacant(player.getUuid()) && !player.hasPermissionLevel(2)) {
			sendSettings(player, tablePos, table, false);
			return;
		}
		if (op == OP_PRACTICE_RERACK) {
			if (table.isPractice() && BilliardsCueItem.isHoldingCue(player)
					&& player.squaredDistanceTo(tablePos.getX() + 0.5, tablePos.getY() + 0.5, tablePos.getZ() + 0.5) <= 7.4 * 7.4) {
				table.tryResetRack(player);
			}
			return;
		}
		if (op == OP_DIFFICULTY) {
			if (!table.isSeriesLocked() && argA >= -1 && argA <= 4) {
				table.setMaidDifficulty(argA);
			}
		} else if (op == OP_GLOBAL_DIFFICULTY) {
			if (player.hasPermissionLevel(2) && argA >= 0 && argA <= 4) {
				BallSportsMatchConfig.setBilliardsMaidDifficulty(argA);
			}
		} else if (op == OP_PRACTICE) {
			table.setPractice(argA == 1, player);
		} else if (op == OP_SHOT_CLOCK) {
			table.setShotClockSeconds(argA);
		} else if (op == OP_GAME_MODE) {
			table.setGameMode(BilliardsGameMode.byId(argA), player);
		} else if (op == OP_MATCH_FORMAT) {
			table.setMatchFormat(BilliardsMatchFormat.byId(argA));
		} else if (op == OP_BIND_MAID) {
			int seatIdx = Math.max(0, Math.min(BilliardsTableBlockEntity.MAX_SEATS - 1, argA));
			if (bind && maidUuid != null) {
				BilliardsMaidBridge.NearbyMaidInfo resolved = BilliardsMaidBridge.tryResolveBindableMaid(
						player.getServerWorld(), maidUuid, player);
				if (resolved == null) {
					for (BilliardsMaidBridge.NearbyMaidInfo maid : BilliardsMaidBridge.tryFindNearbyTamedMaids(
							player.getServerWorld(), tablePos, 24.0, player)) {
						if (maidUuid.equals(maid.uuid)) {
							resolved = maid;
							break;
						}
					}
				}
				BilliardsMaidStateLogic.BindResult bindResult = resolved != null
						? table.tryBindMaidToSeat(seatIdx, resolved.uuid, resolved.name)
						: BilliardsMaidStateLogic.BindResult.MAID_UNAVAILABLE;
				if (bindResult != BilliardsMaidStateLogic.BindResult.SUCCESS) {
					String errKey;
					if (bindResult == BilliardsMaidStateLogic.BindResult.SERIES_LOCKED) {
						errKey = "message.ballsports.billiards.bind_failed_series_locked";
					} else if (bindResult == BilliardsMaidStateLogic.BindResult.OTHER_TABLE_SERIES_LOCKED) {
						errKey = "message.ballsports.billiards.bind_failed_maid_in_series";
					} else if (BilliardsMaidBridge.tryCheckMaidStatus(player.getServerWorld(), maidUuid)
							== BilliardsMaidBridge.MaidBindStatus.WRONG_TASK) {
						errKey = "message.ballsports.maid.wrong_task_hint";
					} else {
						errKey = "message.ballsports.billiards.bind_failed_maid_unavailable";
					}
					player.sendMessage(Text.translatable(errKey).formatted(Formatting.RED), true);
				}
			} else {
				table.unbindSeat(seatIdx);
			}
		} else if (op == OP_REQUEST_SETTINGS) {
			// Fall through to push a fresh server settings snapshot (nearby maids + authoritative bindings).
		}
		sendSettings(player, tablePos, table, false);
	}

	private static void handleShot(ServerPlayerEntity player,
								   BlockPos tablePos,
								   double yaw,
								   double power,
								   double tipX,
								   double tipY,
								   boolean reqRestCue,
								   double elevation,
								   int shotSequence) {
		if (player == null || player.isSpectator() || !player.isAlive()
				|| tablePos == null || !player.getWorld().isChunkLoaded(tablePos)) {
			return;
		}
		if (!Double.isFinite(yaw) || !Double.isFinite(power)
				|| !Double.isFinite(tipX) || !Double.isFinite(tipY) || !Double.isFinite(elevation)) {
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
		if (table.isRackingInProgress()
				|| (shotSequence >= 0 && shotSequence != table.getShotSequence())) {
			return;
		}
		BallState cue = table.getMatchEngine().findBall(BallId.CUE_BALL);
		if (cue == null || cue.isPocketed()) {
			return;
		}
		boolean effRest = reqRestCue && BilliardsCueItem.isUsingRestCue(player);
		Vec3d cueWorld = BilliardsTableCoords.localToWorld(
				tablePos, table.getFacing(), cue.x(), cue.z(), table.getDimensions());
		double horizDist = Math.hypot(player.getX() - cueWorld.x, player.getZ() - cueWorld.z);
		double maxWorldDist = BilliardsStanceLogic.maxCueReachMeters(table.getDimensions(), effRest)
				* BilliardsTableCoords.RENDER_SCALE + 1.15;
		if (horizDist > maxWorldDist || Math.abs(player.getY() - cueWorld.y) > 4.5) {
			return;
		}
		double originX = cue.x();
		double originZ = cue.z();
		if (!Double.isFinite(power) || power < BilliardsStanceLogic.MIN_POWER - 1.0e-7) {
			return;
		}
		ShotInput requested = new ShotInput(yaw, Math.max(BilliardsStanceLogic.MIN_POWER, power), tipX, tipY, effRest, elevation);
		double pitch = BilliardsCueGeometry.safeElevation(table.getDimensions(), table.getBalls(), cue,
				requested.yaw(), requested.elevation(), requested.tipX(), requested.tipY());
		if (!BilliardsCueGeometry.isClear(table.getDimensions(), table.getBalls(), cue,
				requested.yaw(), pitch, requested.tipX(), requested.tipY())) {
			return;
		}
		ShotInput input = new ShotInput(requested.yaw(), requested.power(), requested.tipX(), requested.tipY(), effRest, pitch);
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
					(float) input.elevation(),
					null);
		}
	}

	private static void handlePlaceBall(ServerPlayerEntity player, BlockPos tablePos, double lx, double lz, boolean nudge) {
		if (player == null || player.isSpectator() || !player.isAlive()
				|| tablePos == null || !player.getWorld().isChunkLoaded(tablePos)) {
			return;
		}
		if (!BilliardsCueItem.isHoldingCue(player)) {
			return;
		}
		if (player.squaredDistanceTo(tablePos.getX() + 0.5, tablePos.getY() + 0.5, tablePos.getZ() + 0.5) > 10.0 * 10.0) {
			return;
		}
		BlockEntity be = player.getWorld().getBlockEntity(tablePos);
		if (!(be instanceof BilliardsTableBlockEntity)) {
			return;
		}
		BilliardsTableBlockEntity table = (BilliardsTableBlockEntity) be;
		if (!table.canHumanPlaceCueBall(player.getUuid())) {
			return;
		}
		if (nudge) {
			if (lx == (int) lx && lz == (int) lz) {
				table.nudgeCueBall((int) lx, (int) lz, player.getWorld().getTime());
			}
		} else if (Double.isFinite(lx) && Double.isFinite(lz)) {
			Vec3d target = BilliardsTableCoords.localToWorld(tablePos, table.getFacing(), lx, lz, table.getDimensions());
			double maxPlaceDist = table.getDimensions().isSnooker() ? 8.2 : 7.0;
			if (player.squaredDistanceTo(target) <= maxPlaceDist * maxPlaceDist) {
				table.placeCueBallForPlayer(lx, lz, player.getUuid());
			}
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
									 float anchorYaw,
									 float elevation) {
		if (player == null || player.isSpectator() || !player.isAlive()
				|| tablePos == null || !(player.getWorld() instanceof ServerWorld)) {
			return;
		}
		if (!player.getWorld().isChunkLoaded(tablePos)) {
			return;
		}
		if (player.squaredDistanceTo(tablePos.getX() + 0.5, tablePos.getY() + 0.5, tablePos.getZ() + 0.5) > 14.0 * 14.0) {
			return;
		}
		BlockEntity entity = player.getWorld().getBlockEntity(tablePos);
		if (!(entity instanceof BilliardsTableBlockEntity)) {
			return;
		}
		if (active) {
			if (!BilliardsCueItem.isHoldingCue(player)) {
				return;
			}
			if (player.squaredDistanceTo(tablePos.getX() + 0.5, tablePos.getY() + 0.5, tablePos.getZ() + 0.5) > 11.0 * 11.0) {
				return;
			}
		}
		if (!Float.isFinite(localYaw) || !Float.isFinite(power) || !Float.isFinite(tipX)
				|| !Float.isFinite(tipY) || !Float.isFinite(anchorYaw) || !Float.isFinite(elevation)) {
			return;
		}
		boolean effRest = active && reqRestCue && BilliardsCueItem.isUsingRestCue(player);
		float clampedPower = MathHelper.clamp(power, (float) BilliardsStanceLogic.MIN_POWER, 1.0F);
		ShotInput clampedTip = new ShotInput(localYaw, clampedPower, tipX, tipY, effRest, elevation);
		double pitch = clampedTip.elevation();
		if (active) {
			BilliardsTableBlockEntity table = (BilliardsTableBlockEntity) entity;
			if (!table.canHumanPlay(player.getUuid()) || table.isShotInProgress() || table.isRackingInProgress()) {
				return;
			}
			BallState cue = table.getMatchEngine().findBall(BallId.CUE_BALL);
			if (cue == null || cue.isPocketed()) {
				return;
			}
			table.startStandaloneShotClock();
			pitch = BilliardsCueGeometry.safeElevation(table.getDimensions(), table.getBalls(), cue,
					clampedTip.yaw(), pitch, clampedTip.tipX(), clampedTip.tipY());
		}
		broadcastPose((ServerWorld) player.getWorld(),
				player.getUuid(),
				player.getId(),
				tablePos,
				active,
				(float) clampedTip.yaw(),
				(float) clampedTip.power(),
				effRest,
				false,
				(float) clampedTip.tipX(),
				(float) clampedTip.tipY(),
				false,
				0.0,
				0.0,
				Float.isFinite(anchorYaw) ? anchorYaw : (float) clampedTip.yaw(),
				(float) pitch,
				player.getUuid());
	}

	public static void sendShot(BlockPos tablePos, double yaw, double power, double tipX, double tipY,
								boolean usingRestCue, double elevation, int shotSequence) {
		BallSportsServices.PLATFORM.sendToServer(C2S_SHOT_CHANNEL, buf -> {
			buf.writeBlockPos(tablePos);
			buf.writeDouble(yaw);
			buf.writeDouble(power);
			buf.writeDouble(tipX);
			buf.writeDouble(tipY);
			buf.writeBoolean(usingRestCue);
			buf.writeDouble(elevation);
			buf.writeVarInt(shotSequence);
		});
	}

	public static void sendPlaceCueBall(BlockPos tablePos, double lx, double lz) {
		sendCuePlacement(tablePos, lx, lz, false);
	}

	public static void sendCueNudge(BlockPos tablePos, int dx, int dz) {
		sendCuePlacement(tablePos, dx, dz, true);
	}

	private static void sendCuePlacement(BlockPos tablePos, double x, double z, boolean nudge) {
		BallSportsServices.PLATFORM.sendToServer(C2S_PLACE_BALL_CHANNEL, buf -> {
			buf.writeBlockPos(tablePos);
			buf.writeDouble(x);
			buf.writeDouble(z);
			buf.writeBoolean(nudge);
		});
	}

	public static void sendStance(BlockPos tablePos, boolean active, float localYaw, float power, boolean usingRestCue) {
		sendStance(tablePos, active, localYaw, power, usingRestCue, 0.0F, 0.0F);
	}

	public static void sendStance(BlockPos tablePos, boolean active, float localYaw, float power,
								  boolean usingRestCue, float tipX, float tipY) {
		sendStance(tablePos, active, localYaw, power, usingRestCue, tipX, tipY, localYaw, 0.0F);
	}

	public static void sendStance(BlockPos tablePos, boolean active, float localYaw, float power,
								  boolean usingRestCue, float tipX, float tipY, float anchorYaw, float elevation) {
		BallSportsServices.PLATFORM.sendToServer(C2S_STANCE_CHANNEL, buf -> {
			buf.writeBlockPos(tablePos);
			buf.writeBoolean(active);
			buf.writeFloat(localYaw);
			buf.writeFloat(power);
			buf.writeBoolean(usingRestCue);
			buf.writeFloat(tipX);
			buf.writeFloat(tipY);
			buf.writeFloat(anchorYaw);
			buf.writeFloat(elevation);
		});
	}

	public static void sendTableSettings(BlockPos tablePos, int maidDifficulty) {
		if (tablePos == null) {
			return;
		}
		BallSportsServices.PLATFORM.sendToServer(C2S_TABLE_SETTINGS_CHANNEL, buf -> {
			buf.writeBlockPos(tablePos);
			buf.writeByte(OP_DIFFICULTY);
			buf.writeVarInt(maidDifficulty);
		});
	}

	public static void sendGlobalDifficulty(BlockPos tablePos, int difficulty) {
		BallSportsServices.PLATFORM.sendToServer(C2S_TABLE_SETTINGS_CHANNEL, buf -> {
			buf.writeBlockPos(tablePos);
			buf.writeByte(OP_GLOBAL_DIFFICULTY);
			buf.writeVarInt(difficulty);
		});
	}

	public static void sendTablePlaySetting(BlockPos tablePos, byte op, int value) {
		BallSportsServices.PLATFORM.sendToServer(C2S_TABLE_SETTINGS_CHANNEL, buf -> {
			buf.writeBlockPos(tablePos);
			buf.writeByte(op);
			buf.writeVarInt(value);
		});
	}

	public static void sendTableMode(BlockPos tablePos, int gameModeId) {
		if (tablePos == null) {
			return;
		}
		BallSportsServices.PLATFORM.sendToServer(C2S_TABLE_SETTINGS_CHANNEL, buf -> {
			buf.writeBlockPos(tablePos);
			buf.writeByte(OP_GAME_MODE);
			buf.writeVarInt(gameModeId);
		});
	}

	public static void sendTableFormat(BlockPos tablePos, int matchFormatId) {
		if (tablePos == null) {
			return;
		}
		BallSportsServices.PLATFORM.sendToServer(C2S_TABLE_SETTINGS_CHANNEL, buf -> {
			buf.writeBlockPos(tablePos);
			buf.writeByte(OP_MATCH_FORMAT);
			buf.writeVarInt(matchFormatId);
		});
	}

	public static void sendBindMaid(BlockPos tablePos, int seatIdx, UUID maidUuid, String maidName) {
		if (tablePos == null) {
			return;
		}
		BallSportsServices.PLATFORM.sendToServer(C2S_TABLE_SETTINGS_CHANNEL, buf -> {
			buf.writeBlockPos(tablePos);
			buf.writeByte(OP_BIND_MAID);
			buf.writeVarInt(seatIdx);
			boolean bind = maidUuid != null;
			buf.writeBoolean(bind);
			if (bind) {
				buf.writeUuid(maidUuid);
				buf.writeString(maidName != null ? maidName : "", 64);
			}
		});
	}

	public static void sendSnookerMissDecision(BlockPos tablePos, boolean replay, int shotSequence) {
		if (tablePos == null) {
			return;
		}
		BallSportsServices.PLATFORM.sendToServer(C2S_SNOOKER_DECISION_CHANNEL, buf -> {
			buf.writeBlockPos(tablePos);
			buf.writeBoolean(replay);
			buf.writeVarInt(shotSequence);
		});
	}

	public static void sendRequestSettings(BlockPos tablePos) {
		if (tablePos == null) {
			return;
		}
		BallSportsServices.PLATFORM.sendToServer(C2S_TABLE_SETTINGS_CHANNEL, buf -> {
			buf.writeBlockPos(tablePos);
			buf.writeByte(OP_REQUEST_SETTINGS);
			buf.writeVarInt(0);
		});
	}

	public static void sendOpenSettings(ServerPlayerEntity player, BlockPos tablePos, BilliardsTableBlockEntity table) {
		sendSettings(player, tablePos, table, true);
	}

	private static void sendSettings(ServerPlayerEntity player, BlockPos tablePos, BilliardsTableBlockEntity table, boolean open) {
		if (player == null || tablePos == null || table == null
				|| !BallSportsServices.PLATFORM.canSendToPlayer(player, S2C_OPEN_SETTINGS_CHANNEL)) {
			return;
		}
		List<BilliardsMaidBridge.NearbyMaidInfo> nearby = (player.getWorld() instanceof ServerWorld)
				? BilliardsMaidBridge.tryFindNearbyTamedMaids((ServerWorld) player.getWorld(), tablePos, 24.0, player)
				: java.util.Collections.<BilliardsMaidBridge.NearbyMaidInfo>emptyList();
		BallSportsServices.PLATFORM.sendToPlayer(player, S2C_OPEN_SETTINGS_CHANNEL, buf -> {
			buf.writeBlockPos(tablePos);
			buf.writeBoolean(table.isSnookerTable());
			buf.writeVarInt(table.getGameMode().id);
			buf.writeVarInt(table.getMatchFormat().id);
			buf.writeVarInt(table.getMaidDifficulty());
			for (int i = 0; i < BilliardsTableBlockEntity.MAX_SEATS; i++) {
				UUID bound = table.getBoundMaidUuid(i);
				buf.writeBoolean(bound != null);
				if (bound != null) {
					buf.writeUuid(bound);
					buf.writeString(table.getBoundMaidName(i), 64);
				}
			}
			buf.writeVarInt(nearby.size());
			for (int i = 0; i < nearby.size(); i++) {
				BilliardsMaidBridge.NearbyMaidInfo info = nearby.get(i);
				buf.writeUuid(info.uuid);
				buf.writeString(info.name, 64);
				buf.writeBoolean(info.holdingCue);
			}
			buf.writeVarInt(BallSportsMatchConfig.getBilliardsMaidDifficulty());
			buf.writeBoolean(player.hasPermissionLevel(2));
			buf.writeBoolean(table.isSeriesLocked());
			buf.writeBoolean(table.isPractice());
			buf.writeVarInt(table.getShotClockSeconds());
			buf.writeBoolean(open);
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
				usingRestCue, strokeTrigger, 0.0F, 0.0F, false, 0.0, 0.0, localYaw, 0.0F, excludeUuid);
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
				usingRestCue, strokeTrigger, tipX, tipY, hasOrigin, originX, originZ, localYaw, 0.0F, excludeUuid);
	}

	public static void broadcastPose(ServerWorld world, UUID actorUuid, int entityId, BlockPos tablePos,
									 boolean active, float localYaw, float power, boolean usingRestCue,
									 boolean strokeTrigger, float tipX, float tipY, boolean hasOrigin,
									 double originX, double originZ, float anchorYaw, UUID excludeUuid) {
		broadcastPose(world, actorUuid, entityId, tablePos, active, localYaw, power, usingRestCue,
				strokeTrigger, tipX, tipY, hasOrigin, originX, originZ, anchorYaw, 0.0F, excludeUuid);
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
									 float elevation,
									 UUID excludeUuid) {
		broadcastPose(world, actorUuid, entityId, tablePos, active, localYaw, power, usingRestCue,
				strokeTrigger, tipX, tipY, hasOrigin, originX, originZ, anchorYaw, elevation, excludeUuid, null, 0, 0, 0);
	}

	public static void broadcastPose(ServerWorld world, UUID actorUuid, int entityId, BlockPos tablePos,
			boolean active, float localYaw, float power, boolean usingRestCue, boolean strokeTrigger,
			float tipX, float tipY, boolean hasOrigin, double originX, double originZ, float anchorYaw,
			float elevation, UUID excludeUuid, Phase phase, int phaseTick, float feetX, float feetZ) {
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
				buf.writeFloat(elevation);
				if (phase != null) {
					buf.writeByte(phase.ordinal());
					buf.writeByte(phaseTick);
					buf.writeFloat(feetX);
					buf.writeFloat(feetZ);
				}
			});
		}
	}
}
