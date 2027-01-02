package io.github.hiroaaaa.ballsports.folios.api.ai;

import io.github.hiroaaaa.ballsports.folios.*;
import io.github.hiroaaaa.ballsports.folios.ai.AiDifficulty;
import io.github.hiroaaaa.ballsports.folios.api.Experimental;
import java.util.List;

@Experimental
public final class LlmPromptBuilder {
    private LlmPromptBuilder() {}

    public static String build(PlayerPrivateView v, AiDifficulty difficulty) {
        StringBuilder out = new StringBuilder("Spirit Folios 2v2. ").append(difficulty).append(' ')
                .append(difficulty.instruction)
                .append("\nReturn only JSON {\"actionIndex\":int}.")
                .append("\nseat=").append(v.seat).append(" active=").append(v.active)
                .append(" round=").append(v.round).append(" dimension=").append(v.dimension);
        if (v.weatherEnabled) {
            out.append(" weather=").append(v.weather);
        }
        out.append(" phase=").append(v.phase).append(" window=").append(v.window)
                .append(" target=").append(v.target).append(" item=").append(v.effect)
                .append(" subject=").append(v.subject).append(" counterDepth=").append(v.counterDepth)
                .append(" incoming=").append(v.incoming).append(" attacksLeft=").append(v.remaining)
                .append(" pierce=").append(v.pierce).append(" bonus=").append(v.bonus);
        if (v.xpEnchantEnabled) {
            out.append(" sharp=").append(v.sharpBonus).append(" swift=").append(v.swift)
                    .append(" xpEnchanted=").append(v.xpEnchanted);
        }
        for (int i = 0; i < 4; i++) {
            PlayerPrivateView.PublicSeat s = v.at(i);
            out.append("\n").append(i).append(v.ally(i) ? " ally " : " enemy ").append(s.trait)
                    .append(s.alive ? " hp=" : " dead hp=").append(s.hp).append('/').append(s.maxHealth)
                    .append(" distance=").append(s.distance).append(" handCount=").append(s.size)
                    .append(" charge=").append(s.charge).append(" vibration=").append(s.vibration)
                    .append(" coins=").append(s.coins).append(" rage=").append(s.rage)
                    .append(" spent=").append(s.spent);
            if (v.xpEnchantEnabled) {
                out.append(" xp=").append(s.xp).append(" shield=").append(s.enchantShield);
            }
            if (s.pendingRedstone > 0) {
                out.append(" pendingRedstone=").append(s.pendingRedstone);
            }
            if (s.pendingPierce) {
                out.append(" pendingPierce=true");
            }
            cards(out, " gear", s.gear);
            cards(out, " status", s.status);
        }
        cards(out, "\nhand", v.hand);
        if (!v.preview.isEmpty()) cards(out, "\npreview", v.preview);
        out.append("\nindex=KIND(seat,card,target,secondCard,option). -1 means none. ")
                .append("ARRANGE: take card, return secondCard first, option is top count. ")
                .append("MOVE: option is origin. SONIC: option is vibration cost (2 discards card). ")
                .append("CHARGE: discards card, draws 1; DETONATE keeps hand. ")
                .append("SUPPLY: option is cost (other=1 draws 2). MILK: 1 charge, 2 vibration, 3 coin. ")
                .append("CRAFT: discards card+secondCard of same ore targeting any alive seat ")
                .append("(EMERALD=target draws 2; REDSTONE=target draws 1 & +1 attack cap now/next turn; ")
                .append("LAPIS=target draws 1 & next damage ignores Armor now/next turn; ")
                .append("AMETHYST=target peeks top 3, takes 1, reorders rest).");
        if (v.weatherEnabled) {
            out.append(" WEATHER: NIGHT=first attack hit draws 1; THUNDER=trident +1 attack dmg & storm triggers on gear/redstone.");
        }
        if (v.xpEnchantEnabled) {
            out.append(" XP_ENCHANT (costs 2 xp, once/turn): option 1=sharp(+1 next card dmg), 2=protect(-1 next dmg taken), 3=swift(draw 1 & +1 attack cap).");
        }
        List<Action> actions = v.legal();
        for (int i = 0; i < actions.size(); i++) out.append('\n').append(i).append('=').append(actions.get(i));
        return out.toString();
    }

    private static void cards(StringBuilder out, String label, List<Card> cards) {
        out.append(label).append('=');
        for (Card c : cards) {
            out.append(c.instance).append('/').append(c.kind).append('/').append(c.ore).append(' ');
        }
    }
}
