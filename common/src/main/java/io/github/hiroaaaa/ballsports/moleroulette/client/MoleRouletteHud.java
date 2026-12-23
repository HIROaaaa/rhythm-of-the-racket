package io.github.hiroaaaa.ballsports.moleroulette.client;

import io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteBlockEntity;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleItemType;
import io.github.hiroaaaa.ballsports.moleroulette.core.MolePhase;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleRole;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteEngine;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteGeometry;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleViewSnapshot;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/**
 * Compact HUD overlay displaying both sides' HP, active roles, countdown timer,
 * public item inventories, active status buffs, and 3-hole clue states.
 */
public final class MoleRouletteHud {
    private MoleRouletteHud() {
    }

    public static boolean render(DrawContext context, MinecraftClient mc) {
        MoleRouletteBlockEntity machine = MoleRouletteClient.getHudMachine(mc);
        if (machine == null || machine.getClientView() == null) {
            return false;
        }
        MoleViewSnapshot view = machine.getClientView();
        if (!view.phase.isRunning()) {
            return false;
        }

        int w = mc.getWindow().getScaledWidth();
        int h = mc.getWindow().getScaledHeight();
        int cx = w / 2;

        // Top compact banner: Phase / Round / Role / Timer
        int sec = Math.max(0, (view.remainingTicks + 19) / 20);
        Text phaseText = Text.translatable(view.phase.getTranslationKey()).formatted(Formatting.GOLD, Formatting.BOLD);
        Text roleText = Text.translatable(view.viewerRole.getTranslationKey()).formatted(
                view.viewerRole == MoleRole.ATTACKER ? Formatting.RED
                        : (view.viewerRole == MoleRole.HIDER ? Formatting.GREEN : Formatting.GRAY));
        Text top = Text.translatable("hud.ballsports.mole_roulette.header",
                view.roundNumber, phaseText, roleText, sec);
        if (view.phase == MolePhase.DISCARD_OVERFLOW) top = phaseText;
        int topW = Math.max(180, mc.textRenderer.getWidth(top) + 16);
        context.fill(cx - topW / 2, 4, cx + topW / 2, 18, 0xD810141D);
        context.drawBorder(cx - topW / 2, 4, topW, 14, 0xAAF59E0B);
        context.drawCenteredTextWithShadow(mc.textRenderer, top, cx, 7, 0xFFFFFF);

        drawSideCard(context, mc, 6, 24, view, 0, machine.getClientSide0Name());
        drawSideCard(context, mc, w - 134, 24, view, 1, machine.getClientSide1Name());

        if (view.phase == MolePhase.DISCARD_OVERFLOW && view.viewerSide >= 0) {
            int count = view.items[view.viewerSide].length;
            int need = Math.max(0, count - MoleRouletteEngine.MAX_ITEMS);
            Text instruction = Text.translatable("hud.ballsports.mole_roulette." + (need > 0 ? "discard" : "waiting"));
            Text progress = Text.translatable("hud.ballsports.mole_roulette.remaining", need, count);
            int half = Math.max(mc.textRenderer.getWidth(instruction), mc.textRenderer.getWidth(progress)) / 2 + 9;
            int y = Math.max(70, h / 4);
            context.fill(cx-half, y, cx+half, y+(need > 0 ? 28 : 16), 0xE010141D);
            context.drawCenteredTextWithShadow(mc.textRenderer, instruction, cx, y+4, 0xFFFFCE64);
            if (need > 0) context.drawCenteredTextWithShadow(mc.textRenderer, progress, cx, y+16, 0xFFFFFFFF);
            return true;
        }

        // Bottom-center 3 hole clue chips + key hint
        int stripW = 216;
        int stripY = h - 54;
        context.fill(cx - stripW / 2, stripY, cx + stripW / 2, stripY + 22, 0xCC0E131D);
        context.drawBorder(cx - stripW / 2, stripY, stripW, 22, 0x8838BDF8);
        int aimed = MoleRouletteClient.getAimedHoleFor(machine.getPos());
        for (int i = 0; i < MoleRouletteGeometry.HOLE_COUNT; i++) {
            int bx = cx - 99 + i * 68;
            int bg = 0xCC1E293B;
            int border = i == aimed ? 0xFF38BDF8 : 0x66475569;
            String tag = "";
            if (view.isHoleBlocked(i)) {
                bg = 0xCC451A03;
                border = 0xFFF59E0B;
                tag = Text.translatable("hud.ballsports.mole_roulette.clue.blocked").getString();
            } else if (view.isHoleExcluded(i)) {
                bg = 0xCC450A0A;
                border = 0xFFEF4444;
                tag = Text.translatable("hud.ballsports.mole_roulette.clue.excluded").getString();
            } else if (view.isHoleSuspicious(i)) {
                bg = 0xCC422006;
                border = 0xFFFACC15;
                tag = Text.translatable("hud.ballsports.mole_roulette.clue.suspicious").getString();
            } else if (view.phase.isHiderConcealed() && view.hiddenHole == i) {
                bg = 0xCC052E16;
                border = 0xFF22C55E;
                tag = Text.translatable("hud.ballsports.mole_roulette.clue.hidden_here").getString();
            }
            context.fill(bx, stripY + 3, bx + 62, stripY + 19, bg);
            context.drawBorder(bx, stripY + 3, 62, 16, border);
            String label = (i + 1) + (tag.isEmpty() ? "" : " " + tag);
            context.drawCenteredTextWithShadow(mc.textRenderer, label, bx + 31, stripY + 7, 0xFFFFFFFF);
        }

        if (view.viewerSide >= 0 && view.phase == MolePhase.ATTACK_PHASE && view.viewerRole == MoleRole.ATTACKER) {
            Text hint = Text.translatable("hud.ballsports.mole_roulette.hint_attack").formatted(Formatting.AQUA);
            context.drawCenteredTextWithShadow(mc.textRenderer, hint, cx, stripY - 11, 0xFFFFFF);
        } else if (view.viewerSide >= 0 && view.phase == MolePhase.HIDE_PHASE && view.viewerRole == MoleRole.HIDER) {
            Text hint = Text.translatable("hud.ballsports.mole_roulette.hint_hide").formatted(Formatting.GREEN);
            context.drawCenteredTextWithShadow(mc.textRenderer, hint, cx, stripY - 11, 0xFFFFFF);
        } else if (view.phase.isResolve()) {
            Text resText = view.lastSubstituteTriggered
                    ? Text.translatable("hud.ballsports.mole_roulette.resolve_doll").formatted(Formatting.LIGHT_PURPLE, Formatting.BOLD)
                    : (view.phase == MolePhase.RESOLVE_HIT
                    ? Text.translatable("hud.ballsports.mole_roulette.resolve_hit", view.lastDamage).formatted(Formatting.RED, Formatting.BOLD)
                    : Text.translatable("hud.ballsports.mole_roulette.resolve_miss", view.lastDamage).formatted(Formatting.YELLOW, Formatting.BOLD));
            context.drawCenteredTextWithShadow(mc.textRenderer, resText, cx, stripY - 11, 0xFFFFFF);
        }
        return true;
    }

    private static void drawSideCard(DrawContext context, MinecraftClient mc, int x, int y,
                                     MoleViewSnapshot view, int side, String rawName) {
        int cardW = 128;
        int cardH = view.viewerSide == side ? 26 : 44;
        boolean isAtk = view.attackerSide == side;
        int border = isAtk ? 0xFFEF4444 : 0xFF22C55E;
        context.fill(x, y, x + cardW, y + cardH, 0xCC10141D);
        context.drawBorder(x, y, cardW, cardH, border);

        String name = (rawName == null || rawName.isEmpty()) ? ("P" + (side + 1)) : rawName;
        name = mc.textRenderer.trimToWidth(name, 74);
        String roleTag = isAtk ? "ATK" : "HID";
        context.drawTextWithShadow(mc.textRenderer, name, x + 5, y + 4, 0xFFFFFFFF);
        context.drawTextWithShadow(mc.textRenderer, roleTag, x + cardW - 24, y + 4, isAtk ? 0xFFFF7B7B : 0xFF6EE7B7);

        // 6-segment HP bar
        int hp = view.hp[side];
        for (int i = 0; i < MoleRouletteEngine.MAX_HP; i++) {
            int px = x + 5 + i * 11;
            int col = i < hp ? (hp <= 2 ? 0xFFEF4444 : (side == 0 ? 0xFFF97316 : 0xFF38BDF8)) : 0xFF1F2937;
            context.fill(px, y + 15, px + 9, y + 21, col);
        }
        if (view.helmetActive[side]) {
            context.drawTextWithShadow(mc.textRenderer, "🛡", x + 76, y + 14, 0xFF4ADE80);
        }
        if (isAtk && view.heavyMalletActive) {
            context.drawTextWithShadow(mc.textRenderer, "+1", x + 90, y + 14, 0xFFF87171);
        }
        if (!isAtk && view.substituteVisibleToViewer && view.viewerSide == side) {
            context.drawTextWithShadow(mc.textRenderer, "DOLL", x + 98, y + 14, 0xFFC084FC);
        }


        if (view.viewerSide == side) return;
        MoleItemType[] inv = view.items[side];
        for (int i = 0; i < inv.length; i++) {
            context.drawItem(io.github.hiroaaaa.ballsports.moleroulette.MoleRoulette.PROPS[inv[i].getId()].getDefaultStack(),
                    x + 5 + i * 20, y + 25);
        }
    }
}
