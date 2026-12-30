package io.github.hiroaaaa.ballsports.mahjong.client;

import io.github.hiroaaaa.ballsports.mahjong.core.wagering.MahjongWageringSession;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringItemEntry;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringLoanLedger;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringMode;
import io.github.hiroaaaa.ballsports.mahjong.network.C2SMahjongActionPacket;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongClientView;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongNetwork;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongLoanManager;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongWageringScreenHandler;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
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
 * - 支持放入实物物品、使用贷款区（常见标准物品选择、数字直接输入、跨度步进与一键补齐）及欠款概览；
 * - 禁贷容器/潜影盒/收纳袋/不可堆叠/自定义附魔或组件物品。
 */
public class MahjongWageringScreen extends HandledScreen<MahjongWageringScreenHandler> {

    private static final int BG_PANEL = 0xEE101A14;
    private static final int BORDER_PANEL = 0xFF3A5243;
    private static final int BORDER_GOLD = 0xFFE2C062;
    private static final int[] LOAN_STEPS = new int[]{-64, -16, -1, 1, 16, 64};

    private ButtonWidget confirmBtn;
    private ButtonWidget foldBtn;
    private ButtonWidget loanItemBtn;
    private ButtonWidget loanFillBtn;
    private TextFieldWidget loanCountBox;
    private final ButtonWidget[] stepBtns = new ButtonWidget[LOAN_STEPS.length];

    private int presetLoanIdx = 3; // 默认 diamond
    private int loanCount = 0;
    private boolean suppressBoxListener = false;

    private ItemStack cachedBenchStack = ItemStack.EMPTY;
    private String cachedBenchId = "";
    private ItemStack cachedLoanStack = ItemStack.EMPTY;
    private String cachedLoanId = "";

    public MahjongWageringScreen(MahjongWageringScreenHandler handler, PlayerInventory inventory, Text title) {
        super(handler, inventory, title);
        this.backgroundWidth = 236;
        this.backgroundHeight = 266;
        this.titleX = 12;
        this.titleY = 7;
        this.playerInventoryTitleX = 37;
        this.playerInventoryTitleY = 174;
    }

    @Override
    protected void init() {
        super.init();

        int loanRow1Y = this.y + 95;
        this.loanItemBtn = this.addDrawableChild(ButtonWidget.builder(
            Text.empty(),
            b -> {
                presetLoanIdx = (presetLoanIdx + 1) % MahjongLoanManager.PRESET_LOAN_ITEM_IDS.length;
                refreshButtonStates(MahjongNetwork.getClientView(this.handler.getTablePos()));
            }
        ).dimensions(this.x + 15, loanRow1Y, 94, 17).build());

        this.loanCountBox = this.addDrawableChild(new TextFieldWidget(
            this.textRenderer, this.x + 112, loanRow1Y, 68, 17, Text.empty()));
        this.loanCountBox.setMaxLength(10);
        this.loanCountBox.setTextPredicate(s -> s.isEmpty() || s.chars().allMatch(Character::isDigit));
        this.loanCountBox.setChangedListener(text -> {
            if (suppressBoxListener) {
                return;
            }
            if (text == null || text.isEmpty()) {
                this.loanCount = 0;
            } else {
                try {
                    long parsed = Long.parseLong(text);
                    this.loanCount = (int) Math.max(0L, Math.min((long) WageringLoanLedger.MAX_SAFE_COUNT, parsed));
                } catch (NumberFormatException ignored) {
                    this.loanCount = WageringLoanLedger.MAX_SAFE_COUNT;
                }
            }
            refreshButtonStates(MahjongNetwork.getClientView(this.handler.getTablePos()));
        });
        setLoanCountValue(this.loanCount, false);

        this.loanFillBtn = this.addDrawableChild(ButtonWidget.builder(
            Text.translatable("gui.ballsports.mahjong.wager.loan_fill"),
            b -> {
                MahjongClientView view = MahjongNetwork.getClientView(this.handler.getTablePos());
                if (view != null) {
                    int deficit = computeBenchmarkDeficit(view);
                    setLoanCountValue(deficit, true);
                    refreshButtonStates(view);
                }
            }
        ).dimensions(this.x + 183, loanRow1Y, 38, 17).build());

        int stepY = this.y + 116;
        int stepX = this.x + 17;
        for (int i = 0; i < LOAN_STEPS.length; i++) {
            final int delta = LOAN_STEPS[i];
            String lbl = delta > 0 ? "+" + delta : String.valueOf(delta);
            this.stepBtns[i] = this.addDrawableChild(ButtonWidget.builder(
                Text.literal(lbl),
                b -> {
                    long next = Math.max(0L, Math.min((long) WageringLoanLedger.MAX_SAFE_COUNT, (long) this.loanCount + delta));
                    setLoanCountValue((int) next, true);
                    refreshButtonStates(MahjongNetwork.getClientView(this.handler.getTablePos()));
                }
            ).dimensions(stepX + i * 34, stepY, 32, 16).build());
        }

        int btnY = this.y + 153;
        this.confirmBtn = this.addDrawableChild(ButtonWidget.builder(
            Text.translatable("gui.ballsports.mahjong.wager.confirm"),
            b -> submitConfirm()
        ).dimensions(this.x + 12, btnY, 102, 18).build());

        this.foldBtn = this.addDrawableChild(ButtonWidget.builder(
            Text.translatable("gui.ballsports.mahjong.wager.fold").formatted(Formatting.RED),
            b -> MahjongNetwork.sendToServer(C2SMahjongActionPacket.wagerFold(this.handler.getTablePos()))
        ).dimensions(this.x + 122, btnY, 102, 18).build());

        refreshButtonStates(MahjongNetwork.getClientView(this.handler.getTablePos()));
    }

    private void setLoanCountValue(int value, boolean updateTextBox) {
        this.loanCount = Math.max(0, Math.min(WageringLoanLedger.MAX_SAFE_COUNT, value));
        if (updateTextBox && this.loanCountBox != null) {
            this.suppressBoxListener = true;
            this.loanCountBox.setText(String.valueOf(this.loanCount));
            this.suppressBoxListener = false;
        }
    }

    private void submitConfirm() {
        MahjongClientView view = MahjongNetwork.getClientView(this.handler.getTablePos());
        String loanId = resolveEffectiveLoanItemId(view);
        MahjongNetwork.sendToServer(C2SMahjongActionPacket.wagerConfirm(
            this.handler.getTablePos(),
            this.loanCount > 0 ? loanId : "",
            this.loanCount
        ));
    }

    private int computeBenchmarkDeficit(MahjongClientView view) {
        if (view == null) {
            return 0;
        }
        String benchId = view.getWageringBenchmarkItemId();
        int benchCnt = view.getWageringBenchmarkCount();
        if (benchId == null || benchId.isEmpty() || benchCnt <= 0) {
            return 0;
        }
        int realMatching = 0;
        List<ItemStack> staged = this.handler.peekNonEmptyStacks();
        for (int i = 0; i < staged.size(); i++) {
            ItemStack st = staged.get(i);
            String id = Registries.ITEM.getId(st.getItem()).toString();
            if (benchId.equals(id)) {
                realMatching = WageringLoanLedger.saturatedAdd(realMatching, st.getCount());
            }
        }
        return Math.max(0, benchCnt - realMatching);
    }

    private String resolveEffectiveLoanItemId(MahjongClientView view) {
        if (view != null && view.getWageringMode() == WageringMode.MULTIPLAYER) {
            String benchId = view.getWageringBenchmarkItemId();
            if (benchId != null && !benchId.isEmpty()) {
                return benchId;
            }
        }
        List<ItemStack> staged = this.handler.peekNonEmptyStacks();
        if (!staged.isEmpty()) {
            return Registries.ITEM.getId(staged.get(0).getItem()).toString();
        }
        return MahjongLoanManager.PRESET_LOAN_ITEM_IDS[presetLoanIdx];
    }

    private boolean isLoanItemSelectionLocked(MahjongClientView view) {
        if (view != null && view.getWageringMode() == WageringMode.MULTIPLAYER
            && view.getWageringBenchmarkItemId() != null
            && !view.getWageringBenchmarkItemId().isEmpty()) {
            return true;
        }
        return !this.handler.peekNonEmptyStacks().isEmpty();
    }

    @Override
    protected void handledScreenTick() {
        super.handledScreenTick();
        MahjongClientView view = MahjongNetwork.getClientView(this.handler.getTablePos());
        if (view == null || !view.waiting.isEmpty() || !view.isWageringMatchActive() || !view.isWageringWindowActive() || !view.needsViewerWager()) {
            this.close();
            return;
        }
        refreshButtonStates(view);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (this.loanCountBox != null && this.loanCountBox.isFocused()) {
            if (keyCode == 256) {
                this.loanCountBox.setFocused(false);
                return true;
            }
            if (this.client != null && this.client.options.inventoryKey.matchesKey(keyCode, scanCode)) {
                return true;
            }
            if (this.loanCountBox.keyPressed(keyCode, scanCode, modifiers)) {
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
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

        String loanId = resolveEffectiveLoanItemId(view);
        ItemStack loanStack = resolveItemStack(loanId, true);
        String loanName = loanStack.isEmpty() ? loanId : loanStack.getName().getString();
        if (this.loanItemBtn != null) {
            this.loanItemBtn.setMessage(Text.literal("  " + loanName));
            this.loanItemBtn.active = !isLoanItemSelectionLocked(view);
        }
        if (this.loanFillBtn != null) {
            String benchId = view.getWageringBenchmarkItemId();
            boolean hasBench = view.getWageringMode() == WageringMode.MULTIPLAYER
                && benchId != null && !benchId.isEmpty() && view.getWageringBenchmarkCount() > 0;
            this.loanFillBtn.active = hasBench;
        }
        for (int i = 0; i < this.stepBtns.length; i++) {
            if (this.stepBtns[i] != null) {
                if (LOAN_STEPS[i] < 0) {
                    this.stepBtns[i].active = this.loanCount > 0;
                } else {
                    this.stepBtns[i].active = this.loanCount < WageringLoanLedger.MAX_SAFE_COUNT;
                }
            }
        }
    }

    private Text validateClientStaging(MahjongClientView view) {
        List<ItemStack> staged = this.handler.peekNonEmptyStacks();
        if (staged.isEmpty() && this.loanCount <= 0) {
            return Text.translatable("gui.ballsports.mahjong.wager.hint_empty");
        }
        if (this.loanCount > 0) {
            if (!staged.isEmpty() && !MahjongLoanManager.isStackEligibleForLoanTemplate(staged.get(0))) {
                return Text.translatable("message.ballsports.mahjong.loan_err_forbidden_item");
            }
            String loanId = resolveEffectiveLoanItemId(view);
            if (!MahjongLoanManager.isItemIdEligibleForLoan(loanId)) {
                return Text.translatable("message.ballsports.mahjong.loan_err_forbidden_item");
            }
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
            totalCount = WageringLoanLedger.saturatedAdd(totalCount, st.getCount());
        }
        if (this.loanCount > 0) {
            String loanId = resolveEffectiveLoanItemId(view);
            if (firstId == null) {
                firstId = loanId;
            } else if (!firstId.equals(loanId)) {
                return Text.translatable("message.ballsports.mahjong.wager_err_single_item_type");
            }
            totalCount = WageringLoanLedger.saturatedAdd(totalCount, this.loanCount);
        }

        String benchId = view.getWageringBenchmarkItemId();
        int benchCnt = view.getWageringBenchmarkCount();
        if (benchId != null && !benchId.isEmpty() && benchCnt > 0) {
            if (!benchId.equals(firstId) || totalCount != benchCnt) {
                ItemStack bs = resolveItemStack(benchId, false);
                String name = bs.isEmpty() ? benchId : bs.getName().getString();
                return Text.translatable("message.ballsports.mahjong.wager_err_match_benchmark", name, benchCnt);
            }
        }
        return null;
    }

    private ItemStack resolveItemStack(String itemId, boolean isLoanCache) {
        if (itemId == null || itemId.isEmpty()) {
            return ItemStack.EMPTY;
        }
        String cachedId = isLoanCache ? cachedLoanId : cachedBenchId;
        if (!itemId.equals(cachedId)) {
            Identifier id = Identifier.tryParse(itemId);
            ItemStack resolved = (id != null && Registries.ITEM.containsId(id))
                ? new ItemStack(Registries.ITEM.get(id))
                : ItemStack.EMPTY;
            if (isLoanCache) {
                cachedLoanId = itemId;
                cachedLoanStack = resolved;
            } else {
                cachedBenchId = itemId;
                cachedBenchStack = resolved;
            }
        }
        return isLoanCache ? cachedLoanStack : cachedBenchStack;
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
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
                ItemStack bs = resolveItemStack(benchId, false);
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
                    potTotal = WageringLoanLedger.saturatedAdd(potTotal, pot.get(i).getCount());
                }
                Text info = Text.translatable(
                    solo ? "gui.ballsports.mahjong.wager.solo_any" : "gui.ballsports.mahjong.wager.mp_first",
                    potTotal);
                context.drawTextWithShadow(this.textRenderer, info, left + 16, top + 44, 0xFFD4DDD8);
            }

            Text err = validateClientStaging(view);
            Text prompt = err != null
                ? err
                : Text.translatable("gui.ballsports.mahjong.wager.ready_hint");
            int promptCol = err != null ? 0xFFFFC978 : 0xFF8BEEC4;
            context.drawCenteredTextWithShadow(this.textRenderer, prompt, left + this.backgroundWidth / 2, top + 60, promptCol);

            // 贷款面板背景框
            context.fill(left + 12, top + 92, left + this.backgroundWidth - 12, top + 136, 0x990D1612);
            context.drawBorder(left + 12, top + 92, this.backgroundWidth - 24, 44, 0xFF314A3C);

            // 债务概览行
            List<WageringItemEntry> debts = view.getViewerLoanDebts();
            Text debtText;
            int debtCol;
            if (debts.isEmpty()) {
                debtText = Text.translatable("gui.ballsports.mahjong.wager.debt_none");
                debtCol = 0xFF8CA396;
            } else {
                StringBuilder sb = new StringBuilder();
                int shown = Math.min(2, debts.size());
                for (int i = 0; i < shown; i++) {
                    WageringItemEntry d = debts.get(i);
                    ItemStack ds = resolveItemStack(d.getItemId(), false);
                    String dn = ds.isEmpty() ? d.getItemId() : ds.getName().getString();
                    if (sb.length() > 0) sb.append(", ");
                    sb.append(dn).append(" x").append(d.getCount());
                }
                if (debts.size() > shown) {
                    sb.append(" (+").append(debts.size() - shown).append(")");
                }
                debtText = Text.translatable("gui.ballsports.mahjong.wager.debt_summary", sb.toString());
                debtCol = 0xFFFFB040;
            }
            context.drawTextWithShadow(this.textRenderer, debtText, left + 14, top + 140, debtCol);
        }

        // 5 个下注暂存槽
        for (int i = 0; i < MahjongWageringScreenHandler.WAGER_SLOT_COUNT; i++) {
            drawSlotFrame(context, left + 73 + i * 18, top + 71, 0xFFB89648);
        }

        // 玩家背包与快捷栏槽位
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                drawSlotFrame(context, left + 37 + col * 18, top + 185 + row * 18, 0xFF33473B);
            }
        }
        for (int col = 0; col < 9; col++) {
            drawSlotFrame(context, left + 37 + col * 18, top + 243, 0xFF3E5547);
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

            String loanId = resolveEffectiveLoanItemId(view);
            ItemStack icon = resolveItemStack(loanId, true);
            if (!icon.isEmpty()) {
                context.drawItem(icon, 16, 95);
            }
        }
        context.drawText(this.textRenderer, this.playerInventoryTitle,
            this.playerInventoryTitleX, this.playerInventoryTitleY, 0xFFB8C9BE, false);
    }

    private static void drawSlotFrame(DrawContext context, int slotX, int slotY, int borderColor) {
        context.fill(slotX - 1, slotY - 1, slotX + 17, slotY + 17, borderColor);
        context.fill(slotX, slotY, slotX + 16, slotY + 16, 0xFF1A251F);
    }
}
