package io.github.hiroaaaa.ballsports.compat.maid;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity;
import io.github.hiroaaaa.ballsports.sport.badminton.physics.BadmintonCourtGeometry;
import io.github.hiroaaaa.ballsports.sport.pingpong.physics.TableGeometry;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.world.World;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 车万女仆 GUI 防误触守卫：
 * 开启 {@code disableMaidGuiDuringMatch} 后，禁止在任意球类比赛或麻将入座/对局中右键打开女仆 GUI。
 */
public final class MaidGuiGuardCompat {

	private static volatile boolean registered = false;
	private static final Map<UUID, Long> LAST_NOTICE_MS = new ConcurrentHashMap<UUID, Long>();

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
			io.github.hiroaaaa.ballsports.core.platform.BallSportsServices.PLATFORM.registerServerPlayerDisconnect(
					(server, player) -> LAST_NOTICE_MS.remove(player.getUuid()));
			io.github.hiroaaaa.ballsports.core.platform.BallSportsServices.PLATFORM.registerServerStopping(
					server -> LAST_NOTICE_MS.clear());
		} catch (Throwable ignored) {
		}
	}

	private interface CancellableSetter {
		void setCanceled(boolean canceled);
	}

	private interface ResultSetter {
		void setResult(ActionResult result);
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
		if (!BallSportsMatchConfig.isDisableMaidGuiDuringMatch()) {
			return;
		}
		EntityMaid maid = (EntityMaid) target;
		if (!isMaidInActiveMatchOrMahjong(world, maid)) {
			return;
		}
		cancelSetter.setCanceled(true);
		resultSetter.setResult(ActionResult.FAIL);
		if (!world.isClient && hand == Hand.MAIN_HAND) {
			long now = System.currentTimeMillis();
			Long prev = LAST_NOTICE_MS.get(player.getUuid());
			if (prev == null || (now - prev.longValue()) >= 1500L) {
				if (LAST_NOTICE_MS.size() > 512) {
					LAST_NOTICE_MS.clear();
				}
				LAST_NOTICE_MS.put(player.getUuid(), Long.valueOf(now));
				player.sendMessage(
						Text.translatable("message.ballsports.maid_gui_disabled_in_match").formatted(Formatting.YELLOW),
						true);
			}
		}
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
