package io.github.hiroaaaa.ballsports.core.client;

import io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig;
import io.github.hiroaaaa.ballsports.core.match.SportType;
import io.github.hiroaaaa.ballsports.core.net.ModNetworking;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.core.registry.ModItems;
import io.github.hiroaaaa.ballsports.mahjong.client.MahjongGlobalSettingsScreen;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * 球类运动 Mod 主设置菜单（Ctrl+] 或 Forge 模组列表「配置」入口）：
 * <ul>
 *   <li>「运动设置」：从 {@link SportSettingsRegistry} 动态加载各运动的二级专属菜单入口；</li>
 *   <li>「通用设置」：仅保留跨运动全局 HUD 与模组级通用选项；</li>
 *   <li>自适配屏幕缩放（GUI Scale 2/3/4），保证底部「完成」按钮始终完整居于面板内且不贴边裁切。</li>
 * </ul>
 */
public class BallSportsSettingsScreen extends Screen {

	private static final int TAB_SPORTS = 0;
	private static final int TAB_GENERAL = 1;
	private static final int SPORT_ROW_H = 34;

	private final Screen parent;
	private int activeTab = TAB_SPORTS;
	private int scrollOffset = 0;
	private int maxScroll = 0;

	private int panelW;
	private int panelH;
	private int panelLeft;
	private int panelTop;
	private int cardTop;
	private int cardBottom;
	private int visibleSportRows;

	private ButtonWidget tabSportsBtn;
	private ButtonWidget tabGeneralBtn;
	private ButtonWidget scrollUpBtn;
	private ButtonWidget scrollDownBtn;
	private ButtonWidget staminaHudToggleBtn;
	private ButtonWidget pingPongTrailToggleBtn;
	private ButtonWidget pingPongHitParticlesToggleBtn;
	private ButtonWidget mahjongVfxToggleBtn;
	private ButtonWidget mahjongVoiceToggleBtn;
	private ButtonWidget disableMaidGuiToggleBtn;
	private ButtonWidget tableCullingToggleBtn;
	private ButtonWidget tableCullingScaleBtn;
	private ButtonWidget hideThirdPartyHudToggleBtn;
	private ButtonWidget maidDialogueModeBtn;

	private final List<SportRowButton> sportRows = new ArrayList<SportRowButton>();
	private static volatile java.util.function.Function<Screen, Screen> billiardsSettingsOpener;

	private static java.util.function.Function<Screen, Screen> baseballOpener;
	private static Supplier<ItemStack> baseballIcon;

	public static void setBaseballSettingsOpener(java.util.function.Function<Screen, Screen> opener, Supplier<ItemStack> icon) {
		baseballOpener = opener;
		baseballIcon = icon;
	}

	public static void setBilliardsSettingsOpener(java.util.function.Function<Screen, Screen> opener) {
		billiardsSettingsOpener = opener;
	}

	private static final class SportRowButton {
		final String entryButtonKey;
		final String summaryKey;
		final int accentColor;
		final Supplier<ItemStack> iconSupplier;
		final ButtonWidget openBtn;
		int rowY;
		boolean visible;

		SportRowButton(String entryButtonKey, String summaryKey, int accentColor,
					   Supplier<ItemStack> iconSupplier, ButtonWidget openBtn) {
			this.entryButtonKey = entryButtonKey;
			this.summaryKey = summaryKey;
			this.accentColor = accentColor;
			this.iconSupplier = iconSupplier;
			this.openBtn = openBtn;
		}
	}

	public BallSportsSettingsScreen(Screen parent) {
		super(Text.translatable("gui.ballsports.settings.title"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		this.sportRows.clear();

		this.panelW = Math.min(316, Math.max(252, this.width - 16));
		this.panelH = Math.min(286, Math.max(228, this.height - 10));
		this.panelLeft = (this.width - this.panelW) / 2;
		this.panelTop = Math.max(5, (this.height - this.panelH) / 2);

		this.cardTop = this.panelTop + 46;
		this.cardBottom = this.panelTop + this.panelH - 30;
		this.visibleSportRows = Math.max(2, (this.cardBottom - this.cardTop - 8) / SPORT_ROW_H);

		int tabW = (this.panelW - 30) / 2;
		this.tabSportsBtn = this.addDrawableChild(ButtonWidget.builder(
						Text.translatable("gui.ballsports.settings.tab.sports"), b -> {
							this.activeTab = TAB_SPORTS;
							refreshLabels();
						})
				.dimensions(this.panelLeft + 12, this.panelTop + 23, tabW, 18).build());
		this.tabGeneralBtn = this.addDrawableChild(ButtonWidget.builder(
						Text.translatable("gui.ballsports.settings.tab.general"), b -> {
							this.activeTab = TAB_GENERAL;
							refreshLabels();
						})
				.dimensions(this.panelLeft + 18 + tabW, this.panelTop + 23, tabW, 18).build());

		List<SportSettingsEntry> entries = SportSettingsRegistry.allEntries();
		for (int i = 0; i < entries.size(); i++) {
			final SportSettingsEntry entry = entries.get(i);
			ButtonWidget openBtn = this.addDrawableChild(ButtonWidget.builder(
							Text.translatable("gui.ballsports.settings.open_sport_menu"), b -> {
								if (this.client != null) {
									this.client.setScreen(new SportSettingsScreen(this, entry));
								}
							})
					.dimensions(this.panelLeft + this.panelW - 96, this.cardTop + 8, 76, 20).build());
			this.sportRows.add(new SportRowButton(
					entry.entryButtonKey, entry.summaryKey, entry.accentColor, entry.iconSupplier, openBtn));
		}

		// 在运动设置列表中与乒乓球、羽毛球并列接入「麻将 / Mahjong」全局设置入口
		ButtonWidget mahjongOpenBtn = this.addDrawableChild(ButtonWidget.builder(
						Text.translatable("gui.ballsports.settings.open_sport_menu"), b -> {
							if (this.client != null) {
								this.client.setScreen(new MahjongGlobalSettingsScreen(this));
							}
						})
				.dimensions(this.panelLeft + this.panelW - 96, this.cardTop + 8, 76, 20).build());
		this.sportRows.add(new SportRowButton(
				"gui.ballsports.settings.sport_entry.mahjong",
				"gui.ballsports.settings.sport_summary.mahjong",
				0xFFE2C062,
				() -> ModBlocks.MAHJONG_TABLE_ITEM != null
						? new ItemStack(ModBlocks.MAHJONG_TABLE_ITEM)
						: ItemStack.EMPTY,
				mahjongOpenBtn));

		ButtonWidget billiardsOpenBtn = this.addDrawableChild(ButtonWidget.builder(
						Text.translatable("gui.ballsports.settings.open_sport_menu"), b -> {
							if (this.client != null && billiardsSettingsOpener != null) {
								this.client.setScreen(billiardsSettingsOpener.apply(this));
							}
						})
				.dimensions(this.panelLeft + this.panelW - 96, this.cardTop + 8, 76, 20).build());
		this.sportRows.add(new SportRowButton(
				"gui.ballsports.settings.sport_entry.billiards",
				"gui.ballsports.settings.sport_summary.billiards",
				0xFF22C55E,
				() -> ModItems.BILLIARDS_CUE != null
						? new ItemStack(ModItems.BILLIARDS_CUE)
						: ItemStack.EMPTY,
				billiardsOpenBtn));

		ButtonWidget baseball = this.addDrawableChild(ButtonWidget.builder(
				Text.translatable("gui.ballsports.settings.open_sport_menu"), button -> {
					if (client != null && baseballOpener != null) client.setScreen(baseballOpener.apply(this));
				}).dimensions(panelLeft + panelW - 96, cardTop + 8, 76, 20).build());
		sportRows.add(new SportRowButton("gui.ballsports.settings.sport_entry.baseball",
				"gui.ballsports.settings.sport_summary.baseball", 0xFF67E8FF,
				() -> baseballIcon == null ? ItemStack.EMPTY : baseballIcon.get(), baseball));

		this.staminaHudToggleBtn = this.addDrawableChild(ButtonWidget.builder(Text.empty(), b -> {
			BallSportsClientSettings.toggleShowStaminaHud();
			refreshLabels();
		}).dimensions(this.panelLeft + this.panelW - 122, this.cardTop + 5, 102, 17).build());

		this.pingPongTrailToggleBtn = this.addDrawableChild(ButtonWidget.builder(Text.empty(), b -> {
			BallSportsClientSettings.togglePingPongBallTrail();
			refreshLabels();
		}).dimensions(this.panelLeft + this.panelW - 122, this.cardTop + 24, 102, 17).build());

		this.pingPongHitParticlesToggleBtn = this.addDrawableChild(ButtonWidget.builder(Text.empty(), b -> {
			BallSportsClientSettings.togglePingPongHitParticles();
			refreshLabels();
		}).dimensions(this.panelLeft + this.panelW - 122, this.cardTop + 43, 102, 17).build());

		this.mahjongVfxToggleBtn = this.addDrawableChild(ButtonWidget.builder(Text.empty(), b -> {
			BallSportsClientSettings.toggleMahjongParticleEffects();
			refreshLabels();
		}).dimensions(this.panelLeft + this.panelW - 122, this.cardTop + 62, 102, 17).build());

		this.mahjongVoiceToggleBtn = this.addDrawableChild(ButtonWidget.builder(Text.empty(), b -> {
			BallSportsClientSettings.toggleMahjongVoiceEnabled();
			refreshLabels();
		}).dimensions(this.panelLeft + this.panelW - 122, this.cardTop + 81, 102, 17).build());

		this.disableMaidGuiToggleBtn = this.addDrawableChild(ButtonWidget.builder(Text.empty(), b -> {
			ModNetworking.sendGlobalMatchRule(
					SportType.PINGPONG,
					BallSportsMatchConfig.RULE_DISABLE_MAID_GUI_DURING_MATCH,
					true, 1);
		}).dimensions(this.panelLeft + this.panelW - 122, this.cardTop + 100, 102, 17).build());

		this.tableCullingToggleBtn = this.addDrawableChild(ButtonWidget.builder(Text.empty(), b -> {
			BallSportsClientSettings.toggleTableCullingEnabled();
			refreshLabels();
		}).dimensions(this.panelLeft + this.panelW - 122, this.cardTop + 119, 50, 17).build());

		this.tableCullingScaleBtn = this.addDrawableChild(ButtonWidget.builder(Text.empty(), b -> {
			BallSportsClientSettings.cycleTableCullingMultiplier();
			refreshLabels();
		}).dimensions(this.panelLeft + this.panelW - 70, this.cardTop + 119, 50, 17).build());

		this.hideThirdPartyHudToggleBtn = this.addDrawableChild(ButtonWidget.builder(Text.empty(), b -> {
			BallSportsClientSettings.toggleHideThirdPartyHudInGame();
			refreshLabels();
		}).dimensions(this.panelLeft + this.panelW - 122, this.cardTop + 138, 102, 17).build());

		this.maidDialogueModeBtn = this.addDrawableChild(ButtonWidget.builder(Text.empty(), b -> {
			BallSportsClientSettings.cycleMaidDialogueDisplayMode();
			refreshLabels();
		}).dimensions(this.panelLeft + this.panelW - 122, this.cardTop + 157, 102, 17).build());

		this.scrollUpBtn = this.addDrawableChild(ButtonWidget.builder(Text.literal("▲"), b -> {
			this.scrollOffset = Math.max(0, this.scrollOffset - 1);
			refreshLabels();
		}).dimensions(this.panelLeft + this.panelW - 44, this.panelTop + this.panelH - 24, 18, 18).build());
		this.scrollDownBtn = this.addDrawableChild(ButtonWidget.builder(Text.literal("▼"), b -> {
			this.scrollOffset = Math.min(this.maxScroll, this.scrollOffset + 1);
			refreshLabels();
		}).dimensions(this.panelLeft + this.panelW - 24, this.panelTop + this.panelH - 24, 18, 18).build());

		this.addDrawableChild(ButtonWidget.builder(Text.translatable("gui.done"), b -> close())
				.dimensions(this.panelLeft + this.panelW / 2 - 55, this.panelTop + this.panelH - 24, 110, 18).build());

		refreshLabels();
	}

	public void refreshFromSync() {
		refreshLabels();
	}

	private void refreshLabels() {
		this.tabSportsBtn.active = this.activeTab != TAB_SPORTS;
		this.tabGeneralBtn.active = this.activeTab != TAB_GENERAL;

		boolean showSports = this.activeTab == TAB_SPORTS;
		this.maxScroll = showSports ? Math.max(0, this.sportRows.size() - this.visibleSportRows) : 0;
		if (this.scrollOffset > this.maxScroll) {
			this.scrollOffset = this.maxScroll;
		}
		this.scrollUpBtn.visible = showSports && this.maxScroll > 0;
		this.scrollDownBtn.visible = showSports && this.maxScroll > 0;
		this.scrollUpBtn.active = this.scrollOffset > 0;
		this.scrollDownBtn.active = this.scrollOffset < this.maxScroll;

		int startY = this.cardTop + 6;
		for (int i = 0; i < this.sportRows.size(); i++) {
			SportRowButton row = this.sportRows.get(i);
			int relIdx = i - this.scrollOffset;
			boolean vis = showSports && relIdx >= 0 && relIdx < this.visibleSportRows;
			row.visible = vis;
			row.rowY = startY + relIdx * SPORT_ROW_H;
			row.openBtn.visible = vis;
			if (vis) {
				row.openBtn.setY(row.rowY + 5);
			}
		}

		this.staminaHudToggleBtn.visible = !showSports;
		this.staminaHudToggleBtn.setMessage(onOffBadge(BallSportsClientSettings.isShowStaminaHud()));
		this.pingPongTrailToggleBtn.visible = !showSports;
		this.pingPongTrailToggleBtn.setMessage(onOffBadge(BallSportsClientSettings.isPingPongBallTrailEnabled()));
		this.pingPongHitParticlesToggleBtn.visible = !showSports;
		this.pingPongHitParticlesToggleBtn.setMessage(onOffBadge(BallSportsClientSettings.isPingPongHitParticlesEnabled()));
		this.mahjongVfxToggleBtn.visible = !showSports;
		this.mahjongVfxToggleBtn.setMessage(onOffBadge(BallSportsClientSettings.isMahjongParticleEffectsEnabled()));
		this.mahjongVoiceToggleBtn.visible = !showSports;
		this.mahjongVoiceToggleBtn.setMessage(onOffBadge(BallSportsClientSettings.isMahjongVoiceEnabled()));
		this.disableMaidGuiToggleBtn.visible = !showSports;
		this.disableMaidGuiToggleBtn.setMessage(onOffBadge(BallSportsMatchConfig.isDisableMaidGuiDuringMatch()));
		boolean cullingOn = BallSportsClientSettings.isTableCullingEnabled();
		this.tableCullingToggleBtn.visible = !showSports;
		this.tableCullingToggleBtn.setMessage(onOffBadge(cullingOn));
		this.tableCullingScaleBtn.visible = !showSports;
		this.tableCullingScaleBtn.active = cullingOn;
		String multText = String.format(java.util.Locale.ROOT, "%.2f", BallSportsClientSettings.getTableCullingMultiplier())
				.replaceAll("0+$", "").replaceAll("\\.$", "");
		this.tableCullingScaleBtn.setMessage(Text.translatable("gui.ballsports.settings.table_culling_scale", multText)
				.formatted(cullingOn ? Formatting.AQUA : Formatting.GRAY));
		this.hideThirdPartyHudToggleBtn.visible = !showSports;
		this.hideThirdPartyHudToggleBtn.setMessage(onOffBadge(BallSportsClientSettings.isHideThirdPartyHudInGame()));
		MaidDialogueDisplayMode.Mode dialogueMode = BallSportsClientSettings.getMaidDialogueDisplayMode();
		this.maidDialogueModeBtn.visible = !showSports;
		this.maidDialogueModeBtn.setMessage(Text.translatable(dialogueMode.translationKey())
				.formatted(dialogueMode == MaidDialogueDisplayMode.Mode.MAID_BUBBLE
						? Formatting.AQUA : Formatting.GREEN));
	}

	private static Text onOffBadge(boolean on) {
		return Text.translatable(on ? "hud.ballsports.short.on" : "hud.ballsports.short.off")
				.formatted(on ? Formatting.GREEN : Formatting.RED);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
		if (this.activeTab == TAB_SPORTS && this.maxScroll > 0) {
			if (verticalAmount < 0) {
				this.scrollOffset = Math.min(this.maxScroll, this.scrollOffset + 1);
				refreshLabels();
				return true;
			}
			if (verticalAmount > 0) {
				this.scrollOffset = Math.max(0, this.scrollOffset - 1);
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

		context.fill(left, top, left + this.panelW, top + this.panelH, 0xEE161922);
		context.drawBorder(left, top, this.panelW, this.panelH, 0xFF4F5A6E);

		context.fill(left + 12, this.cardTop, left + this.panelW - 12, this.cardBottom, 0xCC11151E);
		context.drawBorder(left + 12, this.cardTop, this.panelW - 24, this.cardBottom - this.cardTop, 0xFF394254);

		if (this.activeTab == TAB_SPORTS) {
			for (int i = 0; i < this.sportRows.size(); i++) {
				SportRowButton row = this.sportRows.get(i);
				if (!row.visible) {
					continue;
				}
				boolean hover = mouseX >= left + 16 && mouseX <= left + this.panelW - 16
						&& mouseY >= row.rowY && mouseY <= row.rowY + 30;
				int bg = hover ? 0x552B3548 : 0x331D2432;
				context.fill(left + 16, row.rowY, left + this.panelW - 16, row.rowY + 30, bg);
				context.fill(left + 16, row.rowY, left + 19, row.rowY + 30, row.accentColor);
				context.drawBorder(left + 16, row.rowY, this.panelW - 32, 30, 0x664A5568);
			}
		} else {
			int[] rowYs = new int[] {
					this.cardTop + 5,
					this.cardTop + 24,
					this.cardTop + 43,
					this.cardTop + 62,
					this.cardTop + 81,
					this.cardTop + 100,
					this.cardTop + 119,
					this.cardTop + 138,
					this.cardTop + 157
			};
			for (int i = 0; i < rowYs.length; i++) {
				int ry = rowYs[i];
				boolean hover = mouseX >= left + 16 && mouseX <= left + this.panelW - 16
						&& mouseY >= ry - 1 && mouseY <= ry + 17;
				context.fill(left + 16, ry - 1, left + this.panelW - 16, ry + 17, hover ? 0x552B3548 : 0x331D2432);
			}
		}
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		super.render(context, mouseX, mouseY, delta);
		int left = this.panelLeft;
		int top = this.panelTop;
		context.drawCenteredTextWithShadow(this.textRenderer, this.title, left + this.panelW / 2, top + 8, 0xFFFFFF);

		if (this.activeTab == TAB_SPORTS) {
			for (int i = 0; i < this.sportRows.size(); i++) {
				SportRowButton row = this.sportRows.get(i);
				if (!row.visible) {
					continue;
				}
				ItemStack icon = row.iconSupplier.get();
				if (icon != null && !icon.isEmpty()) {
					context.drawItem(icon, left + 24, row.rowY + 7);
				}
				context.drawTextWithShadow(this.textRenderer,
						Text.translatable(row.entryButtonKey).formatted(Formatting.BOLD),
						left + 44, row.rowY + 5, 0xFFFFFF);
				context.drawTextWithShadow(this.textRenderer,
						Text.translatable(row.summaryKey).formatted(Formatting.GRAY),
						left + 44, row.rowY + 17, 0xFFFFFF);
			}
		} else {
			int ry = this.cardTop + 5;
			context.drawTextWithShadow(this.textRenderer,
					Text.translatable("gui.ballsports.settings.label.stamina_hud"), left + 22, ry + 4, 0xFFE6ECF5);
			int ry2 = this.cardTop + 24;
			context.drawTextWithShadow(this.textRenderer,
					Text.translatable("gui.ballsports.settings.label.pingpong_ball_trail"), left + 22, ry2 + 4, 0xFFE6ECF5);
			int ry3 = this.cardTop + 43;
			context.drawTextWithShadow(this.textRenderer,
					Text.translatable("gui.ballsports.settings.label.pingpong_hit_particles"), left + 22, ry3 + 4, 0xFFE6ECF5);
			int ry4 = this.cardTop + 62;
			context.drawTextWithShadow(this.textRenderer,
					Text.translatable("gui.ballsports.settings.label.mahjong_vfx"), left + 22, ry4 + 4, 0xFFE6ECF5);
			int ry5 = this.cardTop + 81;
			context.drawTextWithShadow(this.textRenderer,
					Text.translatable("gui.ballsports.settings.label.mahjong_voice"), left + 22, ry5 + 4, 0xFFE6ECF5);
			int ry6 = this.cardTop + 100;
			context.drawTextWithShadow(this.textRenderer,
					Text.translatable("gui.ballsports.settings.label.disable_maid_gui"), left + 22, ry6 + 4, 0xFFE6ECF5);
			int ry7 = this.cardTop + 119;
			context.drawTextWithShadow(this.textRenderer,
					Text.translatable("gui.ballsports.settings.label.table_culling"), left + 22, ry7 + 4, 0xFFE6ECF5);
			int ry8 = this.cardTop + 138;
			context.drawTextWithShadow(this.textRenderer,
					Text.translatable("gui.ballsports.settings.label.hide_third_party_hud"), left + 22, ry8 + 4, 0xFFE6ECF5);
			int ry9 = this.cardTop + 157;
			context.drawTextWithShadow(this.textRenderer,
					Text.translatable("gui.ballsports.settings.label.maid_dialogue_mode"), left + 22, ry9 + 4, 0xFFE6ECF5);
			int noteY = this.cardTop + 178;
			List<OrderedText> note1 = this.textRenderer.wrapLines(
					Text.translatable("gui.ballsports.settings.note.general_isolation").formatted(Formatting.GRAY),
					this.panelW - 38);
			for (int i = 0; i < note1.size(); i++) {
				int ly = noteY + i * 11;
				if (ly + 10 <= this.cardBottom - 2) {
					context.drawTextWithShadow(this.textRenderer, note1.get(i), left + 20, ly, 0xFFFFFF);
				}
			}
		}

		drawRowTooltip(context, mouseX, mouseY);
	}

	private void drawRowTooltip(DrawContext context, int mouseX, int mouseY) {
		if (mouseX < this.panelLeft + 16 || mouseX > this.panelLeft + this.panelW - 16
				|| mouseY < this.cardTop || mouseY > this.cardBottom) {
			return;
		}
		if (this.activeTab == TAB_GENERAL) {
			int ry = this.cardTop + 5;
			int ry2 = this.cardTop + 24;
			int ry3 = this.cardTop + 43;
			int ry4 = this.cardTop + 62;
			int ry5 = this.cardTop + 81;
			int ry6 = this.cardTop + 100;
			int ry7 = this.cardTop + 119;
			int ry8 = this.cardTop + 138;
			int ry9 = this.cardTop + 157;
			String tipKey = null;
			if (mouseY >= ry - 1 && mouseY <= ry + 17) {
				tipKey = "gui.ballsports.settings.tip.stamina_hud";
			} else if (mouseY >= ry2 - 1 && mouseY <= ry2 + 17) {
				tipKey = "gui.ballsports.settings.tip.pingpong_ball_trail";
			} else if (mouseY >= ry3 - 1 && mouseY <= ry3 + 17) {
				tipKey = "gui.ballsports.settings.tip.pingpong_hit_particles";
			} else if (mouseY >= ry4 - 1 && mouseY <= ry4 + 17) {
				tipKey = "gui.ballsports.settings.tip.mahjong_vfx";
			} else if (mouseY >= ry5 - 1 && mouseY <= ry5 + 17) {
				tipKey = "gui.ballsports.settings.tip.mahjong_voice";
			} else if (mouseY >= ry6 - 1 && mouseY <= ry6 + 17) {
				tipKey = "gui.ballsports.settings.tip.disable_maid_gui";
			} else if (mouseY >= ry7 - 1 && mouseY <= ry7 + 17) {
				tipKey = "gui.ballsports.settings.tip.table_culling";
			} else if (mouseY >= ry8 - 1 && mouseY <= ry8 + 17) {
				tipKey = "gui.ballsports.settings.tip.hide_third_party_hud";
			} else if (mouseY >= ry9 - 1 && mouseY <= ry9 + 17) {
				tipKey = "gui.ballsports.settings.tip.maid_dialogue_mode";
			}
			if (tipKey != null) {
				List<OrderedText> lines = this.textRenderer.wrapLines(Text.translatable(tipKey), 195);
				context.drawOrderedTooltip(this.textRenderer, lines, mouseX, mouseY);
			}
		}
	}
}
