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
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.world.World;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 车万女仆 GUI 防误触守卫（跨 Forge / Fabric 1.20.1 加载器无关实现）：
 * 开启 {@code disableMaidGuiDuringMatch} 后，禁止在任意球类比赛（Stage 2 起含麻将入座/对局）中右键打开女仆 GUI。
 */
public final class MaidGuiGuardCompat {

	private static final Map<UUID, Long> LAST_NOTICE_MS = new ConcurrentHashMap<UUID, Long>();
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

	/**
	 * 由 Forge {@code PlayerInteractEvent} / Fabric {@code UseEntityCallback} 调用。
	 * 返回 true 表示应当取消此次交互（禁止打开女仆 GUI）。
	 */
	public static boolean shouldCancelMaidInteract(PlayerEntity player, World world, Hand hand, Entity target) {
		if (!initialized || !available || player == null || world == null || target == null) {
			return false;
		}
		if (!BallSportsMatchConfig.isDisableMaidGuiDuringMatch()) {
			return false;
		}
		if (!(target instanceof EntityMaid)) {
			return false;
		}
		EntityMaid maid = (EntityMaid) target;
		if (!isMaidInActiveMatch(world, maid)) {
			return false;
		}
		if (!world.isClient && hand == Hand.MAIN_HAND) {
			long now = System.currentTimeMillis();
			Long prev = LAST_NOTICE_MS.get(player.getUuid());
			if (prev == null || (now - prev.longValue()) >= 1500L) {
				LAST_NOTICE_MS.put(player.getUuid(), Long.valueOf(now));
				player.sendMessage(
						Text.translatable("message.ballsports.maid_gui_disabled_in_match").formatted(Formatting.YELLOW),
						true);
			}
		}
		return true;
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
