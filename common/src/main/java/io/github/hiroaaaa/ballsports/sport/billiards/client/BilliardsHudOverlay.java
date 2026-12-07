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
 * shows match status, cue mode (standard vs rest cue), power gauge, English spin target, and controls.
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

		// Top compact status pill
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
		int pct = Math.max(8, Math.min(100, (int) Math.round(pwr * 100.0)));
		boolean guideOn = BallSportsClientSettings.isBilliardsAimGuideEnabled();

		int barW = 148;
		int barX = cx - barW / 2;
		int barY = baseBottom - 20;
		context.fill(barX - 4, barY - 15, barX + barW + 4, barY + 21, 0xCC0E141E);
		context.drawBorder(barX - 4, barY - 15, barW + 8, 36, rest ? 0xFFE3B23C : 0xFF38BDF8);

		Text cueLabel = Text.translatable(
				rest ? "hud.ballsports.billiards.cue_rest" : "hud.ballsports.billiards.cue_standard",
				pct).formatted(rest ? Formatting.GOLD : Formatting.AQUA);
		context.drawTextWithShadow(client.textRenderer, cueLabel, barX, barY - 11, 0xFFFFFFFF);

		Text guideBadge = Text.translatable(
				guideOn ? "hud.ballsports.billiards.guide_on" : "hud.ballsports.billiards.guide_off")
				.formatted(guideOn ? Formatting.GREEN : Formatting.GRAY);
		int gw = client.textRenderer.getWidth(guideBadge);
		context.drawTextWithShadow(client.textRenderer, guideBadge, barX + barW - gw - 20, barY - 11, 0xFFFFFFFF);

		// Power gauge track
		int trackW = barW - 22;
		context.fill(barX, barY, barX + trackW, barY + 6, 0xFF1E293B);
		int fillW = Math.max(2, (int) Math.round(trackW * pwr));
		int barCol = pwr >= 0.80 ? 0xFFEF4444 : (pwr >= 0.50 ? 0xFFF59E0B : 0xFF22C55E);
		context.fill(barX, barY, barX + fillW, barY + 6, barCol);
		context.drawBorder(barX, barY, trackW, 6, 0x88FFFFFF);

		// Mini cue ball English contact indicator on the right
		int ballBoxX = barX + trackW + 6;
		int ballBoxY = barY - 8;
		context.fill(ballBoxX, ballBoxY, ballBoxX + 14, ballBoxY + 14, 0xFFF4F1E8);
		context.drawBorder(ballBoxX, ballBoxY, 14, 14, 0xFF475569);
		int dotX = ballBoxX + 6 + (int) Math.round(BilliardsAimController.getTipX() * 5.0);
		int dotY = ballBoxY + 6 - (int) Math.round(BilliardsAimController.getTipY() * 5.0);
		context.fill(dotX, dotY, dotX + 2, dotY + 2, 0xFFDC2626);

		Text controls = Text.translatable("hud.ballsports.billiards.controls").formatted(Formatting.GRAY);
		context.drawCenteredTextWithShadow(client.textRenderer, controls, cx, barY + 9, 0xFFFFFFFF);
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
