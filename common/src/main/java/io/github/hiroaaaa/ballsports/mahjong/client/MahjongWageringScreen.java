package io.github.hiroaaaa.ballsports.mahjong.client;

import io.github.hiroaaaa.ballsports.mahjong.core.wagering.MahjongWageringSession;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringItemEntry;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringMode;
import io.github.hiroaaaa.ballsports.mahjong.network.C2SMahjongActionPacket;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongClientView;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongNetwork;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongWageringScreenHandler;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;

import java.util.List;

/**
 * 麻将下注/跟注容器界面：
 * - 展示大局局数、下注模式（1P+3AI 2x vs 多人胜者通吃）、20s 实时倒计时、底注标杆与牌桌奖池；
 * - 玩家放入物品至 5 个暂存槽后点击 [确认下注/跟注] 或 [弃注 (Fold)]。
 */
public class MahjongWageringScreen extends HandledScreen<MahjongWageringScreenHandler> {

    private static final int BG_PANEL = 0xEE101A14;
    private static final int BORDER_PANEL = 0xFF3A5243;
    private static final int BORDER_GOLD = 0xFFE2C062;

    private ButtonWidget confirmBtn;
    private ButtonWidget foldBtn;
    private ItemStack cachedBenchStack = ItemStack.EMPTY;
    private String cachedBenchId = "";

    public MahjongWageringScreen(MahjongWageringScreenHandler handler, PlayerInventory inventory, Text title) {
        super(handler, inventory, title);
        this.backgroundWidth = 220;
        this.backgroundHeight = 216;
        this.titleX = 12;
        this.titleY = 7;
        this.playerInventoryTitleX = 29;
        this.playerInventoryTitleY = 119;
    }

    @Override
    protected void init() {
        super.init();
        int btnY = this.y + 95;
        this.confirmBtn = this.addDrawableChild(ButtonWidget.builder(
            Text.translatable("gui.ballsports.mahjong.wager.confirm"),
            b -> MahjongNetwork.sendToServer(C2SMahjongActionPacket.wagerConfirm(this.handler.getTablePos()))
        ).dimensions(this.x + 12, btnY, 94, 18).build());

        this.foldBtn = this.addDrawableChild(ButtonWidget.builder(
            Text.translatable("gui.ballsports.mahjong.wager.fold").formatted(Formatting.RED),
            b -> MahjongNetwork.sendToServer(C2SMahjongActionPacket.wagerFold(this.handler.getTablePos()))
        ).dimensions(this.x + 114, btnY, 94, 18).build());

        refreshButtonStates(MahjongNetwork.getClientView(this.handler.getTablePos()));
    }

    @Override
    protected void handledScreenTick() {
        super.handledScreenTick();
        MahjongClientView view = MahjongNetwork.getClientView(this.handler.getTablePos());
        if (view == null || !view.isWageringMatchActive() || !view.isWageringWindowActive() || !view.needsViewerWager()) {
            this.close();
            return;
        }
        refreshButtonStates(view);
    }

    private void refreshButtonStates(MahjongClientView view) {
        if (this.confirmBtn == null || this.foldBtn == null || view == null) {
            return;
        }
        boolean isFirst = view.getWageringHandNumber() <= 1;
        this.confirmBtn.setMessage(Text.translatable(isFirst
            ? "gui.ballsports.mahjong.wager.confirm"
            : "gui.ballsports.mahjong.wager.call"));
        boolean canSubmit = validateClientStaging(view) == null;
        this.confirmBtn.active = view.needsViewerWager() && canSubmit;
        this.foldBtn.active = view.needsViewerWager();
    }

    private Text validateClientStaging(MahjongClientView view) {
        List<ItemStack> staged = this.handler.peekNonEmptyStacks();
        if (staged.isEmpty()) {
            return Text.translatable("gui.ballsports.mahjong.wager.hint_empty");
        }
        if (view.getWageringMode() == WageringMode.SOLO_VS_AI) {
            return null;
        }
        String firstId = null;
        int totalCount = 0;
        for (int i = 0; i < staged.size(); i++) {
            ItemStack st = staged.get(i);
            String id = Registries.ITEM.getId(st.getItem()).toString();
            if (firstId == null) {
                firstId = id;
            } else if (!firstId.equals(id)) {
                return Text.translatable("message.ballsports.mahjong.wager_err_single_item_type");
            }
            totalCount += st.getCount();
        }
        String benchId = view.getWageringBenchmarkItemId();
        int benchCnt = view.getWageringBenchmarkCount();
        if (benchId != null && !benchId.isEmpty() && benchCnt > 0) {
            if (!benchId.equals(firstId) || totalCount != benchCnt) {
                ItemStack bs = resolveBenchmarkStack(benchId);
                String name = bs.isEmpty() ? benchId : bs.getName().getString();
                return Text.translatable("message.ballsports.mahjong.wager_err_match_benchmark", name, benchCnt);
            }
        }
        return null;
    }

    private ItemStack resolveBenchmarkStack(String itemId) {
        if (itemId == null || itemId.isEmpty()) {
            return ItemStack.EMPTY;
        }
        if (!itemId.equals(cachedBenchId)) {
            cachedBenchId = itemId;
            Identifier id = Identifier.tryParse(itemId);
            if (id != null && Registries.ITEM.containsId(id)) {
                cachedBenchStack = new ItemStack(Registries.ITEM.get(id));
            } else {
                cachedBenchStack = ItemStack.EMPTY;
            }
        }
        return cachedBenchStack;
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

        context.fill(left, top, left + this.backgroundWidth, top + this.backgroundHeight, BG_PANEL);
        context.drawBorder(left, top, this.backgroundWidth, this.backgroundHeight, BORDER_PANEL);
        context.fill(left, top, left + this.backgroundWidth, top + 2, BORDER_GOLD);

        MahjongClientView view = MahjongNetwork.getClientView(this.handler.getTablePos());
        if (view != null) {
            boolean solo = view.getWageringMode() == WageringMode.SOLO_VS_AI;
            Text modeText = Text.translatable(solo
                ? "gui.ballsports.mahjong.wager.mode_solo"
                : "gui.ballsports.mahjong.wager.mode_mp");
            context.drawTextWithShadow(this.textRenderer, modeText, left + 12, top + 20, solo ? 0xFFFFD868 : 0xFF8BEEC4);

            int ticks = view.getWageringCountdownTicks();
            int sec = Math.max(0, (ticks + 19) / 20);
            int secCol = sec <= 5 ? 0xFFFF6666 : (sec <= 10 ? 0xFFFFD868 : 0xFF7CE8B4);
            Text timerText = Text.translatable("gui.ballsports.mahjong.wager.timer", sec);
            int tw = this.textRenderer.getWidth(timerText);
            context.drawTextWithShadow(this.textRenderer, timerText, left + this.backgroundWidth - 12 - tw, top + 20, secCol);

            // 倒计时进度条
            int barX = left + 12;
            int barY = top + 31;
            int barW = this.backgroundWidth - 24;
            context.fill(barX, barY, barX + barW, barY + 4, 0xFF1A2820);
            float frac = Math.max(0.0F, Math.min(1.0F, ticks / (float) MahjongWageringSession.WAGER_WINDOW_TIMEOUT_TICKS));
            int fillW = Math.round(barW * frac);
            if (fillW > 0) {
                context.fill(barX, barY, barX + fillW, barY + 4, secCol);
            }

            // 标杆/奖池与四家状态区
            context.fill(left + 12, top + 38, left + this.backgroundWidth - 12, top + 57, 0x990A100D);
            context.drawBorder(left + 12, top + 38, this.backgroundWidth - 24, 19, 0xFF2D4035);

            String benchId = view.getWageringBenchmarkItemId();
            int benchCnt = view.getWageringBenchmarkCount();
            if (!solo && benchId != null && !benchId.isEmpty() && benchCnt > 0) {
                ItemStack bs = resolveBenchmarkStack(benchId);
                if (!bs.isEmpty()) {
                    context.drawItem(bs, left + 15, top + 40);
                }
                String bName = bs.isEmpty() ? benchId : bs.getName().getString();
                Text req = Text.translatable("gui.ballsports.mahjong.wager.benchmark_req", bName, benchCnt);
                context.drawTextWithShadow(this.textRenderer, req, left + 34, top + 44, 0xFFFFEA88);
            } else {
                List<WageringItemEntry> pot = view.getWageringPotSummary();
                int potTotal = 0;
                for (int i = 0; i < pot.size(); i++) {
                    potTotal += pot.get(i).getCount();
                }
                Text info = Text.translatable(
                    solo ? "gui.ballsports.mahjong.wager.solo_any" : "gui.ballsports.mahjong.wager.mp_first",
                    potTotal);
                context.drawTextWithShadow(this.textRenderer, info, left + 16, top + 44, 0xFFD4DDD8);
            }

            // 校验或引导提示
            Text err = validateClientStaging(view);
            Text prompt = err != null
                ? err
                : Text.translatable("gui.ballsports.mahjong.wager.ready_hint");
            int promptCol = err != null ? 0xFFFFC978 : 0xFF8BEEC4;
            context.drawCenteredTextWithShadow(this.textRenderer, prompt, left + this.backgroundWidth / 2, top + 60, promptCol);
        }

        // 5 个下注暂存槽
        for (int i = 0; i < MahjongWageringScreenHandler.WAGER_SLOT_COUNT; i++) {
            drawSlotFrame(context, left + 65 + i * 18, top + 72, 0xFFB89648);
        }

        // 玩家背包与快捷栏槽位
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                drawSlotFrame(context, left + 29 + col * 18, top + 130 + row * 18, 0xFF33473B);
            }
        }
        for (int col = 0; col < 9; col++) {
            drawSlotFrame(context, left + 29 + col * 18, top + 188, 0xFF3E5547);
        }
    }

    @Override
    protected void drawForeground(DrawContext context, int mouseX, int mouseY) {
        context.drawText(this.textRenderer, this.title, this.titleX, this.titleY, 0xFFFFEA88, true);
        MahjongClientView view = MahjongNetwork.getClientView(this.handler.getTablePos());
        if (view != null) {
            Text handTag = Text.translatable(
                view.getWageringHandNumber() <= 1
                    ? "gui.ballsports.mahjong.wager.ante_badge"
                    : "gui.ballsports.mahjong.wager.call_badge",
                view.getWageringHandNumber(),
                view.getWageringTargetHands()
            );
            int hw = this.textRenderer.getWidth(handTag);
            context.drawText(this.textRenderer, handTag, this.backgroundWidth - 12 - hw, this.titleY, 0xFFE2C062, true);
        }
        context.drawText(this.textRenderer, this.playerInventoryTitle,
            this.playerInventoryTitleX, this.playerInventoryTitleY, 0xFFB8C9BE, false);
    }

    private static void drawSlotFrame(DrawContext context, int slotX, int slotY, int borderColor) {
        context.fill(slotX - 1, slotY - 1, slotX + 17, slotY + 17, borderColor);
        context.fill(slotX, slotY, slotX + 16, slotY + 16, 0xFF1A251F);
    }
}
