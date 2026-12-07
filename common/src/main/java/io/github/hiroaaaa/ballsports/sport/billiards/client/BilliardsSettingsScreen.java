package io.github.hiroaaaa.ballsports.sport.billiards.client;

import io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.List;

/**
 * Ctrl + ] -> Sports -> Billiards settings screen:
 * exposes the default-off aim guide toggle and bridge stance control summary.
 */
public class BilliardsSettingsScreen extends Screen {

	private final Screen parent;
	private int panelW;
	private int panelH;
	private int panelLeft;
	private int panelTop;
	private int cardTop;
	private int cardBottom;
	private ButtonWidget aimGuideToggleBtn;

	public BilliardsSettingsScreen(Screen parent) {
		super(Text.translatable("gui.ballsports.settings.sport_title.billiards"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		this.panelW = Math.min(316, Math.max(252, this.width - 16));
		this.panelH = Math.min(238, Math.max(194, this.height - 10));
		this.panelLeft = (this.width - this.panelW) / 2;
		this.panelTop = Math.max(5, (this.height - this.panelH) / 2);
		this.cardTop = this.panelTop + 34;
		this.cardBottom = this.panelTop + this.panelH - 30;

		this.aimGuideToggleBtn = this.addDrawableChild(ButtonWidget.builder(Text.empty(), b -> {
			BallSportsClientSettings.toggleBilliardsAimGuideEnabled();
			refreshLabels();
		}).dimensions(this.panelLeft + this.panelW - 116, this.cardTop + 10, 96, 18).build());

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

		int ry = this.cardTop + 10;
		boolean hover = mouseX >= left + 16 && mouseX <= left + this.panelW - 16
				&& mouseY >= ry - 2 && mouseY <= ry + 20;
		context.fill(left + 16, ry - 2, left + this.panelW - 16, ry + 20, hover ? 0x552B3548 : 0x331D2432);
		context.fill(left + 16, ry - 2, left + 19, ry + 20, 0xFF22C55E);
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		super.render(context, mouseX, mouseY, delta);
		int left = this.panelLeft;
		int top = this.panelTop;
		context.drawCenteredTextWithShadow(this.textRenderer, this.title, left + this.panelW / 2, top + 10, 0xFFFFFF);

		int ry = this.cardTop + 10;
		context.drawTextWithShadow(this.textRenderer,
				Text.translatable("gui.ballsports.settings.label.billiards_aim_guide"),
				left + 24, ry + 5, 0xFFE6ECF5);

		int infoY = this.cardTop + 42;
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
				&& mouseY >= ry - 2 && mouseY <= ry + 20) {
			List<OrderedText> tip = this.textRenderer.wrapLines(
					Text.translatable("gui.ballsports.settings.tip.billiards_aim_guide"), 195);
			context.drawOrderedTooltip(this.textRenderer, tip, mouseX, mouseY);
		}
	}
}
