package io.github.hiroaaaa.ballsports.mixin;
import io.github.hiroaaaa.ballsports.sport.volleyball.client.VolleyClient;

import io.github.hiroaaaa.ballsports.sport.baseball.client.BattingClient;
import io.github.hiroaaaa.ballsports.core.client.BallSportsClient;
import io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsAimController;
import io.github.hiroaaaa.ballsports.sport.billiards.item.BilliardsCueItem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 拦截左键：手里拿着球拍时，把「左键按下」转成一次蓄力开始并取消原版攻击动作。
 *
 * 手持球拍时直接 {@code cancel}：
 * <ul>
 *   <li>不再播放原版挥手动画（动作全部由骨骼姿态系统接管）；</li>
 *   <li>不再对实体/方块产生攻击判定；</li>
 *   <li>不改变玩家视角朝向；</li>
 *   <li>蓄力照常触发：{@code onAttackPressed()} 在 cancel 之前调用，
 *       出球逻辑（{@code BallSportsClient.handleSwing}）仅读取按键状态。</li>
 * </ul>
 */
@Mixin(MinecraftClient.class)
public class MinecraftClientMixin {
	@Inject(method = "hasOutline", at = @At("HEAD"), cancellable = true)
	private void ballsports$volleyOutline(net.minecraft.entity.Entity entity, CallbackInfoReturnable<Boolean> cir) {
		if (io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClient.shouldShowSpectatorGlow(entity)) {
			cir.setReturnValue(true);
			return;
		}
		if (io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerClient.shouldShowTeammateGlow(entity)
				|| io.github.hiroaaaa.ballsports.sport.hockey.client.HockeyClient.shouldShowTeammateGlow(entity)) {
			cir.setReturnValue(true);
			return;
		}
		if (entity instanceof io.github.hiroaaaa.ballsports.sport.volleyball.VolleyballEntity)
			cir.setReturnValue(io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings.volleyballGlow());
	}


	@Inject(method = "handleInputEvents", at = @At("HEAD"))
	private void ballsports$handleBadmintonTierHotkeys(CallbackInfo ci) {
		MinecraftClient client = (MinecraftClient) (Object) this;
		if (VolleyClient.keys(client)) return;
		if (client.player == null || client.currentScreen != null || client.player.isSneaking()) {
			return;
		}
		if (!(client.player.getMainHandStack().getItem() instanceof io.github.hiroaaaa.ballsports.sport.badminton.item.BadmintonRacketItem)) {
			return;
		}
		BallSportsClient.processBadmintonTierHotkeys(client);
	}

	@Inject(method = "doAttack", at = @At("HEAD"), cancellable = true)
	private void ballsports$onAttack(CallbackInfoReturnable<Boolean> cir) {
		MinecraftClient client = (MinecraftClient) (Object) this;
		if (client.player == null || client.currentScreen != null) {
			return;
		}
		ItemStack stack = client.player.getMainHandStack();
		if (io.github.hiroaaaa.ballsports.card.client.AirClient.attack(client) || VolleyClient.attack() || BattingClient.attack(client)
				|| io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerClient.attack(client)
				|| io.github.hiroaaaa.ballsports.sport.hockey.client.HockeyClient.attack(client)
				|| BilliardsAimController.tryConsumeLeftClick(client)
				|| io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClient.tryConsumeAttack(client)) {
			cir.setReturnValue(false);
			cir.cancel();
			return;
		}
		boolean holdingPingPong = stack.getItem() instanceof io.github.hiroaaaa.ballsports.sport.pingpong.item.PingPongPaddleItem;
		boolean holdingBadminton = stack.getItem() instanceof io.github.hiroaaaa.ballsports.sport.badminton.item.BadmintonRacketItem;
		if (!holdingPingPong && !holdingBadminton) {
			return;
		}
		if (holdingPingPong) {
			BallSportsClient.onAttackPressed();
		}
		// 取消原版攻击：不做攻击判定、不播原版挥手动画。返回 false 表示"这一下没有攻击"。
		cir.setReturnValue(false);
		cir.cancel();
	}

	/**
	 * 手持球拍时禁止破坏方块（避免蓄力挥拍误伤球台）。
	 *
	 * <p>仅取消 {@code doAttack()} 无法阻止持续挖掘进度：原版在按住左键时由
	 * {@code handleBlockBreaking(true)} 每 tick 推进 {@code updateBlockBreakingProgress}。</p>
	 *
	 * <p>{@code handleBlockBreaking(false)} 为松手清理分支（重置 {@code attackCooldown} 并调用
	 * {@code cancelBlockBreaking()}），必须放行以免卡住挖掘状态；{@code true} 分支则取消并清除进度。</p>
	 */
	@Inject(method = "doItemUse", at = @At("HEAD"), cancellable = true)
	private void ballsports$onMahjongItemUse(CallbackInfo ci) {
		MinecraftClient client = (MinecraftClient) (Object) this;
		if (io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClient.tryConsumeUse(client)
				|| io.github.hiroaaaa.ballsports.card.client.AirClient.menu(client) || VolleyClient.use(client) || BattingClient.use(client)
				|| io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerClient.use(client)
				|| io.github.hiroaaaa.ballsports.sport.hockey.client.HockeyClient.use(client)
				|| BilliardsAimController.tryConsumeRightClick(client)
				|| io.github.hiroaaaa.ballsports.mahjong.client.MahjongCrosshairController.tryConsumeRightClick(client)
				|| io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiCrosshairController.tryConsumeRightClick(client)) {
			ci.cancel();
		}
	}

	@Inject(method = "setScreen", at = @At("HEAD"))
	private void ballsports$discardMachineRequest(net.minecraft.client.gui.screen.Screen screen, CallbackInfo ci) {
		if (screen != null) io.github.hiroaaaa.ballsports.sport.baseball.client.PitchingScreen.cancelRequest();
	}

	@Inject(method = "openGameMenu", at = @At("HEAD"), cancellable = true)
	private void ballsports$onOpenGameMenu(boolean pauseOnly, CallbackInfo ci) {
		MinecraftClient client = (MinecraftClient) (Object) this;
		if (client.currentScreen == null && client.player != null
				&& io.github.hiroaaaa.ballsports.sport.billiards.item.BilliardsCueItem.isHoldingCue(client.player)
				&& BilliardsAimController.tryConsumeEscape(client)) {
			ci.cancel();
		}
	}

	@Inject(method = "handleBlockBreaking", at = @At("HEAD"), cancellable = true)
	private void ballsports$blockBreaking(boolean breaking, CallbackInfo ci) {
		if (breaking && (io.github.hiroaaaa.ballsports.card.client.AirClient.seated((MinecraftClient)(Object)this)!=null || VolleyClient.active() || BattingClient.active()
				|| io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerClient.active((MinecraftClient)(Object)this)
				|| io.github.hiroaaaa.ballsports.sport.hockey.client.HockeyClient.isHoldingStick((MinecraftClient)(Object)this)
				|| io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClient.isInActiveMatch((MinecraftClient)(Object)this))) {
			ci.cancel();
			return;
		}
		if (!breaking) {
			return;
		}
		MinecraftClient client = (MinecraftClient) (Object) this;
		if (client.player == null || client.interactionManager == null) {
			return;
		}
		if (!io.github.hiroaaaa.ballsports.sport.pingpong.item.PingPongPaddleItem.isHoldingAnyPaddle(client.player)
				&& !io.github.hiroaaaa.ballsports.sport.badminton.item.BadmintonRacketItem.isHoldingAnyRacket(client.player)
				&& !BilliardsCueItem.isHoldingCue(client.player)) {
			return;
		}
		// 清掉可能残留的挖掘进度（cancelBlockBreaking 只在真在挖时发包，不会每 tick 刷包）
		client.interactionManager.cancelBlockBreaking();
		ci.cancel();
	}
}
