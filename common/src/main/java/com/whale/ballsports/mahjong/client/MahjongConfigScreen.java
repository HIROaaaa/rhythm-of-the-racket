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
        return view.getRuleId() + "|" + view.getHkMinFan() + "|" + view.getAiDifficulty()
            + "|" + view.getViewerSeat() + "|" + view.getPhase().name();
    }

    private void rebuild(MahjongClientView view) {
        this.clearChildren();
        this.lastSignature = signatureOf(view);
        if (view == null) {
            return;
        }
        int cx = this.width / 2;
        int cy = this.height / 2 - 58;
        boolean canEditRule = (view.getPhase() == GamePhase.INIT || view.getPhase() == GamePhase.AGARI || view.getPhase() == GamePhase.RYUKYOKU);

        ButtonWidget ruleBtn = ButtonWidget.builder(
            Text.literal("规则：" + ruleLabel(view.getRuleId())),
            b -> {
                String next = nextRule(view.getRuleId());
                MahjongNetwork.sendToServer(C2SMahjongActionPacket.setRule(tablePos, next, view.getHkMinFan(), view.getAiDifficulty()));
            }
        ).dimensions(cx - 105, cy, 210, 20).build();
        ruleBtn.active = canEditRule;
        this.addDrawableChild(ruleBtn);

        ButtonWidget hkBtn = ButtonWidget.builder(
            Text.literal("港式起和：" + view.getHkMinFan() + " 番"),
            b -> {
                int nextFan = nextHkFan(view.getHkMinFan());
                MahjongNetwork.sendToServer(C2SMahjongActionPacket.setRule(tablePos, view.getRuleId(), nextFan, view.getAiDifficulty()));
            }
        ).dimensions(cx - 105, cy + 24, 102, 20).build();
        hkBtn.active = canEditRule && "hk".equals(view.getRuleId());
        this.addDrawableChild(hkBtn);

        ButtonWidget aiBtn = ButtonWidget.builder(
            Text.literal("AI：" + view.getAiDifficulty()),
            b -> {
                String nextDiff = nextDifficulty(view.getAiDifficulty());
                MahjongNetwork.sendToServer(C2SMahjongActionPacket.setRule(tablePos, view.getRuleId(), view.getHkMinFan(), nextDiff));
            }
        ).dimensions(cx + 3, cy + 24, 102, 20).build();
        aiBtn.active = canEditRule;
        this.addDrawableChild(aiBtn);

        int yRow = cy + 52;
        if (view.getViewerSeat() < 0) {
            this.addDrawableChild(ButtonWidget.builder(
                Text.translatable("button.ballsports.mahjong.sit"),
                b -> MahjongNetwork.sendToServer(C2SMahjongActionPacket.sit(tablePos))
            ).dimensions(cx - 105, yRow, 102, 20).build());
        } else {
            this.addDrawableChild(ButtonWidget.builder(
                Text.translatable("button.ballsports.mahjong.leave"),
                b -> {
                    MahjongNetwork.sendToServer(C2SMahjongActionPacket.leave(tablePos));
                    close();
                }
            ).dimensions(cx - 105, yRow, 102, 20).build());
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
        ).dimensions(cx + 3, yRow, 102, 20).build();
        startBtn.active = canEditRule && !view.getAnimState().isAnimatingStart();
        this.addDrawableChild(startBtn);

        this.addDrawableChild(ButtonWidget.builder(
            Text.translatable("button.ballsports.mahjong.close_popup"),
            b -> close()
        ).dimensions(cx - 45, yRow + 28, 90, 20).build());
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        int cx = this.width / 2;
        int cy = this.height / 2 - 84;
        context.fill(cx - 118, cy, cx + 118, cy + 136, 0xA8101A14);
        context.fill(cx - 118, cy, cx + 118, cy + 2, 0xFFE2C062);
        context.drawCenteredTextWithShadow(this.textRenderer, this.title, cx, cy + 8, 0xFFFFEA88);
        super.render(context, mouseX, mouseY, delta);
    }

    private static String ruleLabel(String id) {
        if ("riichi".equals(id)) return "日本立直麻将";
        if ("guobiao".equals(id)) return "国标麻将 (8番)";
        if ("hk".equals(id)) return "香港清章";
        return "四川血战到底";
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
