package com.whale.ballsports.mahjong.client;

import com.whale.ballsports.mahjong.core.ai.AIDifficulty;
import com.whale.ballsports.mahjong.core.engine.GamePhase;
import com.whale.ballsports.mahjong.network.C2SMahjongActionPacket;
import com.whale.ballsports.mahjong.network.MahjongClientView;
import com.whale.ballsports.mahjong.network.MahjongNetwork;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;

/**
 * 轻量无黑底规则与座位配置界面：
 * 仅在 Shift+右键牌桌时弹出，支持切换四大规则、香港起和番数、AI 难度、入座/离座及开局。
 */
public class MahjongConfigScreen extends Screen {

    private static final String[] RULES = {"sichuan", "riichi", "guobiao", "hk"};
    private static final int[] HK_FANS = {0, 1, 3};

    private final BlockPos tablePos;
    private String lastSignature = "";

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
            .append(view.isMaidCompatAvailable()).append('|')
            .append(view.getViewerSeat()).append('|')
            .append(view.getPhase().name());
        for (int s = 0; s < 4; s++) {
            sb.append('|').append(view.isSeatOccupied(s)).append(':').append(view.getSeatName(s));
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
                                boolean muteMaidVoice) {
        MahjongNetwork.sendToServer(C2SMahjongActionPacket.setRule(
            tablePos,
            ruleId,
            hkMinFan,
            aiDifficulty,
            dealerRuleOrdinal,
            allowTenpaiChange,
            sichuanExchangeTiles,
            muteMaidVoice
        ));
    }

    private void rebuild(MahjongClientView view) {
        this.clearChildren();
        this.lastSignature = signatureOf(view);
        if (view == null) {
            return;
        }
        boolean maidAvail = view.isMaidCompatAvailable();
        int cx = this.width / 2;
        int cy = maidAvail ? (this.height / 2 - 96) : (this.height / 2 - 84);
        boolean canEditRule = (view.getPhase() == GamePhase.INIT || view.getPhase() == GamePhase.AGARI || view.getPhase() == GamePhase.RYUKYOKU);

        ButtonWidget ruleBtn = ButtonWidget.builder(
            Text.translatable("button.ballsports.mahjong.rule", Text.translatable(ruleKey(view.getRuleId()))),
            b -> sendRulePacket(
                view,
                nextRule(view.getRuleId()),
                view.getHkMinFan(),
                view.getAiDifficulty(),
                view.getDealerRuleOrdinal(),
                view.isAllowTenpaiChange(),
                view.isSichuanExchangeTiles(),
                view.isMuteMaidVoice()
            )
        ).dimensions(cx - 105, cy + 22, 210, 20).build();
        ruleBtn.active = canEditRule;
        this.addDrawableChild(ruleBtn);

        ButtonWidget hkBtn = ButtonWidget.builder(
            Text.translatable("button.ballsports.mahjong.hk_min_fan", view.getHkMinFan()),
            b -> sendRulePacket(
                view,
                view.getRuleId(),
                nextHkFan(view.getHkMinFan()),
                view.getAiDifficulty(),
                view.getDealerRuleOrdinal(),
                view.isAllowTenpaiChange(),
                view.isSichuanExchangeTiles(),
                view.isMuteMaidVoice()
            )
        ).dimensions(cx - 105, cy + 45, 102, 20).build();
        hkBtn.active = canEditRule && "hk".equals(view.getRuleId());
        this.addDrawableChild(hkBtn);

        ButtonWidget scExchangeBtn = ButtonWidget.builder(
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
                view.isMuteMaidVoice()
            )
        ).dimensions(cx + 3, cy + 45, 102, 20).build();
        scExchangeBtn.active = canEditRule && "sichuan".equals(view.getRuleId());
        this.addDrawableChild(scExchangeBtn);

        ButtonWidget dealerBtn = ButtonWidget.builder(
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
                view.isMuteMaidVoice()
            )
        ).dimensions(cx - 105, cy + 68, 102, 20).build();
        this.addDrawableChild(dealerBtn);

        ButtonWidget tenpaiBtn = ButtonWidget.builder(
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
                view.isMuteMaidVoice()
            )
        ).dimensions(cx + 3, cy + 68, 102, 20).build();
        this.addDrawableChild(tenpaiBtn);

        ButtonWidget aiBtn = ButtonWidget.builder(
            Text.translatable("button.ballsports.mahjong.ai_difficulty", view.getAiDifficulty()),
            b -> sendRulePacket(
                view,
                view.getRuleId(),
                view.getHkMinFan(),
                nextDifficulty(view.getAiDifficulty()),
                view.getDealerRuleOrdinal(),
                view.isAllowTenpaiChange(),
                view.isSichuanExchangeTiles(),
                view.isMuteMaidVoice()
            )
        ).dimensions(cx - 105, cy + 91, maidAvail ? 102 : 210, 20).build();
        this.addDrawableChild(aiBtn);

        if (maidAvail) {
            this.addDrawableChild(ButtonWidget.builder(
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
                    !view.isMuteMaidVoice()
                )
            ).dimensions(cx + 3, cy + 91, 102, 20).build());
        }

        int yAction = maidAvail ? (cy + 141) : (cy + 116);
        if (maidAvail) {
            this.addDrawableChild(ButtonWidget.builder(
                Text.translatable("button.ballsports.mahjong.invite_maids"),
                b -> MahjongNetwork.sendToServer(C2SMahjongActionPacket.inviteMaids(tablePos))
            ).dimensions(cx - 105, cy + 116, 102, 20).build());

            this.addDrawableChild(ButtonWidget.builder(
                Text.translatable("button.ballsports.mahjong.dismiss_maids"),
                b -> MahjongNetwork.sendToServer(C2SMahjongActionPacket.dismissMaids(tablePos))
            ).dimensions(cx + 3, cy + 116, 102, 20).build());
        }

        if (view.getViewerSeat() < 0) {
            this.addDrawableChild(ButtonWidget.builder(
                Text.translatable("button.ballsports.mahjong.sit"),
                b -> MahjongNetwork.sendToServer(C2SMahjongActionPacket.sit(tablePos))
            ).dimensions(cx - 105, yAction, 102, 20).build());
        } else {
            this.addDrawableChild(ButtonWidget.builder(
                Text.translatable("button.ballsports.mahjong.leave"),
                b -> {
                    MahjongNetwork.sendToServer(C2SMahjongActionPacket.leave(tablePos));
                    close();
                }
            ).dimensions(cx - 105, yAction, 102, 20).build());
        }

        ButtonWidget startBtn = ButtonWidget.builder(
            Text.translatable(view.getPhase() == GamePhase.INIT
                ? "button.ballsports.mahjong.start"
                : "button.ballsports.mahjong.next_round"),
            b -> {
                if (view.getPhase() == GamePhase.INIT) {
                    MahjongNetwork.sendToServer(C2SMahjongActionPacket.startGame(tablePos));
                } else {
                    MahjongNetwork.sendToServer(C2SMahjongActionPacket.restartGame(tablePos));
                }
                close();
            }
        ).dimensions(cx + 3, yAction, 102, 20).build();
        startBtn.active = canEditRule && !view.getAnimState().isAnimatingStart();
        this.addDrawableChild(startBtn);

        this.addDrawableChild(ButtonWidget.builder(
            Text.translatable("button.ballsports.mahjong.close_popup"),
            b -> close()
        ).dimensions(cx - 45, yAction + 25, 90, 20).build());
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        MahjongClientView view = MahjongNetwork.getClientView(tablePos);
        boolean maidAvail = view != null && view.isMaidCompatAvailable();
        int cx = this.width / 2;
        int cy = maidAvail ? (this.height / 2 - 96) : (this.height / 2 - 84);
        int boxH = maidAvail ? 194 : 169;
        context.fill(cx - 118, cy, cx + 118, cy + boxH, 0xA8101A14);
        context.fill(cx - 118, cy, cx + 118, cy + 2, 0xFFE2C062);
        context.drawCenteredTextWithShadow(this.textRenderer, this.title, cx, cy + 8, 0xFFFFEA88);
        super.render(context, mouseX, mouseY, delta);
    }

    private static String ruleKey(String id) {
        if ("riichi".equals(id)) return "screen.ballsports.mahjong.rule.riichi";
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
}
