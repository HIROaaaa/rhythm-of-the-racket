package io.github.hiroaaaa.ballsports.compat.maid;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import io.github.hiroaaaa.ballsports.card.CardBindings;
import io.github.hiroaaaa.ballsports.card.CardSeatEntity;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity;
import io.github.hiroaaaa.ballsports.sport.billiards.item.BilliardsCueItem;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiBindings;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiSeatEntity;
import net.minecraft.server.world.ServerWorld;

import java.util.Map;
import java.util.WeakHashMap;

/** Server-only movement ownership. A brain replacement may skip finishRunning. */
public final class MaidSportsMovement {
	private static final Map<EntityMaid, Integer> LAST_PLAY_TICK = new WeakHashMap<>();

	private MaidSportsMovement() {}

	public static boolean hasSportsTask(EntityMaid maid) {
		return maid.getTask() != null && MaidBallSportsTask.UID.equals(maid.getTask().getUid());
	}

	public static void playing(EntityMaid maid) {
		LAST_PLAY_TICK.put(maid, maid.age);
	}

	public static boolean release(EntityMaid maid) {
		return LAST_PLAY_TICK.remove(maid) != null;
	}

	public static boolean atCards(EntityMaid maid) {
		return maid.getWorld() instanceof ServerWorld
				&& CardBindings.find((ServerWorld) maid.getWorld(), maid.getUuid()) != null;
	}

	public static boolean atXiangqi(EntityMaid maid) {
		return maid.getWorld() instanceof ServerWorld
				&& XiangqiBindings.find((ServerWorld) maid.getWorld(), maid.getUuid()) != null;
	}

	public static boolean atWhacAMole(EntityMaid maid) {
		return maid != null && io.github.hiroaaaa.ballsports.whacamole.WhacAMoleServer.isMaidBoundToAnyMachine(maid.getUuid());
	}

	public static boolean atMoleRoulette(EntityMaid maid) {
		return maid != null && io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteServer.isMaidBoundToAnyMachine(maid.getUuid());
	}

	public static boolean atVolley(EntityMaid maid) {
		io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity b =
				io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.findActiveMatchForParticipant(maid.getWorld(),maid.getUuid());
		return hasSportsTask(maid) && (b != null ? b.isVolley()
				: io.github.hiroaaaa.ballsports.sport.volleyball.VolleyPractice.controls(maid));
	}

	public static boolean isInActiveMatch(EntityMaid maid) {
		if (maid == null || maid.getWorld() == null || maid.getWorld().isClient) {
			return false;
		}
		if (io.github.hiroaaaa.ballsports.compat.maid.hockey.HockeyMaidCoordinator.controls(maid)
				|| io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerMaidCoordinator.controls(maid)
				|| atWhacAMole(maid)
				|| atMoleRoulette(maid)
				|| atVolley(maid)
				|| maid.getVehicle() instanceof MahjongSeatEntity
				|| maid.getVehicle() instanceof CardSeatEntity
				|| maid.getVehicle() instanceof XiangqiSeatEntity
				|| MaidSeatHeight.atTable(maid)
				|| io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry
						.findActiveMatchForParticipant(maid.getWorld(), maid.getUuid()) != null) {
			return true;
		}
		if (hasSportsTask(maid) && (atCards(maid) || atXiangqi(maid))) {
			return true;
		}
		Integer tick = LAST_PLAY_TICK.get(maid);
		return tick != null && (maid.age - tick <= 60) && hasSportsTask(maid);
	}

	public static boolean controlsMovement(EntityMaid maid) {
		if (maid.getWorld().isClient) {
			return false;
		}
		if (atVolley(maid) || atWhacAMole(maid) || atMoleRoulette(maid)
				|| io.github.hiroaaaa.ballsports.compat.maid.hockey.HockeyMaidCoordinator.controls(maid)
				|| io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerMaidCoordinator.controls(maid)) return true;
		if (maid.getVehicle() instanceof CardSeatEntity
				|| maid.getVehicle() instanceof MahjongSeatEntity
				|| maid.getVehicle() instanceof XiangqiSeatEntity
				|| (atCards(maid) || atXiangqi(maid)) && hasSportsTask(maid)) {
			return true;
		}
		Integer tick = LAST_PLAY_TICK.get(maid);
		if (tick == null) {
			return false;
		}
		// Follow tasks may run before this tick's sports task.
		if (maid.age - tick > 1 || !hasSportsTask(maid) || maid.isMaidInSittingPose()
				|| !(MaidBallSportsTask.isAnySportsRacket(maid.getMainHandStack())
				|| BilliardsCueItem.isCueStack(maid.getOffHandStack()))) {
			release(maid);
			return false;
		}
		return true;
	}
}
