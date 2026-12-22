package io.github.hiroaaaa.ballsports.moleroulette.client;

import io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteBlockEntity;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleItemType;
import io.github.hiroaaaa.ballsports.moleroulette.core.MolePhase;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleRole;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteGeometry;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleViewSnapshot;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;

/**
 * Lightweight secret hiding & item-use panel for Mole Roulette.
 * Players can pick holes 1-3, ring decoy bell / place hole boards on a target hole,
 * trigger single-click items, confirm hide, or exit the match cleanly.
 */
public class MoleRouletteActionScreen extends Screen {
    private final BlockPos machinePos;
    private int pendingTargetItemSlot = -1;
    private int lastBuiltHash = 0;

    public MoleRouletteActionScreen(BlockPos machinePos) {
        super(Text.translatable("gui.ballsports.mole_roulette.title"));
        this.machinePos = machinePos;
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    private MoleRouletteBlockEntity machine() {
        MinecraftClient mc = this.client;
        if (mc == null || mc.world == null || machinePos == null) {
            return null;
        }
        BlockEntity be = mc.world.getBlockEntity(machinePos);
        return be instanceof MoleRouletteBlockEntity ? (MoleRouletteBlockEntity) be : null;
    }

    @Override
    protected void init() {
        rebuildWidgets();
    }

    @Override
    public void tick() {
        super.tick();
        MoleRouletteBlockEntity m = machine();
        if (m == null || m.getClientView() == null || !m.getClientView().phase.isRunning()) {
            this.close();
            return;
        }
        MoleViewSnapshot view = m.getClientView();
        int h = computeStateHash(view);
        if (h != lastBuiltHash) {
            rebuildWidgets();
        }
    }

    private int computeStateHash(MoleViewSnapshot view) {
        int h = view.phase.ordinal() * 31 + view.viewerRole.ordinal();
        h = h * 31 + view.hiddenHole;
        h = h * 31 + view.blockedHole;
        h = h * 31 + view.excludedMask;
        h = h * 31 + view.suspiciousMask;
        h = h * 31 + pendingTargetItemSlot;
        h = h * 31 + view.hp[0] * 7 + view.hp[1];
        if (view.viewerSide >= 0) {
            MoleItemType[] inv = view.items[view.viewerSide];
            h = h * 31 + inv.length;
            for (int i = 0; i < inv.length; i++) {
                h = h * 31 + inv[i].ordinal();
            }
        }
        return h;
    }

    private void rebuildWidgets() {
        clearChildren();
        MoleRouletteBlockEntity m = machine();
        if (m == null || m.getClientView() == null) {
            return;
        }
        MoleViewSnapshot view = m.getClientView();
        lastBuiltHash = computeStateHash(view);

        int cx = this.width / 2;
        int cy = this.height / 2;
        boolean myHideTurn = view.phase == MolePhase.HIDE_PHASE && view.viewerRole == MoleRole.HIDER;
        boolean myAttackTurn = view.phase == MolePhase.ATTACK_PHASE && view.viewerRole == MoleRole.ATTACKER;

        // Hole buttons (1 / 2 / 3)
        for (int h = 0; h < MoleRouletteGeometry.HOLE_COUNT; h++) {
            final int holeIdx = h;
            boolean blocked = view.isHoleBlocked(h);
            boolean suspicious = view.isHoleSuspicious(h);
            boolean selectedHide = myHideTurn && view.hiddenHole == h;
            boolean excluded = view.isHoleExcluded(h);

            String labelKey = pendingTargetItemSlot >= 0
                    ? "gui.ballsports.mole_roulette.btn.target_hole"
                    : (myHideTurn ? "gui.ballsports.mole_roulette.btn.hide_hole" : "gui.ballsports.mole_roulette.btn.attack_hole");
            Text btnText = Text.translatable(labelKey, h + 1);
            if (selectedHide) {
                btnText = btnText.copy().append(" ✓").formatted(Formatting.GREEN);
            } else if (blocked) {
                btnText = btnText.copy().append(" ✕").formatted(Formatting.GRAY);
            } else if (excluded) {
                btnText = btnText.copy().append(" !").formatted(Formatting.RED);
            } else if (suspicious) {
                btnText = btnText.copy().append(" ?").formatted(Formatting.YELLOW);
            }

            ButtonWidget holeBtn = ButtonWidget.builder(btnText, b -> {
                if (pendingTargetItemSlot >= 0) {
                    MoleRouletteClient.sendUseItem(machinePos, pendingTargetItemSlot, holeIdx);
                    pendingTargetItemSlot = -1;
                } else if (myHideTurn) {
                    MoleRouletteClient.sendSelectHide(machinePos, holeIdx);
                } else if (myAttackTurn) {
                    MoleRouletteClient.sendAttackHole(machinePos, holeIdx);
                }
            }).dimensions(cx - 126 + h * 86, cy - 28, 80, 24).build();

            if (pendingTargetItemSlot >= 0) {
                // HOLE_BOARD may target any hole for next round; DECOY_BELL requires unblocked empty hole.
                MoleItemType chosen = view.viewerSide >= 0 && pendingTargetItemSlot < view.items[view.viewerSide].length
                        ? view.items[view.viewerSide][pendingTargetItemSlot] : null;
                boolean canTarget = chosen == MoleItemType.HOLE_BOARD
                        || (chosen == MoleItemType.DECOY_BELL && !blocked && holeIdx != view.hiddenHole);
                holeBtn.active = canTarget;
            } else if (myHideTurn) {
                holeBtn.active = !blocked && !suspicious;
            } else if (myAttackTurn) {
                holeBtn.active = !blocked;
            } else {
                holeBtn.active = false;
            }
            addDrawableChild(holeBtn);
        }

        // Confirm hide button
        if (myHideTurn && pendingTargetItemSlot < 0) {
            ButtonWidget confirmBtn = ButtonWidget.builder(
                    Text.translatable("gui.ballsports.mole_roulette.btn.confirm_hide"),
                    b -> MoleRouletteClient.sendConfirmHide(machinePos, view.hiddenHole))
                    .dimensions(cx - 60, cy + 2, 120, 20).build();
            confirmBtn.active = view.hiddenHole >= 0 && !view.isHoleBlocked(view.hiddenHole);
            addDrawableChild(confirmBtn);
        } else if (pendingTargetItemSlot >= 0) {
            addDrawableChild(ButtonWidget.builder(
                    Text.translatable("gui.ballsports.mole_roulette.btn.cancel_target"),
                    b -> { pendingTargetItemSlot = -1; rebuildWidgets(); })
                    .dimensions(cx - 60, cy + 2, 120, 20).build());
        }

        // Player's own 4-slot item bar
        if (view.viewerSide >= 0) {
            MoleItemType[] inv = view.items[view.viewerSide];
            for (int slot = 0; slot < inv.length; slot++) {
                final int sIdx = slot;
                final MoleItemType item = inv[slot];
                boolean usableNow = item.isUsableIn(view.phase, view.viewerRole);
                ButtonWidget itemBtn = ButtonWidget.builder(
                        Text.translatable(item.getTranslationKey()),
                        b -> {
                            if (item.needsTargetHole()) {
                                pendingTargetItemSlot = sIdx;
                                rebuildWidgets();
                            } else {
                                MoleRouletteClient.sendUseItem(machinePos, sIdx, -1);
                            }
                        }).dimensions(cx - 140 + (slot % 2) * 144, cy + 30 + (slot / 2) * 24, 136, 20).build();
                itemBtn.active = usableNow;
                addDrawableChild(itemBtn);
            }
        }

        // Leave match button
        addDrawableChild(ButtonWidget.builder(
                Text.translatable("gui.ballsports.mole_roulette.btn.leave"),
                b -> {
                    MoleRouletteClient.sendLeave(machinePos);
                    this.close();
                }).dimensions(cx - 45, cy + 84, 90, 20).build());
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        this.renderBackground(context, mouseX, mouseY, delta);
        MoleRouletteBlockEntity m = machine();
        int cx = this.width / 2;
        int cy = this.height / 2;
        context.fill(cx - 150, cy - 82, cx + 150, cy + 110, 0xDF0F172A);
        context.drawBorder(cx - 150, cy - 82, 300, 192, 0xAAF59E0B);

        if (m != null && m.getClientView() != null) {
            MoleViewSnapshot view = m.getClientView();
            int sec = Math.max(0, (view.remainingTicks + 19) / 20);
            context.drawCenteredTextWithShadow(this.textRenderer,
                    Text.translatable("gui.ballsports.mole_roulette.title").formatted(Formatting.GOLD, Formatting.BOLD),
                    cx, cy - 72, 0xFFFFFF);
            context.drawCenteredTextWithShadow(this.textRenderer,
                    Text.translatable("hud.ballsports.mole_roulette.header",
                            view.roundNumber,
                            Text.translatable(view.phase.getTranslationKey()),
                            Text.translatable(view.viewerRole.getTranslationKey()),
                            sec),
                    cx, cy - 56, 0xFFCBD5E1);
            if (pendingTargetItemSlot >= 0) {
                context.drawCenteredTextWithShadow(this.textRenderer,
                        Text.translatable("gui.ballsports.mole_roulette.pick_target_hint").formatted(Formatting.YELLOW),
                        cx, cy - 42, 0xFFFFFF);
            } else if (view.phase == MolePhase.HIDE_PHASE && view.viewerRole == MoleRole.HIDER) {
                context.drawCenteredTextWithShadow(this.textRenderer,
                        Text.translatable("gui.ballsports.mole_roulette.hide_hint").formatted(Formatting.GREEN),
                        cx, cy - 42, 0xFFFFFF);
            }
        }
        super.render(context, mouseX, mouseY, delta);
    }
}
