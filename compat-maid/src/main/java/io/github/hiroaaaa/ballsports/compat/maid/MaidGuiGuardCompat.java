package io.github.hiroaaaa.ballsports.compat.maid;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity;
import io.github.hiroaaaa.ballsports.sport.badminton.physics.BadmintonCourtGeometry;
import io.github.hiroaaaa.ballsports.sport.pingpong.physics.TableGeometry;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Hand;
import net.minecraft.world.World;
import io.github.hiroaaaa.ballsports.compat.maid.hockey.HockeyMaidCoordinator;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity;
import io.github.hiroaaaa.ballsports.sport.hockey.HockeyMatchController;

/** Ice hockey always blocks accidental roster interactions, without sending HUD messages. */
public final class MaidGuiGuardCompat {
	private static final Object INIT_LOCK = new Object();

	private static volatile boolean initialized = false;
	private static volatile boolean available = false;

	private MaidGuiGuardCompat() {
	}

	/**
	 * 仅允许在 CommonSetup 阶段调用：探测 EntityMaid 可用性并打开防误触守卫。
	 */
	public static void initDeferred() {
		if (initialized) {
			return;
		}
		synchronized (INIT_LOCK) {
			if (initialized) {
				return;
			}
			try {
				Class.forName("com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid");
				available = true;
			} catch (Throwable ignored) {
				available = false;
			} finally {
				initialized = true;
			}
		}
	}

	public static boolean isInitialized() {
		return initialized;
	}

	public static boolean isAvailable() {
		return initialized && available;
	}

	public static boolean shouldBlockHockeyMaidGui(boolean activeHockeyMatch, boolean maidInRoster) {
		return activeHockeyMatch && maidInRoster;
	}

	private static boolean isMaidInActiveHockeyMatch(World world, EntityMaid maid) {
		if (maid == null || !maid.isAlive()) {
			return false;
		}
		if (!world.isClient) {
			if (HockeyMaidCoordinator.controls(maid)
					|| HockeyMatchController.INSTANCE.session(maid.getUuid()) != null) {
				return true;
			}
		} else {
			for (ScoreboardBlockEntity board : ScoreboardMatchRegistry.trackedClientBoards()) {
				if (board != null && board.isHockey() && board.getWorld() == world
						&& shouldBlockHockeyMaidGui(board.isMatchActiveOrIntermission(),
						board.isInSoccerTeam(maid.getUuid(), true) || board.isInSoccerTeam(maid.getUuid(), false))) {
					return true;
				}
			}
		}
		return false;
	}

	public static boolean shouldCancelMaidInteract(PlayerEntity player, World world, Hand hand, Entity target) {
		if (!isAvailable() || player == null || world == null || !(target instanceof EntityMaid)) {
			return false;
		}
		EntityMaid maid = (EntityMaid) target;
		return isMaidInActiveHockeyMatch(world, maid)
				|| (BallSportsMatchConfig.isDisableMaidGuiDuringMatch() && isMaidInActiveMatch(world, maid));
	}

	private static boolean isMaidInActiveMatch(World world, EntityMaid maid) {
		if (maid == null || !maid.isAlive()) {
			return false;
		}
		if (maid.getVehicle() instanceof MahjongSeatEntity) {
			return true;
		}
		if (ScoreboardMatchRegistry.findActiveMatchForParticipant(world, maid.getUuid()) != null) {
			return true;
		}
		if (MaidBallSportsTask.UID.equals(maid.getTask().getUid())) {
			return TableGeometry.findTableSpec(world, maid.getPos()) != null
					|| BadmintonCourtGeometry.findCourtSpec(world, maid.getPos()) != null;
		}
		return false;
	}
}
