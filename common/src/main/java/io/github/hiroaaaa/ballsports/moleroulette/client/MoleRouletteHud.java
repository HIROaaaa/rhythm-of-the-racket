package io.github.hiroaaaa.ballsports.moleroulette.client;

import io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteBlockEntity;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleGameMode;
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
        if (mc.currentScreen instanceof MoleRouletteSettingsScreen) return false;
        MoleRouletteBlockEntity machine = MoleRouletteClient.getHudMachine(mc);
        if (machine == null || machine.getClientView() == null) {
            return false;
        }
        MoleViewSnapshot view = machine.getClientView();
        if (!view.phase.isRunning()) {
            return false;
        }
        MoleRouletteClientAnimator.ResolveAnim anim = MoleRouletteClientAnimator.getMachineAnim(machine.getPos());
        double animTick = anim != null ? anim.tick() : view.resolveElapsedTicks;
        boolean revealed = view.isResultRevealed(animTick);

        int w = mc.getWindow().getScaledWidth();
        int h = mc.getWindow().getScaledHeight();
        if (view.isSpectator && view.viewerSide < 0) {
            renderSpectatorHud(context, mc, w, h, view, machine, animTick, revealed);
            return true;
        }
        MoleRouletteGeometry.HudLayout layout = new MoleRouletteGeometry.HudLayout(w, h);
        if (layout.scale <= 0) return false;
        context.getMatrices().push();
        context.getMatrices().scale(layout.scale, layout.scale, 1);
        w = layout.width;
        int cx = w / 2;

        // Top compact banner: Phase / Round / Role / Timer
        if (cachedView != view || language != net.minecraft.util.Language.getInstance()) {
            cachedView = view;
            language = net.minecraft.util.Language.getInstance();
            banner = header(view, machine);
            if (view.phase == MolePhase.DISCARD_OVERFLOW && view.viewerSide >= 0) {
                int count = view.items[view.viewerSide].length;
                int need = Math.max(0, count - MoleRouletteEngine.MAX_ITEMS);
                discard = Text.translatable("hud.ballsports.mole_roulette." + (need > 0 ? "discard" : "waiting"))
                        .formatted(Formatting.GOLD);
                remaining = need > 0 ? Text.translatable("hud.ballsports.mole_roulette.remaining", need, count) : null;
            }
            for (int i = 0; i < clues.length; i++) clues[i] = Text.literal(label(view, i));
        }
        if (view.phase.isResolve()) {
            resText = resolveBanner(view, revealed, animTick);
        }
        int topW = 262;
        context.fill(cx - topW / 2, 4, cx + topW / 2, 18, 0xD810141D);
        context.drawBorder(cx - topW / 2, 4, topW, 14, 0xAAF59E0B);
        fit(context, mc, banner, cx, 7, 252);

        drawSideCard(context, mc, 6, 24, view, 0, machine.getClientSide0Name(), animTick, revealed);
        drawSideCard(context, mc, w - 134, 24, view, 1, machine.getClientSide1Name(), animTick, revealed);

        int stripY = layout.stripY;
        if (view.phase.isHiderConcealed()) {
            int aimed = MoleRouletteClient.getAimedHoleFor(machine.getPos());
            for (int i = 0; i < 3; i++) {
                int bx = cx - 114 + i * 77;
                int border = view.isHoleBlocked(i) || view.isHoleExcluded(i) ? 0xFFEF4444
                        : i == aimed ? 0xFF38BDF8 : view.isHoleSuspicious(i) ? 0xFFFACC15 : 0x99475569;
                context.fill(bx, stripY, bx+74, stripY+20, 0xDD10141D);
                context.drawBorder(bx, stripY, 74, 20, border);
                fit(context, mc, clues[i], bx+37, stripY+6, 68);
            }
        }
        if (view.phase == MolePhase.DISCARD_OVERFLOW && view.viewerSide >= 0) {
            int y = layout.discardY;
            context.fill(cx-114, y, cx+114, y+28, 0xE010141D);
            fit(context, mc, discard, cx, y+4, 218);
            if (remaining != null) fit(context, mc, remaining, cx, y+16, 218);
        }
        if (view.viewerSide >= 0 && view.phase == MolePhase.ATTACK_PHASE && view.viewerRole == MoleRole.ATTACKER) {
            fit(context, mc, ATTACK, cx, layout.discardY, 220);
        } else if (view.viewerSide >= 0 && view.phase == MolePhase.HIDE_PHASE && view.viewerRole == MoleRole.HIDER) {
            fit(context, mc, HIDE, cx, layout.discardY, 220);
        } else if (view.phase.isResolve()) {
            fit(context, mc, resText, cx, stripY, 220);
        }
        context.getMatrices().pop();
        return true;
    }

    private static Text resolveBanner(MoleViewSnapshot view, boolean revealed, double animTick) {
        if (!revealed) {
            if (view.attackerTailSlam) {
                return Text.translatable("hud.ballsports.mole_roulette.pending_slam").formatted(Formatting.GOLD, Formatting.BOLD);
            }
            if (view.phase == MolePhase.RESOLVE_HIT && view.animationVariant.isTailPull()) {
                return Text.translatable("hud.ballsports.mole_roulette.pending_fling").formatted(Formatting.GOLD, Formatting.BOLD);
            }
            if (view.phase == MolePhase.RESOLVE_MISS && animTick >= io.github.hiroaaaa.ballsports.moleroulette.core.MoleAnimationTimeline.IMPACT) {
                return Text.translatable("hud.ballsports.mole_roulette.pending_counter").formatted(Formatting.YELLOW, Formatting.BOLD);
            }
            return Text.translatable("hud.ballsports.mole_roulette.pending_swing").formatted(Formatting.AQUA, Formatting.BOLD);
        }
        if (view.lastSubstituteTriggered) {
            return Text.translatable("hud.ballsports.mole_roulette.resolve_doll").formatted(Formatting.LIGHT_PURPLE, Formatting.BOLD);
        }
        if (view.lastThornTriggered) {
            return Text.translatable("hud.ballsports.mole_roulette.resolve_thorn", MoleRouletteEngine.THORN_REFLECT_DAMAGE)
                    .formatted(Formatting.LIGHT_PURPLE, Formatting.BOLD);
        }
        return view.phase == MolePhase.RESOLVE_HIT
                ? Text.translatable("hud.ballsports.mole_roulette.resolve_hit", view.lastDamage).formatted(Formatting.RED, Formatting.BOLD)
                : Text.translatable("hud.ballsports.mole_roulette.resolve_miss", view.lastDamage).formatted(Formatting.YELLOW, Formatting.BOLD);
    }

    private static void renderSpectatorHud(DrawContext context, MinecraftClient mc, int w, int h,
                                           MoleViewSnapshot view, MoleRouletteBlockEntity machine,
                                           double animTick, boolean revealed) {
        float scale = Math.min(1.0F, Math.min(w / 420.0F, h / 180.0F));
        context.getMatrices().push();
        context.getMatrices().scale(scale, scale, 1.0F);
        int sw = (int) (w / scale);
        int cx = sw / 2;
        int sec = Math.max(0, (view.remainingTicks + 19) / 20);
        Text top = Text.translatable("hud.ballsports.mole_roulette.spectator.banner",
                view.roundNumber,
                Text.translatable(view.phase.getTranslationKey()).formatted(Formatting.GOLD, Formatting.BOLD),
                sec);
        int topW = Math.min(sw - 16, 268);
        context.fill(cx - topW / 2, 4, cx + topW / 2, 18, 0xCC10141D);
        context.drawBorder(cx - topW / 2, 4, topW, 14, 0xAA38BDF8);
        fit(context, mc, top, cx, 7, topW - 8);

        int atkSide = view.attackerSide;
        int hideSide = view.hiderSide();
        drawSpectatorCard(context, mc, 6, 26, view, atkSide,
                atkSide == 0 ? machine.getClientSide0Name() : machine.getClientSide1Name(), true, animTick, revealed);
        drawSpectatorCard(context, mc, sw - 128, 26, view, hideSide,
                hideSide == 0 ? machine.getClientSide0Name() : machine.getClientSide1Name(), false, animTick, revealed);

        if (view.phase.isResolve()) {
            Text res = resolveBanner(view, revealed, animTick);
            context.fill(cx - 108, 22, cx + 108, 36, 0xCC10141D);
            fit(context, mc, res, cx, 25, 208);
        }
        context.getMatrices().pop();
    }

    private static void drawSpectatorCard(DrawContext ctx, MinecraftClient mc, int x, int y,
                                          MoleViewSnapshot view, int side, String rawName,
                                          boolean isAtk, double animTick, boolean revealed) {
        int cardW = 122;
        int cardH = 60;
        int border = isAtk ? 0xFFEF4444 : 0xFF22C55E;
        ctx.fill(x, y, x + cardW, y + cardH, 0xBF10141D);
        ctx.drawBorder(x, y, cardW, cardH, border);

        String name = (rawName == null || rawName.isEmpty()) ? ("P" + (side + 1)) : rawName;
        name = mc.textRenderer.trimToWidth(name, 78);
        ctx.drawTextWithShadow(mc.textRenderer, name, x + 5, y + 4, 0xFFFFFFFF);
        ctx.drawTextWithShadow(mc.textRenderer, isAtk ? "ATK" : "HID", x + cardW - 23, y + 4,
                isAtk ? 0xFFFF7B7B : 0xFF6EE7B7);

        drawAdaptiveHpBar(ctx, mc, x + 5, y + 15, 110, view, side, animTick);

        Text line;
        if (isAtk) {
            line = (view.phase == MolePhase.ATTACK_PHASE && view.attackerAimHole >= 0)
                    ? Text.translatable("hud.ballsports.mole_roulette.spectator.aim", view.attackerAimHole + 1)
                    : Text.translatable("hud.ballsports.mole_roulette.spectator.aim_none");
        } else {
            if (view.phase.isHiderConcealed() && view.hiddenHole >= 0) {
                line = Text.translatable(view.hiderLocked
                        ? "hud.ballsports.mole_roulette.spectator.hide_locked"
                        : "hud.ballsports.mole_roulette.spectator.hide_picking", view.hiddenHole + 1);
            } else {
                line = Text.translatable("hud.ballsports.mole_roulette.spectator.hide_none");
            }
        }
        ctx.drawTextWithShadow(mc.textRenderer, mc.textRenderer.trimToWidth(line.getString(), cardW - 10),
                x + 5, y + 26, isAtk ? 0xFFFCA5A5 : 0xFF86EFAC);

        StringBuilder buffs = new StringBuilder();
        if (view.helmetActive[side]) buffs.append("🛡 ");
        if (!isAtk && view.thornVestVisibleToViewer) buffs.append("THORN ");
        if (!isAtk && view.substituteVisibleToViewer) buffs.append("DOLL ");
        if (isAtk && view.heavyMalletActive) buffs.append("+1 ");
        if (isAtk && view.attackerDiceBonus) buffs.append("DICE+1");
        if (buffs.length() > 0) {
            ctx.drawTextWithShadow(mc.textRenderer, buffs.toString().trim(), x + 5, y + 36, 0xFFFDE68A);
        }

        MoleItemType[] inv = view.items[side];
        int step = inv.length > 5 ? 16 : 19;
        for (int i = 0; i < Math.min(inv.length, 6); i++) {
            ctx.drawItem(io.github.hiroaaaa.ballsports.moleroulette.MoleRoulette.PROPS[inv[i].getId()].getDefaultStack(),
                    x + 4 + i * step, y + 43);
        }
    }

    private static void drawAdaptiveHpBar(DrawContext ctx, MinecraftClient mc, int x, int y, int width,
                                          MoleViewSnapshot view, int side, double animTick) {
        int maxHp = Math.max(1, view.maxHp);
        int hp = view.displayedHp(side, animTick);
        boolean flashing = view.phase.isResolve() && animTick >= view.hpRevealTick
                && animTick < view.hpRevealTick + 12.0 && view.hp[side] < view.preResolveHp[side];
        int lowThresh = Math.max(1, (int) Math.ceil(maxHp / 3.0));
        int showNumW = maxHp > 6 ? 26 : 0;
        int barW = Math.max(24, width - showNumW);
        int gap = maxHp > 8 ? 1 : 2;
        int segW = Math.max(2, (barW - gap * (maxHp - 1)) / maxHp);
        int fullCol = flashing
                ? (((int) animTick % 2 == 0) ? 0xFFFFFFFF : 0xFFFF4D4D)
                : (hp <= lowThresh ? 0xFFEF4444 : (side == 0 ? 0xFFF97316 : 0xFF38BDF8));
        for (int i = 0; i < maxHp; i++) {
            int px = x + i * (segW + gap);
            ctx.fill(px, y, px + segW, y + 6, i < hp ? fullCol : 0xFF1F2937);
        }
        if (showNumW > 0) {
            ctx.drawTextWithShadow(mc.textRenderer, hp + "/" + maxHp, x + barW + 3, y - 1,
                    flashing ? 0xFFFFFFFF : 0xFFE2E8F0);
        }
    }

    private static final String[] NUMBERS = {"1", "2", "3"};
    private static final Text[] clues = new Text[3];
    private static final String[] labels = new String[96];
    private static MoleViewSnapshot cachedView;
    private static net.minecraft.util.Language language, labelLanguage;
    private static Text banner, resText, discard, remaining;
    private static final Text HIDE = Text.translatable("hud.ballsports.mole_roulette.hint_hide").formatted(Formatting.GREEN);
    private static final Text ATTACK = Text.translatable("hud.ballsports.mole_roulette.hint_attack").formatted(Formatting.AQUA);

    private static Text header(MoleViewSnapshot view, MoleRouletteBlockEntity machine) {
        int sec = Math.max(0, (view.remainingTicks + 19) / 20);
        Text phaseText = Text.translatable(view.phase.getTranslationKey()).formatted(Formatting.GOLD, Formatting.BOLD);
        Text roleText = Text.translatable(view.viewerRole.getTranslationKey()).formatted(
                view.viewerRole == MoleRole.ATTACKER ? Formatting.RED
                        : (view.viewerRole == MoleRole.HIDER ? Formatting.GREEN : Formatting.GRAY));
        Text top = Text.translatable("hud.ballsports.mole_roulette.header",
                view.roundNumber, phaseText, roleText, sec);
        if (view.mode == MoleGameMode.PVM && view.phase != MolePhase.DISCARD_OVERFLOW) {
            top = top.copy().append(Text.literal(" · "))
                    .append(Text.translatable(view.aiDifficulty.getTranslationKey()).formatted(Formatting.AQUA));
        } else if (view.mode == MoleGameMode.MVM && view.phase != MolePhase.DISCARD_OVERFLOW) {
            top = top.copy().append(Text.literal(" · MvM "))
                    .append(Text.translatable(machine.getSideDifficulty(0).getTranslationKey()).formatted(Formatting.RED))
                    .append(Text.literal("/"))
                    .append(Text.translatable(machine.getSideDifficulty(1).getTranslationKey()).formatted(Formatting.AQUA));
        }
        if (view.phase == MolePhase.DISCARD_OVERFLOW) top = phaseText;
        return top;
    }

    static String label(MoleViewSnapshot view, int hole) {
        String result = NUMBERS[hole];
        if (view == null) return result;
        if (labelLanguage != net.minecraft.util.Language.getInstance()) {
            labelLanguage = net.minecraft.util.Language.getInstance();
            java.util.Arrays.fill(labels, null);
        }
        int key = hole*32 + (view.isHoleBlocked(hole) ? 1 : 0)
                + (view.isHoleExcluded(hole) ? 4 : 0) + (view.isHoleSuspicious(hole) ? 8 : 0)
                + (view.phase.isHiderConcealed() && view.hiddenHole == hole ? 16 : 0);
        if (labels[key] != null) return labels[key];
        String prefix = "hud.ballsports.mole_roulette.clue.";
        if (view.isHoleBlocked(hole)) result += " " + Text.translatable(prefix+"blocked").getString();
        if (view.isHoleExcluded(hole)) result += " " + Text.translatable(prefix+"excluded").getString();
        if (view.phase.isHiderConcealed() && view.hiddenHole == hole)
            result += " §a" + Text.translatable(prefix+"hidden_here").getString();
        if (view.isHoleSuspicious(hole)) result += " §e" + Text.translatable(prefix+"suspicious").getString();
        return labels[key] = result;
    }

    private static void fit(DrawContext ctx, MinecraftClient mc, Text text, int x, int y, int width) {
        float scale = Math.min(1F, width / (float)Math.max(1, mc.textRenderer.getWidth(text)));
        ctx.getMatrices().push();
        ctx.getMatrices().translate(x, y, 0);
        ctx.getMatrices().scale(scale, scale, 1);
        ctx.drawCenteredTextWithShadow(mc.textRenderer, text, 0, 0, 0xFFFFFF);
        ctx.getMatrices().pop();
    }

    private static void drawSideCard(DrawContext context, MinecraftClient mc, int x, int y,
                                     MoleViewSnapshot view, int side, String rawName,
                                     double animTick, boolean revealed) {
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

        drawAdaptiveHpBar(context, mc, x + 5, y + 15, 76, view, side, animTick);
        int bx = x + 84;
        if (view.phase != MolePhase.MATCH_END && view.helmetActive[side]) {
            context.drawTextWithShadow(mc.textRenderer, "🛡", bx, y + 14, 0xFF4ADE80);
            bx += 12;
        }
        if (view.phase != MolePhase.MATCH_END && isAtk && (view.heavyMalletActive || view.attackerDiceBonus)) {
            int bonus = (view.heavyMalletActive ? 1 : 0) + (view.attackerDiceBonus ? 1 : 0);
            context.drawTextWithShadow(mc.textRenderer, "+" + bonus, bx, y + 14, 0xFFF87171);
            bx += 14;
        }
        if (view.phase != MolePhase.MATCH_END && !isAtk && view.substituteVisibleToViewer && view.viewerSide == side) {
            context.drawTextWithShadow(mc.textRenderer, "D", bx, y + 14, 0xFFC084FC);
            bx += 8;
        }
        if (view.phase != MolePhase.MATCH_END && !isAtk && view.thornVestVisibleToViewer && view.viewerSide == side) {
            context.drawTextWithShadow(mc.textRenderer, "V", bx, y + 14, 0xFFF472B6);
        }

        if (view.viewerSide == side) return;
        MoleItemType[] inv = view.items[side];
        int step = inv.length > 5 ? 16 : 20;
        for (int i = 0; i < Math.min(inv.length, 6); i++) {
            context.drawItem(io.github.hiroaaaa.ballsports.moleroulette.MoleRoulette.PROPS[inv[i].getId()].getDefaultStack(),
                    x + 5 + i * step, y + 25);
        }
    }
}
