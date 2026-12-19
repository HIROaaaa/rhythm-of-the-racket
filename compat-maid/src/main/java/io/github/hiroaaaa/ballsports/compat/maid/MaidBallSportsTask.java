package io.github.hiroaaaa.ballsports.compat.maid;

import com.github.tartaricacid.touhoulittlemaid.api.task.IMaidTask;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.util.SoundUtil;
import com.google.common.collect.Lists;
import com.mojang.datafixers.util.Pair;
import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.compat.maid.badminton.MaidBadmintonBehavior;
import io.github.hiroaaaa.ballsports.compat.maid.baseball.MaidBaseballBehavior;
import io.github.hiroaaaa.ballsports.compat.maid.billiards.MaidBilliardsBehavior;
import io.github.hiroaaaa.ballsports.compat.maid.pingpong.MaidPingPongBehavior;
import io.github.hiroaaaa.ballsports.core.registry.ModItems;
import io.github.hiroaaaa.ballsports.sport.baseball.Baseball;
import io.github.hiroaaaa.ballsports.sport.badminton.item.MaidBadmintonRacketItem;
import io.github.hiroaaaa.ballsports.sport.billiards.item.BilliardsCueItem;
import io.github.hiroaaaa.ballsports.sport.pingpong.item.PingPongPaddleItem;
import net.minecraft.entity.ai.brain.task.Task;
import net.minecraft.item.ItemStack;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;

import java.util.List;
import java.util.function.Predicate;

/**
 * 车万女仆「球类运动」统一工作模式：
 * 根据女仆主手装备的球拍类型（乒乓球拍 / 大型女仆球拍 / 羽毛球拍）自动分派对应运动 AI，
 * 共用同一套 5 档难度配置界面与数据存档，便于后续扩展网球、排球等更多球类。
 */
public class MaidBallSportsTask implements IMaidTask {

	public static final Identifier UID = BallSportsMod.id("ball_sports");

	@Override
	public Identifier getUid() {
		return UID;
	}

	@Override
	public ItemStack getIcon() {
		return ModItems.PINGPONG_GUIDEBOOK.getDefaultStack();
	}

	@Override
	public SoundEvent getAmbientSound(EntityMaid maid) {
		return SoundUtil.environmentSound(maid, MaidPingPongCompat.idleSound(), 0.45F);
	}

	@Override
	public List<Pair<String, Predicate<EntityMaid>>> getConditionDescription(EntityMaid maid) {
		return Lists.newArrayList(
				Pair.of("hold_ball_sports_racket", m -> m != null && (isAnySportsRacket(m.getMainHandStack())
                        || MaidSportsMovement.atVolley(m) || m.getMainHandStack().isOf(ModItems.VOLLEYBALL)
                        || MaidSeatHeight.atTable(m)))
		);
	}

	public static boolean isAnySportsRacket(ItemStack stack) {
		return stack != null && !stack.isEmpty()
				&& (PingPongPaddleItem.isPingPongPaddle(stack)
				|| stack.getItem() instanceof MaidBadmintonRacketItem
				|| stack.getItem() instanceof BilliardsCueItem
				|| stack.isOf(Baseball.BAT) || stack.isOf(Baseball.BALL));
	}

	@Override
	public boolean enableLookAndRandomWalk(EntityMaid maid) {
		return false;
	}

	@Override
	public List<Pair<Integer, Task<? super EntityMaid>>> createBrainTasks(EntityMaid maid) {
		return Lists.newArrayList(
				Pair.of(4, new MaidCardBehavior()),
				Pair.of(4, new MaidXiangqiBehavior()),
				Pair.of(5, new MaidPingPongBehavior()),
				Pair.of(5, new MaidBadmintonBehavior()),
				Pair.of(5, new MaidBilliardsBehavior()),
				Pair.of(5, new MaidBaseballBehavior())
		);
	}

	@Override
	public String getMaidActionSummary() {
		return "Play ball sports (Ping Pong, Badminton, Volleyball, Billiards and Baseball) matching held equipment with shared difficulty settings";
	}
}
