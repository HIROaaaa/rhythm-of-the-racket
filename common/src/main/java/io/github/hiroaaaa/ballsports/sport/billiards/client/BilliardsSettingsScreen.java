package io.github.hiroaaaa.ballsports.sport.billiards.client;

import io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlockEntity;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableCoords;
import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsMaidStateLogic;
import io.github.hiroaaaa.ballsports.sport.billiards.network.BilliardsNetwork;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;

import java.util.List;

/**
 * Billiards settings screen (opened via table right-click or Ctrl + ] -> Sports -> Billiards):
 * exposes the default-off aim guide toggle, 5-tier maid difficulty selector synced to the table,
 * and bridge stance / interaction controls summary.
 */
public class BilliardsSettingsScreen extends Screen {

	private final Screen parent;
	private BlockPos targetTablePos;
	private int maidDifficulty;
	private int panelW;
	private int panelH;
	private int panelLeft;
	private int panelTop;
	private int cardTop;
	private int cardBottom;
	private ButtonWidget aimGuideToggleBtn;
	private ButtonWidget maidDifficultyBtn;

	public BilliardsSettingsScreen(Screen parent) {
		this(parent, null, -1);
	}

	public BilliardsSettingsScreen(Screen parent, BlockPos tablePos, int initialMaidDifficulty) {
		super(Text.translatable("gui.ballsports.settings.sport_title.billiards"));
		this.parent = parent;
		this.targetTablePos = tablePos;
		this.maidDifficulty = initialMaidDifficulty >= 0
				? BilliardsMaidStateLogic.clampMaidDifficulty(initialMaidDifficulty)
				: BallSportsClientSettings.getBilliardsMaidDifficulty();
	}

	@Override
	protected void init() {
		if (this.targetTablePos == null && this.client != null && this.client.world != null && this.client.player != null) {
			BilliardsTableBlockEntity nearby = BilliardsTableCoords.findNearestTable(
					this.client.world, this.client.player.getPos(), 8.0);
			if (nearby != null) {
				this.targetTablePos = nearby.getPos();
				this.maidDifficulty = BilliardsMaidStateLogic.clampMaidDifficulty(nearby.getMaidDifficulty());
			}
		}

		this.panelW = Math.min(324, Math.max(258, this.width - 16));
		this.panelH = Math.min(258, Math.max(210, this.height - 10));
		this.panelLeft = (this.width - this.panelW) / 2;
		this.panelTop = Math.max(5, (this.height - this.panelH) / 2);
		this.cardTop = this.panelTop + 34;
		this.cardBottom = this.panelTop + this.panelH - 30;

		this.aimGuideToggleBtn = this.addDrawableChild(ButtonWidget.builder(Text.empty(), b -> {
			BallSportsClientSettings.toggleBilliardsAimGuideEnabled();
			refreshLabels();
		}).dimensions(this.panelLeft + this.panelW - 116, this.cardTop + 10, 96, 18).build());

		this.maidDifficultyBtn = this.addDrawableChild(ButtonWidget.builder(Text.empty(), b -> {
			this.maidDifficulty = BilliardsMaidStateLogic.nextMaidDifficulty(this.maidDifficulty);
			BallSportsClientSettings.setBilliardsMaidDifficulty(this.maidDifficulty);
			MinecraftClient mc = this.client;
			if (this.targetTablePos != null && mc != null && mc.getNetworkHandler() != null) {
				BilliardsNetwork.sendTableSettings(this.targetTablePos, this.maidDifficulty);
			}
			refreshLabels();
		}).dimensions(this.panelLeft + this.panelW - 116, this.cardTop + 34, 96, 18).build());

		this.addDrawableChild(ButtonWidget.builder(Text.translatable("gui.done"), b -> close())
				.dimensions(this.panelLeft + this.panelW / 2 - 55, this.panelTop + this.panelH - 24, 110, 18)
				.build());

		refreshLabels();
	}

	private void refreshLabels() {
		boolean enabled = BallSportsClientSettings.isBilliardsAimGuideEnabled();
		this.aimGuideToggleBtn.setMessage(
				Text.translatable(enabled ? "hud.ballsports.short.on" : "hud.ballsports.short.off")
						.formatted(enabled ? Formatting.GREEN : Formatting.RED));

		Formatting diffColor;
		switch (this.maidDifficulty) {
			case 0:
				diffColor = Formatting.GREEN;
				break;
			case 2:
				diffColor = Formatting.GOLD;
				break;
			case 3:
				diffColor = Formatting.RED;
				break;
			case 4:
				diffColor = Formatting.LIGHT_PURPLE;
				break;
			case 1:
			default:
				diffColor = Formatting.AQUA;
				break;
		}
		this.maidDifficultyBtn.setMessage(
				Text.translatable(BilliardsMaidStateLogic.maidDifficultyLangKey(this.maidDifficulty))
						.formatted(diffColor, Formatting.BOLD));
	}

	@Override
	public void close() {
		if (this.client != null) {
			this.client.setScreen(this.parent);
		}
	}

	@Override
	public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
		super.renderBackground(context, mouseX, mouseY, delta);
		int left = this.panelLeft;
		int top = this.panelTop;
		context.fill(left, top, left + this.panelW, top + this.panelH, 0xEE161922);
		context.drawBorder(left, top, this.panelW, this.panelH, 0xFF4F5A6E);

		context.fill(left + 12, this.cardTop, left + this.panelW - 12, this.cardBottom, 0xCC11151E);
		context.drawBorder(left + 12, this.cardTop, this.panelW - 24, this.cardBottom - this.cardTop, 0xFF394254);

		int ry1 = this.cardTop + 10;
		boolean hover1 = mouseX >= left + 16 && mouseX <= left + this.panelW - 16
				&& mouseY >= ry1 - 2 && mouseY <= ry1 + 20;
		context.fill(left + 16, ry1 - 2, left + this.panelW - 16, ry1 + 20, hover1 ? 0x552B3548 : 0x331D2432);
		context.fill(left + 16, ry1 - 2, left + 19, ry1 + 20, 0xFF22C55E);

		int ry2 = this.cardTop + 34;
		boolean hover2 = mouseX >= left + 16 && mouseX <= left + this.panelW - 16
				&& mouseY >= ry2 - 2 && mouseY <= ry2 + 20;
		context.fill(left + 16, ry2 - 2, left + this.panelW - 16, ry2 + 20, hover2 ? 0x552B3548 : 0x331D2432);
		context.fill(left + 16, ry2 - 2, left + 19, ry2 + 20, 0xFFF59E0B);
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		super.render(context, mouseX, mouseY, delta);
		int left = this.panelLeft;
		int top = this.panelTop;
		context.drawCenteredTextWithShadow(this.textRenderer, this.title, left + this.panelW / 2, top + 10, 0xFFFFFF);

		int ry1 = this.cardTop + 10;
		context.drawTextWithShadow(this.textRenderer,
				Text.translatable("gui.ballsports.settings.label.billiards_aim_guide"),
				left + 24, ry1 + 5, 0xFFE6ECF5);

		int ry2 = this.cardTop + 34;
		context.drawTextWithShadow(this.textRenderer,
				Text.translatable("gui.ballsports.settings.label.billiards_maid_difficulty"),
				left + 24, ry2 + 5, 0xFFE6ECF5);

		int infoY = this.cardTop + 64;
		context.drawTextWithShadow(this.textRenderer,
				Text.translatable("gui.ballsports.settings.billiards.controls_title").formatted(Formatting.AQUA, Formatting.BOLD),
				left + 20, infoY, 0xFFFFFF);
		List<OrderedText> lines = this.textRenderer.wrapLines(
				Text.translatable("gui.ballsports.settings.billiards.controls_body").formatted(Formatting.GRAY),
				this.panelW - 40);
		for (int i = 0; i < lines.size(); i++) {
			int ly = infoY + 14 + i * 11;
			if (ly + 10 <= this.cardBottom - 4) {
				context.drawTextWithShadow(this.textRenderer, lines.get(i), left + 20, ly, 0xFFFFFF);
			}
		}

		if (mouseX >= left + 16 && mouseX <= left + this.panelW - 16
				&& mouseY >= ry1 - 2 && mouseY <= ry1 + 20) {
			List<OrderedText> tip = this.textRenderer.wrapLines(
					Text.translatable("gui.ballsports.settings.tip.billiards_aim_guide"), 205);
			context.drawOrderedTooltip(this.textRenderer, tip, mouseX, mouseY);
		} else if (mouseX >= left + 16 && mouseX <= left + this.panelW - 16
				&& mouseY >= ry2 - 2 && mouseY <= ry2 + 20) {
			List<OrderedText> tip = this.textRenderer.wrapLines(
					Text.translatable("gui.ballsports.settings.tip.billiards_maid_difficulty"), 205);
			context.drawOrderedTooltip(this.textRenderer, tip, mouseX, mouseY);
		}
	}
}
