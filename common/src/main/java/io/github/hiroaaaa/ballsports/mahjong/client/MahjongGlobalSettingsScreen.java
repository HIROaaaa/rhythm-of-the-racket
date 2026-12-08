package io.github.hiroaaaa.ballsports.mahjong.client;

import io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings;
import io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig;
import io.github.hiroaaaa.ballsports.core.match.SportType;
import io.github.hiroaaaa.ballsports.core.net.ModNetworking;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRuleSettings;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Ctrl + ] 运动设置栏 -> 「麻将」全局设置页：
 * - 视觉风格与 BallSportsSettingsScreen / MahjongConfigScreen 完全统一；
 * - 清晰分区展示「客户端本地偏好（双列并排）」与「全局默认牌桌规则（对齐列表）」；
 * - 底部附简短同步生效说明与固定返回按钮，兼顾 720p / 1080p 与 GUI Scale 2/3/4 裁剪滚动。
 */
public class MahjongGlobalSettingsScreen extends Screen {

	private static final int DEFAULT_ROW_H = 25;

	private final Screen parent;
	private int scrollOffset = 0;
	private int maxScroll = 0;
	private int totalContentH = 0;

	private int panelW;
	private int panelH;
	private int panelLeft;
	private int panelTop;
	private int cardTop;
	private int cardBottom;

	private ButtonWidget vfxBtn;
	private ButtonWidget voiceBtn;
	private ButtonWidget scrollUpBtn;
	private ButtonWidget scrollDownBtn;

	private final List<GlobalRowDescriptor> defaultRows = new ArrayList<GlobalRowDescriptor>();
	private final List<ScrollWidget> scrollWidgets = new ArrayList<ScrollWidget>();
	private int clientSectionContentY = 0;
	private int clientRowContentY = 0;
	private int defaultSectionContentY = 0;

	private static final class GlobalRowDescriptor {
		final String labelKey;
		final String tipKey;
		final boolean isStepper;
		final Supplier<Text> badgeSupplier;
		final Runnable onAction;
		final Runnable onMinus;
		final Runnable onPlus;
		final BooleanSupplier canMinus;
		final BooleanSupplier canPlus;
		ButtonWidget singleBtn;
		ButtonWidget minusBtn;
		ButtonWidget centerBtn;
		ButtonWidget plusBtn;
		int contentY;
		boolean visible;

		GlobalRowDescriptor(String labelKey, String tipKey,
							Supplier<Text> badgeSupplier, Runnable onAction) {
			this(labelKey, tipKey, false, badgeSupplier, onAction, null, null, null, null);
		}

		GlobalRowDescriptor(String labelKey, String tipKey,
							Supplier<Text> badgeSupplier, Runnable onAction,
							Runnable onMinus, Runnable onPlus,
							BooleanSupplier canMinus, BooleanSupplier canPlus) {
			this(labelKey, tipKey, true, badgeSupplier, onAction, onMinus, onPlus, canMinus, canPlus);
		}

		private GlobalRowDescriptor(String labelKey, String tipKey, boolean isStepper,
									Supplier<Text> badgeSupplier, Runnable onAction,
									Runnable onMinus, Runnable onPlus,
									BooleanSupplier canMinus, BooleanSupplier canPlus) {
			this.labelKey = labelKey;
			this.tipKey = tipKey;
			this.isStepper = isStepper;
			this.badgeSupplier = badgeSupplier;
			this.onAction = onAction;
			this.onMinus = onMinus;
			this.onPlus = onPlus;
			this.canMinus = canMinus;
			this.canPlus = canPlus;
		}
	}

	private static final class ScrollWidget {
		final ClickableWidget widget;
		final int contentY;
		final int height;

		ScrollWidget(ClickableWidget widget, int contentY, int height) {
			this.widget = widget;
			this.contentY = contentY;
			this.height = height;
		}
	}

	public MahjongGlobalSettingsScreen(Screen parent) {
		super(Text.translatable("gui.ballsports.settings.sport_title.mahjong"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		this.defaultRows.clear();
		this.scrollWidgets.clear();

		this.panelW = Math.min(368, Math.max(288, this.width - 14));
		this.panelH = Math.min(268, Math.max(194, this.height - 10));
		this.panelLeft = (this.width - this.panelW) / 2;
		this.panelTop = Math.max(5, (this.height - this.panelH) / 2);

		this.cardTop = this.panelTop + 34;
		this.cardBottom = this.panelTop + this.panelH - 32;

		int innerLeft = this.panelLeft + 14;
		int innerW = this.panelW - 28;
		int colGap = 8;
		int colW = (innerW - colGap) / 2;
		int rightX = innerLeft + colW + colGap;

		int y = 5;
		// ---------- 1. 【客户端本地偏好（双列）】 ----------
		this.clientSectionContentY = y;
		y += 12;
		this.clientRowContentY = y;

		this.vfxBtn = addScrollWidget(ButtonWidget.builder(Text.empty(), b -> {
			BallSportsClientSettings.toggleMahjongParticleEffects();
			refreshLabels();
		}).dimensions(innerLeft, 0, colW, 20).build(), y, 20);

		this.voiceBtn = addScrollWidget(ButtonWidget.builder(Text.empty(), b -> {
			BallSportsClientSettings.toggleMahjongVoiceEnabled();
			refreshLabels();
		}).dimensions(rightX, 0, colW, 20).build(), y, 20);
		y += 26;

		// ---------- 2. 【全局默认牌桌规则】 ----------
		this.defaultSectionContentY = y;
		y += 12;

		this.defaultRows.add(new GlobalRowDescriptor(
				"gui.ballsports.settings.label.mahjong_ai_speed",
				"gui.ballsports.settings.tip.mahjong_ai_speed",
				() -> Text.literal(BallSportsMatchConfig.getMahjongAiActionSpeedPercent() + "%")
						.formatted(Formatting.GOLD),
				() -> ModNetworking.sendGlobalMatchRule(
						SportType.PINGPONG,
						BallSportsMatchConfig.RULE_MAHJONG_AI_SPEED_PERCENT,
						false,
						nextAiSpeedPreset(BallSportsMatchConfig.getMahjongAiActionSpeedPercent())),
				() -> ModNetworking.sendGlobalMatchRule(
						SportType.PINGPONG,
						BallSportsMatchConfig.RULE_MAHJONG_AI_SPEED_PERCENT,
						true, -1),
				() -> ModNetworking.sendGlobalMatchRule(
						SportType.PINGPONG,
						BallSportsMatchConfig.RULE_MAHJONG_AI_SPEED_PERCENT,
						true, 1),
				() -> BallSportsMatchConfig.getMahjongAiActionSpeedPercent() > MahjongRuleSettings.MIN_AI_ACTION_SPEED_PERCENT,
				() -> BallSportsMatchConfig.getMahjongAiActionSpeedPercent() < MahjongRuleSettings.MAX_AI_ACTION_SPEED_PERCENT));

		this.defaultRows.add(new GlobalRowDescriptor(
				"gui.ballsports.settings.label.mahjong_score_multiplier",
				"gui.ballsports.settings.tip.mahjong_score_multiplier",
				() -> Text.literal(MahjongRuleSettings.formatScoreMultiplier(
						BallSportsMatchConfig.getMahjongScoreMultiplierPercent()))
						.formatted(Formatting.GOLD),
				() -> ModNetworking.sendGlobalMatchRule(
						SportType.PINGPONG,
						BallSportsMatchConfig.RULE_MAHJONG_SCORE_MULTIPLIER_PERCENT,
						false,
						MahjongRuleSettings.nextScoreMultiplierPercent(
								BallSportsMatchConfig.getMahjongScoreMultiplierPercent())),
				() -> ModNetworking.sendGlobalMatchRule(
						SportType.PINGPONG,
						BallSportsMatchConfig.RULE_MAHJONG_SCORE_MULTIPLIER_PERCENT,
						true, -1),
				() -> ModNetworking.sendGlobalMatchRule(
						SportType.PINGPONG,
						BallSportsMatchConfig.RULE_MAHJONG_SCORE_MULTIPLIER_PERCENT,
						true, 1),
				() -> BallSportsMatchConfig.getMahjongScoreMultiplierPercent() > MahjongRuleSettings.SCORE_MULTIPLIER_PRESETS[0],
				() -> BallSportsMatchConfig.getMahjongScoreMultiplierPercent() < MahjongRuleSettings.SCORE_MULTIPLIER_PRESETS[MahjongRuleSettings.SCORE_MULTIPLIER_PRESETS.length - 1]));

		this.defaultRows.add(new GlobalRowDescriptor(
				"gui.ballsports.settings.label.mahjong_mcr_eight_fan_min",
				"gui.ballsports.settings.tip.mahjong_mcr_eight_fan_min",
				() -> onOffBadge(BallSportsMatchConfig.isMahjongMcrEightFanMin()),
				() -> ModNetworking.sendGlobalMatchRule(
						SportType.PINGPONG,
						BallSportsMatchConfig.RULE_MAHJONG_MCR_EIGHT_FAN_MIN,
						true, 1)));

		this.defaultRows.add(new GlobalRowDescriptor(
				"gui.ballsports.settings.label.mahjong_mute_maid",
				"gui.ballsports.settings.tip.mahjong_mute_maid",
				() -> onOffBadge(BallSportsMatchConfig.isMahjongDefaultMuteMaidVoice()),
				() -> ModNetworking.sendGlobalMatchRule(
						SportType.PINGPONG,
						BallSportsMatchConfig.RULE_MAHJONG_MUTE_MAID_VOICE,
						true, 1)));

		this.defaultRows.add(new GlobalRowDescriptor(
				"gui.ballsports.settings.label.mahjong_hide_spectator",
				"gui.ballsports.settings.tip.mahjong_hide_spectator",
				() -> onOffBadge(BallSportsMatchConfig.isMahjongDefaultHideSpectatorHands()),
				() -> ModNetworking.sendGlobalMatchRule(
						SportType.PINGPONG,
						BallSportsMatchConfig.RULE_MAHJONG_HIDE_SPECTATOR_HANDS,
						true, 1)));

		this.defaultRows.add(new GlobalRowDescriptor(
				"gui.ballsports.settings.label.disable_maid_gui",
				"gui.ballsports.settings.tip.disable_maid_gui",
				() -> onOffBadge(BallSportsMatchConfig.isDisableMaidGuiDuringMatch()),
				() -> ModNetworking.sendGlobalMatchRule(
						SportType.PINGPONG,
						BallSportsMatchConfig.RULE_DISABLE_MAID_GUI_DURING_MATCH,
						true, 1)));

		this.defaultRows.add(new GlobalRowDescriptor(
				"gui.ballsports.settings.label.mahjong_wagering",
				"gui.ballsports.settings.tip.mahjong_wagering",
				() -> onOffBadge(BallSportsMatchConfig.isMahjongWageringEnabled()),
				() -> ModNetworking.sendGlobalMatchRule(
						SportType.PINGPONG,
						BallSportsMatchConfig.RULE_MAHJONG_WAGERING_ENABLED,
						true, 1)));

		int btnRight = this.panelLeft + this.panelW - 18;
		int ctrlW = 110;
		for (int i = 0; i < this.defaultRows.size(); i++) {
			final GlobalRowDescriptor row = this.defaultRows.get(i);
			row.contentY = y;
			if (row.isStepper) {
				int stepW = 20;
				int midW = ctrlW - stepW * 2 - 4;
				row.minusBtn = addScrollWidget(ButtonWidget.builder(Text.literal("-"), b -> row.onMinus.run())
						.dimensions(btnRight - ctrlW, 0, stepW, 19).build(), y + 1, 19);
				row.centerBtn = addScrollWidget(ButtonWidget.builder(Text.empty(), b -> row.onAction.run())
						.dimensions(btnRight - ctrlW + stepW + 2, 0, midW, 19).build(), y + 1, 19);
				row.plusBtn = addScrollWidget(ButtonWidget.builder(Text.literal("+"), b -> row.onPlus.run())
						.dimensions(btnRight - stepW, 0, stepW, 19).build(), y + 1, 19);
			} else {
				row.singleBtn = addScrollWidget(ButtonWidget.builder(Text.empty(), b -> row.onAction.run())
						.dimensions(btnRight - ctrlW, 0, ctrlW, 19).build(), y + 1, 19);
			}
			y += DEFAULT_ROW_H;
		}
		this.totalContentH = y + 4;

		this.scrollUpBtn = this.addDrawableChild(ButtonWidget.builder(Text.literal("▲"), b -> {
			this.scrollOffset = Math.max(0, this.scrollOffset - DEFAULT_ROW_H);
			refreshLabels();
		}).dimensions(this.panelLeft + this.panelW - 44, this.panelTop + this.panelH - 25, 18, 18).build());

		this.scrollDownBtn = this.addDrawableChild(ButtonWidget.builder(Text.literal("▼"), b -> {
			this.scrollOffset = Math.min(this.maxScroll, this.scrollOffset + DEFAULT_ROW_H);
			refreshLabels();
		}).dimensions(this.panelLeft + this.panelW - 24, this.panelTop + this.panelH - 25, 18, 18).build());

		this.addDrawableChild(ButtonWidget.builder(Text.translatable("gui.back"), b -> close())
				.dimensions(this.panelLeft + this.panelW / 2 - 58, this.panelTop + this.panelH - 25, 116, 18).build());

		refreshLabels();
	}

	private <T extends ClickableWidget> T addScrollWidget(T widget, int contentY, int height) {
		this.addDrawableChild(widget);
		this.scrollWidgets.add(new ScrollWidget(widget, contentY, height));
		return widget;
	}

	public void refreshFromSync() {
		refreshLabels();
	}

	private void refreshLabels() {
		int viewportH = Math.max(24, this.cardBottom - this.cardTop);
		this.maxScroll = Math.max(0, this.totalContentH - viewportH);
		if (this.scrollOffset > this.maxScroll) {
			this.scrollOffset = this.maxScroll;
		}
		if (this.scrollOffset < 0) {
			this.scrollOffset = 0;
		}
		if (this.scrollUpBtn != null && this.scrollDownBtn != null) {
			this.scrollUpBtn.visible = this.maxScroll > 0;
			this.scrollDownBtn.visible = this.maxScroll > 0;
			this.scrollUpBtn.active = this.scrollOffset > 0;
			this.scrollDownBtn.active = this.scrollOffset < this.maxScroll;
		}

		this.vfxBtn.setMessage(Text.translatable(
				BallSportsClientSettings.isMahjongParticleEffectsEnabled()
						? "button.ballsports.mahjong.vfx_on"
						: "button.ballsports.mahjong.vfx_off"));
		this.voiceBtn.setMessage(Text.translatable(
				BallSportsClientSettings.isMahjongVoiceEnabled()
						? "button.ballsports.mahjong.voice_on"
						: "button.ballsports.mahjong.voice_off"));

		for (int i = 0; i < this.scrollWidgets.size(); i++) {
			ScrollWidget sw = this.scrollWidgets.get(i);
			int screenY = this.cardTop + sw.contentY - this.scrollOffset;
			sw.widget.setY(screenY);
			boolean vis = (screenY >= this.cardTop - 2) && (screenY + sw.height <= this.cardBottom + 2);
			sw.widget.visible = vis;
			sw.widget.active = vis;
		}
		for (int i = 0; i < this.defaultRows.size(); i++) {
			GlobalRowDescriptor row = this.defaultRows.get(i);
			int screenY = this.cardTop + row.contentY - this.scrollOffset;
			row.visible = (screenY >= this.cardTop - 2) && (screenY + 21 <= this.cardBottom + 2);
			if (row.isStepper) {
				if (row.centerBtn != null) {
					row.centerBtn.setMessage(row.badgeSupplier.get());
				}
				if (row.minusBtn != null && row.canMinus != null) {
					row.minusBtn.active = row.visible && row.canMinus.getAsBoolean();
				}
				if (row.plusBtn != null && row.canPlus != null) {
					row.plusBtn.active = row.visible && row.canPlus.getAsBoolean();
				}
			} else if (row.singleBtn != null) {
				row.singleBtn.setMessage(row.badgeSupplier.get());
			}
		}
	}

	private static int nextAiSpeedPreset(int cur) {
		int[] presets = new int[] {50, 100, 150, 200, 300, 400};
		for (int i = 0; i < presets.length; i++) {
			if (cur == presets[i]) {
				return presets[(i + 1) % presets.length];
			}
		}
		return 100;
	}

	private static Text onOffBadge(boolean on) {
		return Text.translatable(on ? "hud.ballsports.short.on" : "hud.ballsports.short.off")
				.formatted(on ? Formatting.GREEN : Formatting.RED);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
		if (this.maxScroll > 0) {
			if (verticalAmount < 0) {
				this.scrollOffset = Math.min(this.maxScroll, this.scrollOffset + DEFAULT_ROW_H);
				refreshLabels();
				return true;
			}
			if (verticalAmount > 0) {
				this.scrollOffset = Math.max(0, this.scrollOffset - DEFAULT_ROW_H);
				refreshLabels();
				return true;
			}
		}
		return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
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

		context.fill(left, top, left + this.panelW, top + this.panelH, 0xEE141A18);
		context.drawBorder(left, top, this.panelW, this.panelH, 0xFF42544C);
		context.fill(left, top, left + this.panelW, top + 2, 0xFFE2C062);

		context.fill(left + 10, this.cardTop, left + this.panelW - 10, this.cardBottom, 0xCC0F1413);
		context.drawBorder(left + 10, this.cardTop, this.panelW - 20, this.cardBottom - this.cardTop, 0xFF33423C);

		context.enableScissor(left + 11, this.cardTop + 1, left + this.panelW - 11, this.cardBottom - 1);
		for (int i = 0; i < this.defaultRows.size(); i++) {
			GlobalRowDescriptor row = this.defaultRows.get(i);
			int rowScreenY = this.cardTop + row.contentY - this.scrollOffset;
			boolean hover = mouseX >= left + 14 && mouseX <= left + this.panelW - 14
					&& mouseY >= rowScreenY && mouseY <= rowScreenY + 21;
			context.fill(left + 14, rowScreenY, left + this.panelW - 14, rowScreenY + 21,
					hover ? 0x552B3548 : 0x331D2432);
		}
		context.disableScissor();
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		super.render(context, mouseX, mouseY, delta);
		int left = this.panelLeft;
		int top = this.panelTop;

		context.drawCenteredTextWithShadow(this.textRenderer, this.title, left + this.panelW / 2, top + 7, 0xFFF3E2A2);
		Text subNote = Text.translatable("gui.ballsports.settings.note.mahjong_live_sync").formatted(Formatting.GRAY);
		context.drawCenteredTextWithShadow(this.textRenderer, subNote, left + this.panelW / 2, top + 19, 0xFFB0BEC5);

		context.enableScissor(left + 11, this.cardTop + 1, left + this.panelW - 11, this.cardBottom - 1);
		int sec1Y = this.cardTop + this.clientSectionContentY - this.scrollOffset;
		context.drawTextWithShadow(this.textRenderer,
				Text.translatable("gui.ballsports.settings.section.client_prefs").formatted(Formatting.GOLD),
				left + 14, sec1Y + 1, 0xFFE2C062);
		context.fill(left + 14, sec1Y + 10, left + this.panelW - 16, sec1Y + 11, 0x44E2C062);

		int sec2Y = this.cardTop + this.defaultSectionContentY - this.scrollOffset;
		context.drawTextWithShadow(this.textRenderer,
				Text.translatable("gui.ballsports.settings.section.global_defaults").formatted(Formatting.GOLD),
				left + 14, sec2Y + 1, 0xFFE2C062);
		context.fill(left + 14, sec2Y + 10, left + this.panelW - 16, sec2Y + 11, 0x44E2C062);

		for (int i = 0; i < this.defaultRows.size(); i++) {
			GlobalRowDescriptor row = this.defaultRows.get(i);
			int rowScreenY = this.cardTop + row.contentY - this.scrollOffset;
			context.drawTextWithShadow(this.textRenderer,
					Text.translatable(row.labelKey), left + 18, rowScreenY + 6, 0xFFE6ECF5);
		}
		context.disableScissor();

		if (mouseX >= left + 14 && mouseX <= left + this.panelW - 14
				&& mouseY >= this.cardTop && mouseY <= this.cardBottom) {
			int clientRowY = this.cardTop + this.clientRowContentY - this.scrollOffset;
			if (mouseY >= clientRowY && mouseY <= clientRowY + 20) {
				String tip = mouseX < left + this.panelW / 2
						? "gui.ballsports.settings.tip.mahjong_vfx"
						: "gui.ballsports.settings.tip.mahjong_voice";
				List<OrderedText> lines = this.textRenderer.wrapLines(Text.translatable(tip), 205);
				context.drawOrderedTooltip(this.textRenderer, lines, mouseX, mouseY);
				return;
			}
			for (int i = 0; i < this.defaultRows.size(); i++) {
				GlobalRowDescriptor row = this.defaultRows.get(i);
				int rowScreenY = this.cardTop + row.contentY - this.scrollOffset;
				if (row.visible && mouseY >= rowScreenY && mouseY <= rowScreenY + 21) {
					List<OrderedText> lines = this.textRenderer.wrapLines(Text.translatable(row.tipKey), 205);
					context.drawOrderedTooltip(this.textRenderer, lines, mouseX, mouseY);
					break;
				}
			}
		}
	}
}
