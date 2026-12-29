package io.github.hiroaaaa.ballsports.compat.maid;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import io.github.hiroaaaa.ballsports.compat.maid.hockey.HockeyMaidCoordinator;
import io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity;
import io.github.hiroaaaa.ballsports.sport.badminton.physics.BadmintonCourtGeometry;
import io.github.hiroaaaa.ballsports.sport.hockey.HockeyMatchController;
import io.github.hiroaaaa.ballsports.sport.pingpong.physics.TableGeometry;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.world.World;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * 车万女仆 GUI 防误触守卫：
 * 静默拦截球类比赛或麻将入座/对局中右键打开女仆 GUI，避免误触与底部 HUD 叠字。
 */
public final class MaidGuiGuardCompat {

	private static volatile boolean registered = false;

	private MaidGuiGuardCompat() {
	}

	public static void initDeferred() {
		if (registered) {
			return;
		}
		try {
			Class.forName("com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid");
			registered = true;
			NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false,
					PlayerInteractEvent.EntityInteract.class, event -> handleInteract(
							event.getEntity(), event.getLevel(), event.getHand(), event.getTarget(),
							event::setCanceled, event::setCancellationResult));
			NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false,
					PlayerInteractEvent.EntityInteractSpecific.class, event -> handleInteract(
							event.getEntity(), event.getLevel(), event.getHand(), event.getTarget(),
							event::setCanceled, event::setCancellationResult));
		} catch (Throwable ignored) {
		}
	}

	private interface CancellableSetter {
		void setCanceled(boolean canceled);
	}

	private interface ResultSetter {
		void setResult(ActionResult result);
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

	private static void handleInteract(PlayerEntity player,
									   World world,
									   Hand hand,
									   Entity target,
									   CancellableSetter cancelSetter,
									   ResultSetter resultSetter) {
		if (player == null || world == null || !(target instanceof EntityMaid)) {
			return;
		}
		EntityMaid maid = (EntityMaid) target;
		boolean hockeyActive = isMaidInActiveHockeyMatch(world, maid);
		if (!hockeyActive) {
			if (!BallSportsMatchConfig.isDisableMaidGuiDuringMatch()) {
				return;
			}
			if (!isMaidInActiveMatchOrMahjong(world, maid)) {
				return;
			}
		}
		cancelSetter.setCanceled(true);
		resultSetter.setResult(ActionResult.FAIL);
	}

	private static boolean isMaidInActiveMatchOrMahjong(World world, EntityMaid maid) {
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
