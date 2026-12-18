package io.github.hiroaaaa.ballsports.mahjong.client;

import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongMode;
import io.github.hiroaaaa.ballsports.mahjong.core.skill.*;
import io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings;
import io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig;
import io.github.hiroaaaa.ballsports.core.match.SportType;
import io.github.hiroaaaa.ballsports.core.net.ModNetworking;
import io.github.hiroaaaa.ballsports.mahjong.core.ai.AIDifficulty;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.GamePhase;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRuleSettings;
import io.github.hiroaaaa.ballsports.mahjong.network.C2SMahjongActionPacket;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongClientView;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongNetwork;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.List;

/**
 * 麻将桌规则与座位配置界面（Shift+右键牌桌打开）：
 * - 分区双列规整排版：【对局规则】 / 【AI 与牌桌】 / 【视听与体验】；
 * - 中间内容区自适应窗口高度并支持滚轮裁剪滚动；
 * - 底部固定操作栏包含「入座/离座」「开始/下一局」及「保存并关闭」「强制结束本局（二次确认防误触）」「关闭」。
 */
public class MahjongConfigScreen extends Screen {

    private static final String[] RULES = {"sichuan", "riichi", "guobiao", "hk", "spirit_riichi"};
    private static final int[] HK_FANS = {0, 1, 3};
    private static final long FORCE_CONFIRM_TIMEOUT_MS = 10000L;

    private final BlockPos tablePos;
    private String lastSignature = "";
    private int scrollOffset = 0;
    private int maxScroll = 0;
    private int totalContentH = 0;
    private long forceEndConfirmUntilMs = 0L;

    private int panelW;
    private int panelH;
    private int panelLeft;
    private int panelTop;
    private int contentTop;
    private int contentBottom;

    private final List<ScrollWidgetItem> scrollItems = new ArrayList<ScrollWidgetItem>();
    private final List<SectionLabel> sectionLabels = new ArrayList<SectionLabel>();
    private ButtonWidget forceEndBtn;

    private static final class ScrollWidgetItem {
        final ClickableWidget widget;
        final int contentY;
        final int height;

        ScrollWidgetItem(ClickableWidget widget, int contentY, int height) {
            this.widget = widget;
            this.contentY = contentY;
            this.height = height;
        }
    }

    private static final class SectionLabel {
        final String key;
        final int contentY;

        SectionLabel(String key, int contentY) {
            this.key = key;
            this.contentY = contentY;
        }
    }

    public MahjongConfigScreen(BlockPos tablePos) {
        super(Text.translatable("screen.ballsports.mahjong.config_title"));
        this.tablePos = tablePos;
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
        // 保持背景透亮，直接可见 3D 自动麻将桌
    }

    @Override
    protected void init() {
        rebuild(MahjongNetwork.getClientView(tablePos));
    }

    @Override
    public void tick() {
        if (forceEndConfirmUntilMs > 0L && System.currentTimeMillis() > forceEndConfirmUntilMs) {
            forceEndConfirmUntilMs = 0L;
            refreshForceEndLabel();
        }
        MahjongClientView view = MahjongNetwork.getClientView(tablePos);
        String sig = signatureOf(view);
        if (!sig.equals(lastSignature)) {
            rebuild(view);
        }
    }

    private String signatureOf(MahjongClientView view) {
        if (view == null) return "null";
        StringBuilder sb = new StringBuilder();
        sb.append(view.getRuleId()).append('|')
            .append(view.getHkMinFan()).append('|')
            .append(view.getAiDifficulty()).append('|')
            .append(view.getDealerRuleOrdinal()).append('|')
            .append(view.isAllowTenpaiChange()).append('|')
            .append(view.isSichuanExchangeTiles()).append('|')
            .append(view.isMuteMaidVoice()).append('|')
            .append(view.isHideHandsFromSpectators()).append('|')
            .append(view.getAiActionSpeedPercent()).append('|')
            .append(view.isWageringEnabled()).append('|')
            .append(view.getScoreMultiplierPercent()).append('|')
            .append(view.isMcrEightFanMinimum()).append('|')
            .append(view.isWageringMatchActive()).append('|')
            .append(view.isMaidCompatAvailable()).append('|')
            .append(view.getViewerSeat()).append('|')
            .append(view.getPhase().name()).append('|')
            .append(view.getAnimState().name()).append('|')
            .append(BallSportsClientSettings.isMahjongParticleEffectsEnabled()).append('|')
            .append(BallSportsClientSettings.isMahjongVoiceEnabled()).append('|')
            .append(BallSportsMatchConfig.isDisableMaidGuiDuringMatch());
        for (int s = 0; s < 4; s++) {
            sb.append(view.skill(s)).append('|').append(view.isSeatOccupied(s)).append(':').append(view.getSeatName(s));
        }
        return sb.toString();
    }

    private void sendRulePacket(MahjongClientView view,
                                String ruleId,
                                int hkMinFan,
                                String aiDifficulty,
                                int dealerRuleOrdinal,
                                boolean allowTenpaiChange,
                                boolean sichuanExchangeTiles,
                                boolean muteMaidVoice,
                                boolean hideHandsFromSpectators,
                                int aiActionSpeedPercent,
                                boolean wageringEnabled) {
        sendRulePacket(
            ruleId, hkMinFan, aiDifficulty, dealerRuleOrdinal,
            allowTenpaiChange, sichuanExchangeTiles, muteMaidVoice, hideHandsFromSpectators,
            aiActionSpeedPercent, wageringEnabled,
            view.getScoreMultiplierPercent(), view.isMcrEightFanMinimum()
        );
    }

    private void sendRulePacket(String ruleId,
                                int hkMinFan,
                                String aiDifficulty,
                                int dealerRuleOrdinal,
                                boolean allowTenpaiChange,
                                boolean sichuanExchangeTiles,
                                boolean muteMaidVoice,
                                boolean hideHandsFromSpectators,
                                int aiActionSpeedPercent,
                                boolean wageringEnabled,
                                int scoreMultiplierPercent,
                                boolean mcrEightFanMinimum) {
        MahjongNetwork.sendToServer(C2SMahjongActionPacket.setRule(
            tablePos,
            ruleId,
            hkMinFan,
            aiDifficulty,
            dealerRuleOrdinal,
            allowTenpaiChange,
            sichuanExchangeTiles,
            muteMaidVoice,
            hideHandsFromSpectators,
            aiActionSpeedPercent,
            wageringEnabled,
            scoreMultiplierPercent,
            mcrEightFanMinimum
        ));
    }

    private void rebuild(MahjongClientView view) {
        this.clearChildren();
        this.scrollItems.clear();
        this.sectionLabels.clear();
        this.lastSignature = signatureOf(view);

        this.panelW = Math.min(372, Math.max(292, this.width - 16));
        this.panelH = Math.min(286, Math.max(196, this.height - 10));
        this.panelLeft = (this.width - this.panelW) / 2;
        this.panelTop = Math.max(5, (this.height - this.panelH) / 2);
        this.contentTop = this.panelTop + 31;
        this.contentBottom = this.panelTop + this.panelH - 54;

        if (view == null) {
            return;
        }

        boolean maidAvail = view.isMaidCompatAvailable();
        boolean canEditRule = (view.getPhase() == GamePhase.INIT
            || view.getPhase() == GamePhase.AGARI
            || view.getPhase() == GamePhase.RYUKYOKU);
        boolean canControl = (view.getSeatedHumanCount() == 0) || (view.getViewerSeat() >= 0);

        int innerLeft = this.panelLeft + 14;
        int colGap = 8;
        int fullW = this.panelW - 28;
        int colW = (fullW - colGap) / 2;
        int rightX = innerLeft + colW + colGap;

        int y = 4;

        // ---------- 1. 【对局规则】 ----------
        this.sectionLabels.add(new SectionLabel("gui.ballsports.mahjong.section.rules", y));
        y += 12;

        ButtonWidget ruleBtn = addScrollWidget(ButtonWidget.builder(
            Text.translatable("button.ballsports.mahjong.rule", Text.translatable(ruleKey(view.getRuleId()))),
            b -> sendRulePacket(
                view,
                nextRule(view.getRuleId()),
                view.getHkMinFan(),
                view.getAiDifficulty(),
                view.getDealerRuleOrdinal(),
                view.isAllowTenpaiChange(),
                view.isSichuanExchangeTiles(),
                view.isMuteMaidVoice(),
                view.isHideHandsFromSpectators(),
                view.getAiActionSpeedPercent(),
                view.isWageringEnabled()
            )
        ).dimensions(innerLeft, 0, colW, 20).build(), y, 20);
        ruleBtn.active = canEditRule;

        if ("hk".equals(view.getRuleId())) {
            ButtonWidget hkBtn = addScrollWidget(ButtonWidget.builder(
                Text.translatable("button.ballsports.mahjong.hk_min_fan", view.getHkMinFan()),
                b -> sendRulePacket(
                    view,
                    view.getRuleId(),
                    nextHkFan(view.getHkMinFan()),
                    view.getAiDifficulty(),
                    view.getDealerRuleOrdinal(),
                    view.isAllowTenpaiChange(),
                    view.isSichuanExchangeTiles(),
                    view.isMuteMaidVoice(),
                    view.isHideHandsFromSpectators(),
                    view.getAiActionSpeedPercent(),
                    view.isWageringEnabled()
                )
            ).dimensions(rightX, 0, colW, 20).build(), y, 20);
            hkBtn.active = canEditRule;
        } else if ("sichuan".equals(view.getRuleId())) {
            ButtonWidget scExchangeBtn = addScrollWidget(ButtonWidget.builder(
                Text.translatable(view.isSichuanExchangeTiles()
                    ? "button.ballsports.mahjong.sc_exchange_on"
                    : "button.ballsports.mahjong.sc_exchange_off"),
                b -> sendRulePacket(
                    view,
                    view.getRuleId(),
                    view.getHkMinFan(),
                    view.getAiDifficulty(),
                    view.getDealerRuleOrdinal(),
                    view.isAllowTenpaiChange(),
                    !view.isSichuanExchangeTiles(),
                    view.isMuteMaidVoice(),
                    view.isHideHandsFromSpectators(),
                    view.getAiActionSpeedPercent(),
                    view.isWageringEnabled()
                )
            ).dimensions(rightX, 0, colW, 20).build(), y, 20);
            scExchangeBtn.active = canEditRule;
        } else if ("guobiao".equals(view.getRuleId())) {
            ButtonWidget mcrEightBtn = addScrollWidget(ButtonWidget.builder(
                Text.translatable(view.isMcrEightFanMinimum()
                    ? "button.ballsports.mahjong.mcr_eight_fan_on"
                    : "button.ballsports.mahjong.mcr_eight_fan_off"),
                b -> sendRulePacket(
                    view.getRuleId(),
                    view.getHkMinFan(),
                    view.getAiDifficulty(),
                    view.getDealerRuleOrdinal(),
                    view.isAllowTenpaiChange(),
                    view.isSichuanExchangeTiles(),
                    view.isMuteMaidVoice(),
                    view.isHideHandsFromSpectators(),
                    view.getAiActionSpeedPercent(),
                    view.isWageringEnabled(),
                    view.getScoreMultiplierPercent(),
                    !view.isMcrEightFanMinimum()
                )
            ).dimensions(rightX, 0, colW, 20).build(), y, 20);
            mcrEightBtn.active = canEditRule;
        } else {
            ButtonWidget stdInfoBtn = addScrollWidget(ButtonWidget.builder(
                Text.translatable("gui.ballsports.mahjong.rule_badge.riichi"),
                b -> {}
            ).dimensions(rightX, 0, colW, 20).build(), y, 20);
            stdInfoBtn.active = false;
        }
        if ("spirit_riichi".equals(view.getRuleId())) {
            for (int i = 0; i < 4; i++) {
                final int seat = i;
                MahjongSkill k = view.skill(i);
                if (i % 2 == 0) y += 23;
                ButtonWidget choice = addScrollWidget(ButtonWidget.builder(
                    Text.literal((i + 1) + " · ").append(Text.translatable(k.key())),
                    b -> MahjongNetwork.sendToServer(C2SMahjongActionPacket.selectSkill(tablePos, seat,
                        (k.ordinal() + (hasShiftDown() ? 14 : 1)) % MahjongSkill.values().length)))
                    .dimensions(i % 2 == 0 ? innerLeft : rightX, 0, colW, 20).build(), y, 20);
                choice.setTooltip(net.minecraft.client.gui.tooltip.Tooltip.of(Text.translatable(k.key() + ".desc")));
                choice.active = view.getPhase() == GamePhase.INIT && (seat == view.getViewerSeat()
                    || (view.isSeatOccupied(seat) && !view.isSeatHuman(seat) && canControl));
            }
        }
        y += 23;

        addScrollWidget(ButtonWidget.builder(
            Text.translatable(view.getDealerRuleOrdinal() == 0
                ? "button.ballsports.mahjong.dealer_dice"
                : "button.ballsports.mahjong.dealer_winner"),
            b -> sendRulePacket(
                view,
                view.getRuleId(),
                view.getHkMinFan(),
                view.getAiDifficulty(),
                view.getDealerRuleOrdinal() == 0 ? 1 : 0,
                view.isAllowTenpaiChange(),
                view.isSichuanExchangeTiles(),
                view.isMuteMaidVoice(),
                view.isHideHandsFromSpectators(),
                view.getAiActionSpeedPercent(),
                view.isWageringEnabled()
            )
        ).dimensions(innerLeft, 0, colW, 20).build(), y, 20);

        addScrollWidget(ButtonWidget.builder(
            Text.translatable(view.isAllowTenpaiChange()
                ? "button.ballsports.mahjong.tenpai_free"
                : "button.ballsports.mahjong.tenpai_lock"),
            b -> sendRulePacket(
                view,
                view.getRuleId(),
                view.getHkMinFan(),
                view.getAiDifficulty(),
                view.getDealerRuleOrdinal(),
                !view.isAllowTenpaiChange(),
                view.isSichuanExchangeTiles(),
                view.isMuteMaidVoice(),
                view.isHideHandsFromSpectators(),
                view.getAiActionSpeedPercent(),
                view.isWageringEnabled()
            )
        ).dimensions(rightX, 0, colW, 20).build(), y, 20);
        y += 23;

        ButtonWidget scoreMultBtn = addScrollWidget(ButtonWidget.builder(
            Text.translatable("button.ballsports.mahjong.score_multiplier",
                MahjongRuleSettings.formatScoreMultiplier(view.getScoreMultiplierPercent())),
            b -> sendRulePacket(
                view.getRuleId(),
                view.getHkMinFan(),
                view.getAiDifficulty(),
                view.getDealerRuleOrdinal(),
                view.isAllowTenpaiChange(),
                view.isSichuanExchangeTiles(),
                view.isMuteMaidVoice(),
                view.isHideHandsFromSpectators(),
                view.getAiActionSpeedPercent(),
                view.isWageringEnabled(),
                MahjongRuleSettings.nextScoreMultiplierPercent(view.getScoreMultiplierPercent()),
                view.isMcrEightFanMinimum()
            )
        ).dimensions(innerLeft, 0, colW, 20).build(), y, 20);
        scoreMultBtn.active = canEditRule;

        ButtonWidget wageringBtn = addScrollWidget(ButtonWidget.builder(
            Text.translatable(view.isWageringEnabled()
                ? "button.ballsports.mahjong.wagering_on"
                : "button.ballsports.mahjong.wagering_off"),
            b -> sendRulePacket(
                view,
                view.getRuleId(),
                view.getHkMinFan(),
                view.getAiDifficulty(),
                view.getDealerRuleOrdinal(),
                view.isAllowTenpaiChange(),
                view.isSichuanExchangeTiles(),
                view.isMuteMaidVoice(),
                view.isHideHandsFromSpectators(),
                view.getAiActionSpeedPercent(),
                !view.isWageringEnabled()
            )
        ).dimensions(rightX, 0, colW, 20).build(), y, 20);
        wageringBtn.active = canEditRule && !view.isWageringMatchActive();
        y += 25;

        // ---------- 2. 【AI 与牌桌】 ----------
        this.sectionLabels.add(new SectionLabel("gui.ballsports.mahjong.section.ai_table", y));
        y += 12;

        addScrollWidget(ButtonWidget.builder(
            Text.translatable("button.ballsports.mahjong.ai_difficulty", view.getAiDifficulty()),
            b -> sendRulePacket(
                view,
                view.getRuleId(),
                view.getHkMinFan(),
                nextDifficulty(view.getAiDifficulty()),
                view.getDealerRuleOrdinal(),
                view.isAllowTenpaiChange(),
                view.isSichuanExchangeTiles(),
                view.isMuteMaidVoice(),
                view.isHideHandsFromSpectators(),
                view.getAiActionSpeedPercent(),
                view.isWageringEnabled()
            )
        ).dimensions(innerLeft, 0, colW, 20).build(), y, 20);

        int speedPct = view.getAiActionSpeedPercent();
        int stepBtnW = 20;
        int midBtnW = colW - stepBtnW * 2 - 4;
        ButtonWidget minusSpeedBtn = addScrollWidget(ButtonWidget.builder(Text.literal("-"), b ->
            sendRulePacket(
                view,
                view.getRuleId(),
                view.getHkMinFan(),
                view.getAiDifficulty(),
                view.getDealerRuleOrdinal(),
                view.isAllowTenpaiChange(),
                view.isSichuanExchangeTiles(),
                view.isMuteMaidVoice(),
                view.isHideHandsFromSpectators(),
                MahjongRuleSettings.clampAiActionSpeedPercent(
                    speedPct - MahjongRuleSettings.AI_ACTION_SPEED_STEP_PERCENT),
                view.isWageringEnabled()
            )
        ).dimensions(rightX, 0, stepBtnW, 20).build(), y, 20);
        minusSpeedBtn.active = speedPct > MahjongRuleSettings.MIN_AI_ACTION_SPEED_PERCENT;

        addScrollWidget(ButtonWidget.builder(
            Text.translatable("button.ballsports.mahjong.ai_speed_short", speedPct),
            b -> sendRulePacket(
                view,
                view.getRuleId(),
                view.getHkMinFan(),
                view.getAiDifficulty(),
                view.getDealerRuleOrdinal(),
                view.isAllowTenpaiChange(),
                view.isSichuanExchangeTiles(),
                view.isMuteMaidVoice(),
                view.isHideHandsFromSpectators(),
                nextAiSpeedPercent(speedPct),
                view.isWageringEnabled()
            )
        ).dimensions(rightX + stepBtnW + 2, 0, midBtnW, 20).build(), y, 20);

        ButtonWidget plusSpeedBtn = addScrollWidget(ButtonWidget.builder(Text.literal("+"), b ->
            sendRulePacket(
                view,
                view.getRuleId(),
                view.getHkMinFan(),
                view.getAiDifficulty(),
                view.getDealerRuleOrdinal(),
                view.isAllowTenpaiChange(),
                view.isSichuanExchangeTiles(),
                view.isMuteMaidVoice(),
                view.isHideHandsFromSpectators(),
                MahjongRuleSettings.clampAiActionSpeedPercent(
                    speedPct + MahjongRuleSettings.AI_ACTION_SPEED_STEP_PERCENT),
                view.isWageringEnabled()
            )
        ).dimensions(rightX + stepBtnW + 4 + midBtnW, 0, stepBtnW, 20).build(), y, 20);
        plusSpeedBtn.active = speedPct < MahjongRuleSettings.MAX_AI_ACTION_SPEED_PERCENT;
        y += 23;

        addScrollWidget(ButtonWidget.builder(
            Text.translatable(view.isHideHandsFromSpectators()
                ? "button.ballsports.mahjong.hide_spectator_on"
                : "button.ballsports.mahjong.hide_spectator_off"),
            b -> sendRulePacket(
                view,
                view.getRuleId(),
                view.getHkMinFan(),
                view.getAiDifficulty(),
                view.getDealerRuleOrdinal(),
                view.isAllowTenpaiChange(),
                view.isSichuanExchangeTiles(),
                view.isMuteMaidVoice(),
                !view.isHideHandsFromSpectators(),
                view.getAiActionSpeedPercent(),
                view.isWageringEnabled()
            )
        ).dimensions(innerLeft, 0, maidAvail ? colW : fullW, 20).build(), y, 20);

        if (maidAvail) {
            addScrollWidget(ButtonWidget.builder(
                Text.translatable(view.isMuteMaidVoice()
                    ? "button.ballsports.mahjong.maid_voice_off"
                    : "button.ballsports.mahjong.maid_voice_on"),
                b -> sendRulePacket(
                    view,
                    view.getRuleId(),
                    view.getHkMinFan(),
                    view.getAiDifficulty(),
                    view.getDealerRuleOrdinal(),
                    view.isAllowTenpaiChange(),
                    view.isSichuanExchangeTiles(),
                    !view.isMuteMaidVoice(),
                    view.isHideHandsFromSpectators(),
                    view.getAiActionSpeedPercent(),
                    view.isWageringEnabled()
                )
            ).dimensions(rightX, 0, colW, 20).build(), y, 20);
            y += 23;

            addScrollWidget(ButtonWidget.builder(
                Text.translatable("button.ballsports.mahjong.invite_maids"),
                b -> MahjongNetwork.sendToServer(C2SMahjongActionPacket.inviteMaids(tablePos))
            ).dimensions(innerLeft, 0, colW, 20).build(), y, 20).active = canControl;

            addScrollWidget(ButtonWidget.builder(
                Text.translatable("button.ballsports.mahjong.dismiss_maids"),
                b -> MahjongNetwork.sendToServer(C2SMahjongActionPacket.dismissMaids(tablePos))
            ).dimensions(rightX, 0, colW, 20).build(), y, 20).active = canControl;
        }
        y += 25;

        // ---------- 3. 【视听与体验】 ----------
        this.sectionLabels.add(new SectionLabel("gui.ballsports.mahjong.section.av_exp", y));
        y += 12;

        addScrollWidget(ButtonWidget.builder(
            Text.translatable(BallSportsClientSettings.isMahjongParticleEffectsEnabled()
                ? "button.ballsports.mahjong.vfx_on"
                : "button.ballsports.mahjong.vfx_off"),
            b -> {
                BallSportsClientSettings.toggleMahjongParticleEffects();
                rebuild(MahjongNetwork.getClientView(tablePos));
            }
        ).dimensions(innerLeft, 0, colW, 20).build(), y, 20);

        addScrollWidget(ButtonWidget.builder(
            Text.translatable(BallSportsClientSettings.isMahjongVoiceEnabled()
                ? "button.ballsports.mahjong.voice_on"
                : "button.ballsports.mahjong.voice_off"),
            b -> {
                BallSportsClientSettings.toggleMahjongVoiceEnabled();
                rebuild(MahjongNetwork.getClientView(tablePos));
            }
        ).dimensions(rightX, 0, colW, 20).build(), y, 20);
        y += 23;

        addScrollWidget(ButtonWidget.builder(
            Text.translatable(BallSportsMatchConfig.isDisableMaidGuiDuringMatch()
                ? "button.ballsports.mahjong.maid_gui_off"
                : "button.ballsports.mahjong.maid_gui_on"),
            b -> ModNetworking.sendGlobalMatchRule(
                SportType.PINGPONG,
                BallSportsMatchConfig.RULE_DISABLE_MAID_GUI_DURING_MATCH,
                true, 1)
        ).dimensions(innerLeft, 0, fullW, 20).build(), y, 20);
        y += 24;

        this.totalContentH = y;
        applyScrollLayout();

        // ---------- 底部固定双行操作栏 ----------
        int footerRow1Y = this.panelTop + this.panelH - 50;
        int footerRow2Y = this.panelTop + this.panelH - 26;

        if (view.getViewerSeat() < 0) {
            this.addDrawableChild(ButtonWidget.builder(
                Text.translatable("button.ballsports.mahjong.sit"),
                b -> MahjongNetwork.sendToServer(C2SMahjongActionPacket.sit(tablePos))
            ).dimensions(innerLeft, footerRow1Y, colW, 20).build());
        } else {
            this.addDrawableChild(ButtonWidget.builder(
                Text.translatable("button.ballsports.mahjong.leave"),
                b -> {
                    MahjongNetwork.sendToServer(C2SMahjongActionPacket.leave(tablePos));
                    close();
                }
            ).dimensions(innerLeft, footerRow1Y, colW, 20).build());
        }

        ButtonWidget startBtn = ButtonWidget.builder(
            Text.translatable(view.getPhase() == GamePhase.INIT
                ? (view.isAllFourMaids()
                    ? "button.ballsports.mahjong.start_all_maids"
                    : "button.ballsports.mahjong.start")
                : "button.ballsports.mahjong.next_round"),
            b -> {
                if (view.getPhase() == GamePhase.INIT) {
                    MahjongNetwork.sendToServer(C2SMahjongActionPacket.startGame(tablePos));
                } else {
                    MahjongNetwork.sendToServer(C2SMahjongActionPacket.restartGame(tablePos));
                }
                close();
            }
        ).dimensions(rightX, footerRow1Y, colW, 20).build();
        startBtn.active = canEditRule && !view.getAnimState().isAnimatingStart() && view.canStartMatch() && canControl;
        this.addDrawableChild(startBtn);

        int gap3 = 6;
        int btnW3 = (fullW - gap3 * 2) / 3;
        int midX3 = innerLeft + btnW3 + gap3;
        int rightX3 = midX3 + btnW3 + gap3;

        this.addDrawableChild(ButtonWidget.builder(
            Text.translatable("button.ballsports.mahjong.apply_close"),
            b -> {
                sendRulePacket(
                    view,
                    view.getRuleId(),
                    view.getHkMinFan(),
                    view.getAiDifficulty(),
                    view.getDealerRuleOrdinal(),
                    view.isAllowTenpaiChange(),
                    view.isSichuanExchangeTiles(),
                    view.isMuteMaidVoice(),
                    view.isHideHandsFromSpectators(),
                    view.getAiActionSpeedPercent(),
                    view.isWageringEnabled()
                );
                close();
            }
        ).dimensions(innerLeft, footerRow2Y, btnW3, 20).build());

        this.forceEndBtn = this.addDrawableChild(ButtonWidget.builder(Text.empty(), b -> {
            long now = System.currentTimeMillis();
            if (forceEndConfirmUntilMs > 0L && now <= forceEndConfirmUntilMs) {
                forceEndConfirmUntilMs = 0L;
                MahjongNetwork.sendToServer(C2SMahjongActionPacket.forceEndRound(tablePos));
                refreshForceEndLabel();
            } else {
                forceEndConfirmUntilMs = now + FORCE_CONFIRM_TIMEOUT_MS;
                refreshForceEndLabel();
            }
        }).dimensions(midX3, footerRow2Y, btnW3, 20).build());
        this.forceEndBtn.active = (view.getPhase() != GamePhase.INIT) && canControl;
        if (!this.forceEndBtn.active) {
            forceEndConfirmUntilMs = 0L;
        }
        refreshForceEndLabel();

        this.addDrawableChild(ButtonWidget.builder(
            Text.translatable("button.ballsports.mahjong.close_popup"),
            b -> close()
        ).dimensions(rightX3, footerRow2Y, btnW3, 20).build());
    }

    private <T extends ClickableWidget> T addScrollWidget(T widget, int contentY, int height) {
        this.addDrawableChild(widget);
        this.scrollItems.add(new ScrollWidgetItem(widget, contentY, height));
        return widget;
    }

    private void applyScrollLayout() {
        int viewportH = Math.max(20, this.contentBottom - this.contentTop);
        this.maxScroll = Math.max(0, this.totalContentH - viewportH);
        if (this.scrollOffset > this.maxScroll) {
            this.scrollOffset = this.maxScroll;
        }
        if (this.scrollOffset < 0) {
            this.scrollOffset = 0;
        }
        for (int i = 0; i < this.scrollItems.size(); i++) {
            ScrollWidgetItem item = this.scrollItems.get(i);
            int screenY = this.contentTop + item.contentY - this.scrollOffset;
            item.widget.setY(screenY);
            item.widget.visible = (screenY >= this.contentTop - 2)
                && (screenY + item.height <= this.contentBottom + 2);
        }
    }

    private void refreshForceEndLabel() {
        if (this.forceEndBtn == null) {
            return;
        }
        if (forceEndConfirmUntilMs > 0L && System.currentTimeMillis() <= forceEndConfirmUntilMs) {
            this.forceEndBtn.setMessage(
                Text.translatable("button.ballsports.mahjong.force_end_confirm").formatted(Formatting.RED));
        } else if (!this.forceEndBtn.active) {
            this.forceEndBtn.setMessage(
                Text.translatable("button.ballsports.mahjong.force_end").formatted(Formatting.DARK_GRAY));
        } else {
            this.forceEndBtn.setMessage(
                Text.translatable("button.ballsports.mahjong.force_end").formatted(Formatting.GOLD));
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (this.maxScroll > 0) {
            if (verticalAmount < 0) {
                this.scrollOffset = Math.min(this.maxScroll, this.scrollOffset + 16);
                applyScrollLayout();
                return true;
            }
            if (verticalAmount > 0) {
                this.scrollOffset = Math.max(0, this.scrollOffset - 16);
                applyScrollLayout();
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        MahjongClientView view = MahjongNetwork.getClientView(tablePos);
        int left = this.panelLeft;
        int top = this.panelTop;

        context.fill(left, top, left + this.panelW, top + this.panelH, 0xD8101A14);
        context.drawBorder(left, top, this.panelW, this.panelH, 0xFF3A5243);
        context.fill(left, top, left + this.panelW, top + 2, 0xFFE2C062);

        context.drawTextWithShadow(this.textRenderer, this.title, left + 14, top + 8, 0xFFFFEA88);
        if (view != null) {
            Text summary = Text.translatable(
                view.getPhase() == GamePhase.INIT
                    ? "gui.ballsports.mahjong.status.idle"
                    : "gui.ballsports.mahjong.status.active",
                Text.translatable(ruleKey(view.getRuleId()))
            ).formatted(view.getPhase() == GamePhase.INIT ? Formatting.GREEN : Formatting.GOLD);
            int sw = this.textRenderer.getWidth(summary);
            context.drawTextWithShadow(this.textRenderer, summary, left + this.panelW - 14 - sw, top + 8, 0xFFFFFF);
        }

        context.fill(left + 10, this.contentTop - 2, left + this.panelW - 10, this.contentBottom + 2, 0x7A0C130F);
        context.drawBorder(left + 10, this.contentTop - 2, this.panelW - 20,
            this.contentBottom - this.contentTop + 4, 0x66405848);

        context.enableScissor(left + 11, this.contentTop, left + this.panelW - 11, this.contentBottom);
        for (int i = 0; i < this.sectionLabels.size(); i++) {
            SectionLabel sl = this.sectionLabels.get(i);
            int drawY = this.contentTop + sl.contentY - this.scrollOffset;
            context.drawTextWithShadow(this.textRenderer,
                Text.translatable(sl.key).formatted(Formatting.GOLD), left + 14, drawY + 1, 0xFFE2C062);
            context.fill(left + 14, drawY + 10, left + this.panelW - 16, drawY + 11, 0x44E2C062);
        }
        context.disableScissor();

        if (this.maxScroll > 0) {
            int barX = left + this.panelW - 8;
            int trackTop = this.contentTop;
            int trackH = Math.max(16, this.contentBottom - this.contentTop);
            context.fill(barX, trackTop, barX + 3, trackTop + trackH, 0x4425352C);
            int thumbH = Math.max(14, Math.round(trackH * (trackH / (float) Math.max(trackH, this.totalContentH))));
            int thumbY = trackTop + Math.round((trackH - thumbH) * (this.scrollOffset / (float) this.maxScroll));
            context.fill(barX, thumbY, barX + 3, thumbY + thumbH, 0xCC9CC9A8);
        }

        super.render(context, mouseX, mouseY, delta);
    }

    private static String ruleKey(String id) {
        if ("spirit_riichi".equals(id)) return "screen.ballsports.mahjong.rule.spirit_riichi";
        if (MahjongMode.isRiichi(id)) return "screen.ballsports.mahjong.rule.riichi";
        if ("guobiao".equals(id)) return "screen.ballsports.mahjong.rule.guobiao";
        if ("hk".equals(id)) return "screen.ballsports.mahjong.rule.hk";
        return "screen.ballsports.mahjong.rule.sichuan";
    }

    private static String nextRule(String cur) {
        for (int i = 0; i < RULES.length; i++) {
            if (RULES[i].equals(cur)) return RULES[(i + 1) % RULES.length];
        }
        return RULES[0];
    }

    private static int nextHkFan(int cur) {
        for (int i = 0; i < HK_FANS.length; i++) {
            if (HK_FANS[i] == cur) return HK_FANS[(i + 1) % HK_FANS.length];
        }
        return 3;
    }

    private static String nextDifficulty(String cur) {
        AIDifficulty[] vals = AIDifficulty.values();
        for (int i = 0; i < vals.length; i++) {
            if (vals[i].name().equals(cur)) return vals[(i + 1) % vals.length].name();
        }
        return AIDifficulty.NORMAL.name();
    }

    private static int nextAiSpeedPercent(int cur) {
        int[] presets = new int[] {50, 100, 150, 200, 300, 400};
        for (int i = 0; i < presets.length; i++) {
            if (cur == presets[i]) {
                return presets[(i + 1) % presets.length];
            }
        }
        return 100;
    }
}
