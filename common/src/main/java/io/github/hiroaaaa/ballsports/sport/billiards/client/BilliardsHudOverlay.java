package io.github.hiroaaaa.ballsports.sport.billiards.client;

import io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlockEntity;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine;
import io.github.hiroaaaa.ballsports.sport.billiards.item.BilliardsCueItem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/**
 * Clean billiards HUD rendered when holding a cue near a billiards table or in bridge stance:
 * displays match status, cue mode, power bar, enlarged cue-ball English disc, and separated controls.
 */
public final class BilliardsHudOverlay {

	private BilliardsHudOverlay() {
	}

	public static void render(DrawContext context, float tickDelta) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client == null || client.player == null || client.world == null || client.options.hudHidden) {
			return;
		}
		boolean inStance = BilliardsAimController.isInStance();
		boolean holdingCue = BilliardsCueItem.isHoldingCue(client.player);
		if (!inStance && !holdingCue) {
			return;
		}
		BilliardsTableBlockEntity table = BilliardsAimController.resolveTargetTable(client, 5.2);
		if (table == null) {
			return;
		}

		int sw = client.getWindow().getScaledWidth();
		int sh = client.getWindow().getScaledHeight();
		int cx = sw / 2;

		EightBallRuleEngine rules = table.getRuleEngine();
		Text status = buildStatusText(table, rules);
		int statusW = client.textRenderer.getWidth(status) + 14;
		context.fill(cx - statusW / 2, 26, cx + statusW / 2, 39, 0xCC0D131D);
		context.drawBorder(cx - statusW / 2, 26, statusW, 13, 0xFF2D5E4A);
		context.drawCenteredTextWithShadow(client.textRenderer, status, cx, 29, 0xFFFFFFFF);

		boolean hasArmor = client.player.getArmor() > 0;
		int baseBottom = sh - (hasArmor ? 54 : 44);
		if (!inStance) {
			Text prompt = rules.phase() == EightBallRuleEngine.MatchPhase.BALL_IN_HAND
					? Text.translatable("hud.ballsports.billiards.prompt.ball_in_hand").formatted(Formatting.GOLD)
					: Text.translatable("hud.ballsports.billiards.prompt.right_click").formatted(Formatting.AQUA);
			context.drawCenteredTextWithShadow(client.textRenderer, prompt, cx, baseBottom - 12, 0xFFFFFFFF);
			return;
		}

		boolean rest = BilliardsAimController.isUsingRestCue();
		double pwr = BilliardsAimController.getPower();
		double tipX = BilliardsAimController.getTipX();
		double tipY = BilliardsAimController.getTipY();
		int pct = Math.max(8, Math.min(100, (int) Math.round(pwr * 100.0)));
		boolean guideOn = BallSportsClientSettings.isBilliardsAimGuideEnabled();

		int barW = 166;
		int barX = cx - barW / 2;
		int barY = baseBottom - 24;
		context.fill(barX - 5, barY - 16, barX + barW + 5, barY + 23, 0xCC0E141E);
		context.drawBorder(barX - 5, barY - 16, barW + 10, 39, rest ? 0xFFE3B23C : 0xFF38BDF8);

		Text cueLabel = Text.translatable(
				rest ? "hud.ballsports.billiards.cue_rest" : "hud.ballsports.billiards.cue_standard",
				pct).formatted(rest ? Formatting.GOLD : Formatting.AQUA);
		context.drawTextWithShadow(client.textRenderer, cueLabel, barX, barY - 12, 0xFFFFFFFF);

		Text guideBadge = Text.translatable(
				guideOn ? "hud.ballsports.billiards.guide_on" : "hud.ballsports.billiards.guide_off")
				.formatted(guideOn ? Formatting.GREEN : Formatting.GRAY);
		int gw = client.textRenderer.getWidth(guideBadge);
		context.drawTextWithShadow(client.textRenderer, guideBadge, barX + barW - gw - 28, barY - 12, 0xFFFFFFFF);

		// Power bar
		int trackW = barW - 30;
		context.fill(barX, barY - 1, barX + trackW, barY + 5, 0xFF1E293B);
		int fillW = Math.max(2, (int) Math.round(trackW * pwr));
		int barCol = pwr >= 0.80 ? 0xFFEF4444 : (pwr >= 0.50 ? 0xFFF59E0B : 0xFF22C55E);
		context.fill(barX, barY - 1, barX + fillW, barY + 5, barCol);
		context.drawBorder(barX, barY - 1, trackW, 6, 0x88FFFFFF);

		// Enlarged 22x22 cue-ball English disc with crosshair & contact dot
		int ballSize = 22;
		int ballBoxX = barX + barW - ballSize;
		int ballBoxY = barY - 14;
		context.fill(ballBoxX, ballBoxY, ballBoxX + ballSize, ballBoxY + ballSize, 0xFFF5F3EB);
		context.drawBorder(ballBoxX, ballBoxY, ballSize, ballSize, 0xFF64748B);
		int centerPx = ballBoxX + ballSize / 2;
		int centerPy = ballBoxY + ballSize / 2;
		context.fill(centerPx, ballBoxY + 2, centerPx + 1, ballBoxY + ballSize - 2, 0x44334155);
		context.fill(ballBoxX + 2, centerPy, ballBoxX + ballSize - 2, centerPy + 1, 0x44334155);

		int dotX = centerPx + (int) Math.round(tipX * 8.0) - 1;
		int dotY = centerPy - (int) Math.round(tipY * 8.0) - 1;
		context.fill(dotX, dotY, dotX + 3, dotY + 3, 0xFFDC2626);

		Text tipLabel = describeTip(tipX, tipY);
		context.drawTextWithShadow(client.textRenderer, tipLabel, barX, barY + 9, 0xFFE2E8F0);

		Text controls = Text.translatable("hud.ballsports.billiards.controls").formatted(Formatting.GRAY);
		context.drawCenteredTextWithShadow(client.textRenderer, controls, cx, barY + 27, 0xFFFFFFFF);
	}

	private static Text describeTip(double tipX, double tipY) {
		if (Math.hypot(tipX, tipY) < 0.12) {
			return Text.translatable("hud.ballsports.billiards.tip.center").formatted(Formatting.WHITE);
		}
		if (Math.abs(tipY) >= Math.abs(tipX)) {
			return Text.translatable(tipY >= 0.0
					? "hud.ballsports.billiards.tip.follow"
					: "hud.ballsports.billiards.tip.draw").formatted(Formatting.AQUA);
		}
		return Text.translatable(tipX < 0.0
				? "hud.ballsports.billiards.tip.left"
				: "hud.ballsports.billiards.tip.right").formatted(Formatting.GOLD);
	}

	private static Text buildStatusText(BilliardsTableBlockEntity table, EightBallRuleEngine rules) {
		if (table.isShotInProgress()) {
			return Text.translatable("hud.ballsports.billiards.status.simulating").formatted(Formatting.YELLOW);
		}
		if (rules.phase() == EightBallRuleEngine.MatchPhase.FINISHED) {
			Text seat = Text.translatable(rules.winner() == EightBallRuleEngine.PlayerSeat.PLAYER_TWO
					? "message.ballsports.billiards.seat.p2"
					: "message.ballsports.billiards.seat.p1");
			return Text.translatable("hud.ballsports.billiards.status.winner", seat).formatted(Formatting.GOLD);
		}
		Text seat = Text.translatable(rules.currentShooter() == EightBallRuleEngine.PlayerSeat.PLAYER_TWO
				? "message.ballsports.billiards.seat.p2"
				: "message.ballsports.billiards.seat.p1");
		EightBallRuleEngine.BallGroup group = rules.groupOf(rules.currentShooter());
		String groupKey = group == EightBallRuleEngine.BallGroup.SOLIDS
				? "hud.ballsports.billiards.group.solids"
				: (group == EightBallRuleEngine.BallGroup.STRIPES
				? "hud.ballsports.billiards.group.stripes"
				: "hud.ballsports.billiards.group.open");
		if (rules.phase() == EightBallRuleEngine.MatchPhase.BALL_IN_HAND) {
			return Text.translatable("hud.ballsports.billiards.status.ball_in_hand", seat, Text.translatable(groupKey))
					.formatted(Formatting.GOLD);
		}
		return Text.translatable("hud.ballsports.billiards.status.turn",
				seat, Text.translatable(groupKey), table.activeBallCount()).formatted(Formatting.GREEN);
	}
}
