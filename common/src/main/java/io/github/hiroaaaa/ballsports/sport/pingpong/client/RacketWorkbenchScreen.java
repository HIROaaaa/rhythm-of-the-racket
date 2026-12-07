package io.github.hiroaaaa.ballsports.sport.pingpong.client;

import io.github.hiroaaaa.ballsports.sport.pingpong.equipment.PaddleConfig;
import io.github.hiroaaaa.ballsports.sport.pingpong.equipment.RacketWorkbenchAssembler;
import io.github.hiroaaaa.ballsports.sport.pingpong.equipment.RacketWorkbenchScreenHandler;
import io.github.hiroaaaa.ballsports.sport.pingpong.item.CustomPingPongPaddleItem;
import io.github.hiroaaaa.ballsports.sport.pingpong.physics.PaddlePhysicsProfile;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.List;

/**
 * Client GUI for {@code ballsports:racket_workbench}:
 * Left panel hosts Base / Red Forehand / Black Backhand / Output slots;
 * Right panel renders real-time paddle configuration and physics profile preview.
 */
public class RacketWorkbenchScreen extends HandledScreen<RacketWorkbenchScreenHandler> {

	private static final int COL_BG_OUTER = 0xFF2B2118;
	private static final int COL_BG_INNER = 0xFFD9CBB3;
	private static final int COL_PANEL_BG = 0xFF262D3B;
	private static final int COL_PANEL_BORDER = 0xFF475569;
	private static final int COL_TEXT_DARK = 0xFF2B2118;
	private static final int COL_TEXT_MUTED = 0xFF5D4C3C;

	public RacketWorkbenchScreen(RacketWorkbenchScreenHandler handler, PlayerInventory inventory, Text title) {
		super(handler, inventory, title);
		this.backgroundWidth = 256;
		this.backgroundHeight = 196;
		this.titleX = 12;
		this.titleY = 7;
		this.playerInventoryTitleX = 47;
		this.playerInventoryTitleY = 99;
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		this.renderBackground(context);
		super.render(context, mouseX, mouseY, delta);
		this.drawMouseoverTooltip(context, mouseX, mouseY);
	}

	@Override
	protected void drawBackground(DrawContext context, float delta, int mouseX, int mouseY) {
		int left = this.x;
		int top = this.y;

		// Outer wood/parchment window frame
		context.fill(left, top, left + this.backgroundWidth, top + this.backgroundHeight, COL_BG_OUTER);
		context.fill(left + 2, top + 2, left + this.backgroundWidth - 2, top + this.backgroundHeight - 2, COL_BG_INNER);
		context.drawBorder(left + 3, top + 3, this.backgroundWidth - 6, this.backgroundHeight - 6, 0xFF8C7454);

		// Left crafting zone card
		context.fill(left + 10, top + 19, left + 134, top + 95, 0xFFE6DAC3);
		context.drawBorder(left + 10, top + 19, 124, 76, 0xFFA28B6B);

		RacketWorkbenchAssembler.AssemblyPlan plan = this.handler.getPreviewPlan();
		boolean hasOutput = plan != null;

		// Connecting craft lines (Base & Rubbers -> Output)
		int lineCol = hasOutput ? 0xFFB8860B : 0xFF8B7D6B;
		context.fill(left + 40, top + 55, left + 82, top + 57, lineCol);
		context.fill(left + 66, top + 44, left + 68, top + 69, lineCol);
		context.fill(left + 82, top + 55, left + 100, top + 57, lineCol);
		drawScaledText(context, Text.literal("=>").formatted(Formatting.BOLD),
				left + 85, top + 45, 0.85F, hasOutput ? 0xFFB85D19 : 0xFF7A6E5D);

		// Workbench slots: Base (22,48), Forehand (58,26), Backhand (58,70), Output (104,48)
		drawWorkbenchSlot(context, left + 22, top + 48, 0xFF9C6B30);
		drawWorkbenchSlot(context, left + 58, top + 26, 0xFFC93B3B);
		drawWorkbenchSlot(context, left + 58, top + 70, 0xFF333B48);
		drawWorkbenchSlot(context, left + 104, top + 48, hasOutput ? 0xFFD4A017 : 0xFF7D705F);

		drawScaledText(context, Text.translatable("gui.ballsports.workbench.slot.base"),
				left + 15, top + 68, 0.68F, COL_TEXT_MUTED);
		drawScaledText(context, Text.translatable("gui.ballsports.workbench.slot.forehand"),
				left + 78, top + 29, 0.68F, 0xFFA82020);
		drawScaledText(context, Text.translatable("gui.ballsports.workbench.slot.backhand"),
				left + 78, top + 73, 0.68F, 0xFF28303D);

		// Right live stat preview card
		int px = left + 138;
		int py = top + 19;
		int pw = 108;
		int ph = 76;
		context.fill(px, py, px + pw, py + ph, COL_PANEL_BG);
		context.drawBorder(px, py, pw, ph, COL_PANEL_BORDER);
		drawPreviewPanel(context, px + 5, py + 4, pw - 10, plan);

		// Player inventory & hotbar slots
		for (int row = 0; row < 3; row++) {
			for (int col = 0; col < 9; col++) {
				drawInventorySlot(context, left + 47 + col * 18, top + 110 + row * 18);
			}
		}
		for (int col = 0; col < 9; col++) {
			drawInventorySlot(context, left + 47 + col * 18, top + 168);
		}
	}

	@Override
	protected void drawForeground(DrawContext context, int mouseX, int mouseY) {
		context.drawText(this.textRenderer, this.title, this.titleX, this.titleY, COL_TEXT_DARK, false);
		context.drawText(this.textRenderer, this.playerInventoryTitle,
				this.playerInventoryTitleX, this.playerInventoryTitleY, COL_TEXT_DARK, false);
	}

	private void drawPreviewPanel(DrawContext context, int x, int y, int w,
								  RacketWorkbenchAssembler.AssemblyPlan plan) {
		if (plan == null) {
			ItemStack base = this.handler.getBaseStack();
			if (!base.isEmpty() && base.getItem() instanceof CustomPingPongPaddleItem) {
				PaddleConfig cur = CustomPingPongPaddleItem.getConfig(base);
				y = drawScaledText(context,
						Text.translatable("gui.ballsports.workbench.preview.current").formatted(Formatting.GOLD),
						x, y, 0.76F, 0xFFFFD166);
				y = drawScaledText(context, Text.translatable(cur.blade().translationKey),
						x, y + 2, 0.72F, 0xFFE2E8F0);
				y = drawFaceSwatchLine(context, x, y + 3, 0xFFE03131, Text.translatable(cur.forehandRubber().translationKey));
				y = drawFaceSwatchLine(context, x, y + 2, 0xFF1F242D, Text.translatable(cur.backhandRubber().translationKey));
				drawWrappedScaled(context, x, y + 5, w,
						Text.translatable("gui.ballsports.workbench.hint.rerubber"), 0.68F, 0xFF94A3B8);
			} else if (!base.isEmpty()) {
				y = drawScaledText(context,
						Text.translatable("gui.ballsports.workbench.preview.ready_base").formatted(Formatting.AQUA),
						x, y, 0.76F, 0xFF7DD3FC);
				drawWrappedScaled(context, x, y + 5, w,
						Text.translatable("gui.ballsports.workbench.hint.add_rubber"), 0.72F, 0xFFCBD5E1);
			} else {
				y = drawScaledText(context,
						Text.translatable("gui.ballsports.workbench.preview.title").formatted(Formatting.GOLD),
						x, y, 0.78F, 0xFFFFD166);
				y = drawWrappedScaled(context, x, y + 4, w,
						Text.translatable("gui.ballsports.workbench.hint.step1"), 0.68F, 0xFFCBD5E1);
				y = drawWrappedScaled(context, x, y + 3, w,
						Text.translatable("gui.ballsports.workbench.hint.step2"), 0.68F, 0xFFCBD5E1);
				drawWrappedScaled(context, x, y + 3, w,
						Text.translatable("gui.ballsports.workbench.hint.step3"), 0.68F, 0xFF94A3B8);
			}
			return;
		}

		PaddleConfig cfg = plan.resultConfig();
		y = drawScaledText(context,
				Text.translatable(plan.mode().translationKey).formatted(Formatting.GOLD),
				x, y, 0.74F, 0xFFFFD166);
		y = drawScaledText(context, Text.translatable(cfg.blade().translationKey),
				x, y + 1, 0.72F, 0xFFF8FAFC);

		y = drawFaceSwatchLine(context, x, y + 2, 0xFFE03131, Text.translatable(cfg.forehandRubber().translationKey));
		y = drawFaceSwatchLine(context, x, y + 1, 0xFF1A1E26, Text.translatable(cfg.backhandRubber().translationKey));

		PaddlePhysicsProfile fhProf = cfg.resolveProfileForHand(false, 0.55, false, false, false, false, false, 0.35);
		PaddlePhysicsProfile bhProf = cfg.resolveProfileForHand(true, 0.55, false, false, false, false, false, 0.35);

		if (cfg.forehandRubber() == cfg.backhandRubber()) {
			y += 2;
			y = drawStatBar(context, x, y, w, "gui.ballsports.workbench.stat.speed",
					Math.round(fhProf.speedMul() * 100.0), 0xFF38BDF8);
			y = drawStatBar(context, x, y + 1, w, "gui.ballsports.workbench.stat.spin",
					Math.round(fhProf.spinGenMul() * 100.0), 0xFFF472B6);
			y = drawStatBar(context, x, y + 1, w, "gui.ballsports.workbench.stat.eat",
					Math.round(fhProf.spinSensitivity() * 100.0), 0xFFFBBF24);
			drawStatBar(context, x, y + 1, w, "gui.ballsports.workbench.stat.reach",
					Math.round(fhProf.hitRadiusMul() * 100.0), 0xFF4ADE80);
		} else {
			y += 2;
			y = drawScaledText(context,
					Text.translatable("gui.ballsports.workbench.stat.face_fh",
							Math.round(fhProf.speedMul() * 100.0),
							Math.round(fhProf.spinGenMul() * 100.0),
							Math.round(fhProf.spinSensitivity() * 100.0)),
					x, y, 0.68F, 0xFFFCA5A5);
			y = drawScaledText(context,
					Text.translatable("gui.ballsports.workbench.stat.face_bh",
							Math.round(bhProf.speedMul() * 100.0),
							Math.round(bhProf.spinGenMul() * 100.0),
							Math.round(bhProf.spinSensitivity() * 100.0)),
					x, y + 2, 0.68F, 0xFFCBD5E1);

			double maxRev = Math.max(-fhProf.spinReverseFactor(), -bhProf.spinReverseFactor());
			double maxWob = Math.max(fhProf.wobbleOut(), bhProf.wobbleOut());
			double maxSink = Math.max(fhProf.sinkBiasOut(), bhProf.sinkBiasOut());
			double maxDamp = Math.max(fhProf.incomingSpeedDamping(), bhProf.incomingSpeedDamping());
			y = drawScaledText(context,
					Text.translatable("gui.ballsports.workbench.stat.reach_line",
							Math.round(fhProf.hitRadiusMul() * 100.0)),
					x, y + 2, 0.68F, 0xFF86EFAC);
			if (maxRev >= 0.15 || maxWob >= 0.015 || maxSink >= 0.04 || maxDamp >= 0.12) {
				drawScaledText(context,
						Text.translatable("gui.ballsports.workbench.stat.traits",
								Math.round(maxRev * 100.0),
								Math.round(maxDamp * 100.0),
								Math.round(maxWob * 1000.0),
								Math.round(maxSink * 100.0)),
						x, y + 2, 0.65F, 0xFFD8B4FE);
			}
		}
	}

	private int drawFaceSwatchLine(DrawContext context, int x, int y, int swatchColor, Text label) {
		context.fill(x, y + 1, x + 5, y + 6, swatchColor);
		context.drawBorder(x, y + 1, 5, 5, 0xFF94A3B8);
		return drawScaledText(context, label, x + 8, y, 0.70F, 0xFFE2E8F0);
	}

	private int drawStatBar(DrawContext context, int x, int y, int w, String key, long pct, int barColor) {
		drawScaledText(context, Text.translatable(key, pct), x, y, 0.66F, 0xFFE2E8F0);
		int barX = x + 46;
		int barW = Math.max(16, w - 46);
		context.fill(barX, y + 2, barX + barW, y + 5, 0xFF111827);
		int fillW = Math.max(2, Math.min(barW, (int) Math.round(barW * (pct / 160.0))));
		context.fill(barX, y + 2, barX + fillW, y + 5, barColor);
		return y + 7;
	}

	private void drawWorkbenchSlot(DrawContext context, int slotX, int slotY, int accentBorder) {
		context.fill(slotX - 1, slotY - 1, slotX + 17, slotY + 17, 0xFF9A8B76);
		context.fill(slotX, slotY, slotX + 16, slotY + 16, 0xFFB8AA95);
		context.drawBorder(slotX - 1, slotY - 1, 18, 18, accentBorder);
	}

	private void drawInventorySlot(DrawContext context, int slotX, int slotY) {
		context.fill(slotX - 1, slotY - 1, slotX + 17, slotY + 17, 0xFF8B7D6B);
		context.fill(slotX, slotY, slotX + 16, slotY + 16, 0xFFC2B59E);
	}

	private int drawScaledText(DrawContext context, Text text, int x, int y, float scale, int color) {
		MatrixStack matrices = context.getMatrices();
		matrices.push();
		matrices.translate(x, y, 0.0F);
		matrices.scale(scale, scale, 1.0F);
		context.drawText(this.textRenderer, text, 0, 0, color, false);
		matrices.pop();
		return y + Math.round(this.textRenderer.fontHeight * scale);
	}

	private int drawWrappedScaled(DrawContext context, int x, int y, int maxW, Text text, float scale, int color) {
		int unscaledW = Math.max(20, Math.round(maxW / scale));
		List<OrderedText> lines = this.textRenderer.wrapLines(text, unscaledW);
		int step = Math.max(6, Math.round((this.textRenderer.fontHeight + 1.0F) * scale));
		MatrixStack matrices = context.getMatrices();
		for (int i = 0; i < lines.size(); i++) {
			matrices.push();
			matrices.translate(x, y + i * step, 0.0F);
			matrices.scale(scale, scale, 1.0F);
			context.drawText(this.textRenderer, lines.get(i), 0, 0, color, false);
			matrices.pop();
		}
		return y + lines.size() * step;
	}
}
