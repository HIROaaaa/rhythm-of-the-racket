package io.github.hiroaaaa.ballsports.folios.api.ai;

import io.github.hiroaaaa.ballsports.folios.*;
import io.github.hiroaaaa.ballsports.folios.ai.AiDifficulty;
import io.github.hiroaaaa.ballsports.folios.ai.FolioAiActionFilter;
import io.github.hiroaaaa.ballsports.folios.api.Experimental;
import io.github.hiroaaaa.ballsports.folios.api.FolioId;
import java.util.List;

@Experimental
public final class LlmPromptBuilder {
    private LlmPromptBuilder() {}

    /**
     * Returns the exact team-safe candidate action list indexed by {@link #build(PlayerPrivateView, AiDifficulty)}.
     * Shared with {@link io.github.hiroaaaa.ballsports.folios.ai.DecisionRequest} so actionIndex values match 1:1.
     */
    public static List<Action> candidateActions(PlayerPrivateView v) {
        return FolioAiActionFilter.filter(v, v.legal());
    }

    public static String build(PlayerPrivateView v, AiDifficulty difficulty) {
        List<Action> actions = candidateActions(v);
        StringBuilder out = new StringBuilder("Spirit Folios 2v2. ").append(difficulty).append(' ')
                .append(difficulty.instruction)
                .append("\n2v2 Team Rule: ALWAYS protect and assist [自己/SELF] and [队友/ALLY]; ")
                .append("focus fire and disrupt [对手/ENEMY]; NEVER attack/debuff [队友/ALLY] or heal/buff [对手/ENEMY].")
                .append("\nReturn only JSON {\"actionIndex\":int}.")
                .append("\nseat=").append(v.seat).append(" (#").append(v.seat + 1).append(") active=").append(v.active)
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
            out.append("\nseat=").append(i).append(" (#").append(i + 1).append(") ")
                    .append(FolioAiActionFilter.relationTag(v, i)).append(' ').append(s.trait)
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
        out.append("\nindex=KIND(seat,card,target,secondCard,option) | summary. -1 means none. ")
                .append("All friendly-fire and enemy-buff actions are pre-filtered. ")
                .append("ARRANGE: take card, return secondCard first, option is top count. ")
                .append("MOVE: option is origin. SONIC: option is vibration cost (2 discards card). ")
                .append("CHARGE: discards card, draws 1; DETONATE keeps hand. ")
                .append("SUPPLY: option is cost (other=1 draws 2). MILK: 1 charge, 2 vibration, 3 coin. ")
                .append("CRAFT: discards card+secondCard of same ore targeting any alive seat ")
                .append("(AI candidates are restricted to [自己/SELF] or [队友/ALLY]: ")
                .append("EMERALD=target draws 2; REDSTONE=target draws 1 & +1 attack cap now/next turn; ")
                .append("LAPIS=target draws 1 & next damage ignores Armor now/next turn; ")
                .append("AMETHYST=target peeks top 3, takes 1, reorders rest).");
        if (v.weatherEnabled) {
            out.append(" WEATHER: NIGHT=first attack hit draws 1; THUNDER=trident +1 attack dmg & storm triggers on gear/redstone.");
        }
        if (v.xpEnchantEnabled) {
            out.append(" XP_ENCHANT (costs 2 xp, once/turn): option 1=sharp(+1 next card dmg), 2=protect(-1 next dmg taken), 3=swift(draw 1 & +1 attack cap).");
        }
        for (int i = 0; i < actions.size(); i++) {
            Action a = actions.get(i);
            out.append('\n').append(i).append('=').append(a).append(" | ").append(describeAction(v, a));
        }
        return out.toString();
    }

    private static String seatLabel(PlayerPrivateView v, int seat) {
        if (seat < 0 || seat >= 4) {
            return "无目标";
        }
        return FolioAiActionFilter.relationTag(v, seat) + " #" + (seat + 1) + " " + v.at(seat).trait;
    }

    private static String describeAction(PlayerPrivateView v, Action a) {
        Card c = FolioAiActionFilter.findVisibleCard(v, a.card);
        Card other = FolioAiActionFilter.findVisibleCard(v, a.other);
        switch (a.kind) {
            case PASS:
                return v.window == ResolverStack.Window.PLAY ? "结束出牌阶段" : "跳过响应";
            case DISCARD:
                return "弃置手牌 " + cardLabel(c);
            case OFFER:
                return "交出手牌 " + cardLabel(c) + " 给 " + seatLabel(v, a.target);
            case ARRANGE:
                return "观星拿取 " + cardLabel(c) + " (顶部放回 " + a.option + " 张)";
            case PLAY:
                return describePlay(v, a, c, other);
            case CRAFT:
                String ore = c != null ? c.ore.name() : "ORE";
                return "对 " + seatLabel(v, a.target) + " 施放「工作台合成(" + ore + ")」";
            case GUARD:
                return "为 " + seatLabel(v, a.target) + " 发动「铁傀儡援护」";
            case BREW:
                return "对 " + seatLabel(v, a.target) + " 发动「女巫治疗」";
            case POISON:
                return "对 " + seatLabel(v, a.target) + " 发动「女巫施毒」";
            case DETONATE:
                return "对 " + seatLabel(v, a.target) + " 发动「苦力怕引爆」";
            case BLAST:
                return "对 " + seatLabel(v, a.target) + " 发动「苦力怕爆破」";
            case CHARGE:
                return "对自己发动「苦力怕充能」(弃 " + cardLabel(c) + ")";
            case SONIC:
                return "对 " + seatLabel(v, a.target) + " 发动「监守者音波」(耗震动 " + a.option + ")";
            case PUNCH:
                return "对 " + seatLabel(v, a.target) + " 发动「铁傀儡猛击」";
            case STEAL:
                return "对 " + seatLabel(v, a.target) + " 发动「末影人窃取手牌」";
            case MOVE:
                return "将 " + seatLabel(v, a.option) + " 的装备 " + cardLabel(other)
                        + " 转移给 " + seatLabel(v, a.target);
            case TELEPORT:
                return "弃置 " + cardLabel(c) + " 发动「末影人瞬移闪避」";
            case TRADE:
                return "向 " + seatLabel(v, a.target) + " 发起「村民交易」";
            case SUPPLY:
                if (a.option == 2 && a.other != 1) {
                    return "对 " + seatLabel(v, a.target) + " 发动「村民补给治疗」";
                }
                return "对自己发动「村民补给」(耗硬币 " + a.option + ")";
            case HORDE:
                return "发动「僵尸尸潮抽牌」";
            case REVIVE:
                return "发动「僵尸复活」";
            case XP_ENCHANT:
                return "对自己发动「经验附魔」option=" + a.option;
            default:
                return a.kind.name() + (a.target >= 0 ? " -> " + seatLabel(v, a.target) : "");
        }
    }

    private static String describePlay(PlayerPrivateView v, Action a, Card c, Card other) {
        if (v.window == ResolverStack.Window.MILK) {
            String eff = v.effect == null ? "效果" : cardName(v.effect);
            String verb = (v.counterDepth % 2 == 0) ? "反制" : "保护/反反制";
            String subj = v.subject >= 0 && v.subject < 4 ? " (目标 " + seatLabel(v, v.subject) + ")" : "";
            return "使用「牛奶桶」" + verb + "「" + eff + "」" + subj;
        }
        if (v.window == ResolverStack.Window.RESCUE) {
            return "对 " + seatLabel(v, a.target) + " 使用「金苹果救援」";
        }
        if (v.window == ResolverStack.Window.BLOCK) {
            return "使用「格挡」抵挡攻击";
        }
        if (v.window == ResolverStack.Window.FOLLOW_UP) {
            return "对 " + seatLabel(v, a.target) + " 发动「骷髅追击攻击」";
        }
        if (c == null) {
            return "出牌" + (a.target >= 0 ? " -> " + seatLabel(v, a.target) : "");
        }
        if (c.is(Card.TNT)) {
            return "打出全场「TNT」";
        }
        if (c.is(Card.ROD)) {
            if (a.other < 0) {
                return "对 " + seatLabel(v, a.target) + " 使用「钓鱼竿(抽/拆手牌)」";
            }
            if (other != null && other.delayed()) {
                return "对 " + seatLabel(v, a.target) + " 使用「钓鱼竿(解除负面状态 " + cardName(other.kind) + ")」";
            }
            return "对 " + seatLabel(v, a.target) + " 使用「钓鱼竿(拆装备 " + cardLabel(other) + ")」";
        }
        if (c.is(Card.MILK)) {
            if (a.other >= 0) {
                return "对 " + seatLabel(v, a.target) + " 使用「牛奶桶(解除负面状态 " + cardLabel(other) + ")」";
            }
            if (a.option == 1) {
                return "对 " + seatLabel(v, a.target) + " 使用「牛奶桶(清除充能)」";
            }
            if (a.option == 2) {
                return "对 " + seatLabel(v, a.target) + " 使用「牛奶桶(清除震动)」";
            }
            if (a.option == 3) {
                return "对 " + seatLabel(v, a.target) + " 使用「牛奶桶(清除硬币)」";
            }
        }
        if (a.target >= 0) {
            return "对 " + seatLabel(v, a.target) + " 使用「" + cardName(c.kind) + "」";
        }
        return "使用「" + cardName(c.kind) + "」";
    }

    private static String cardLabel(Card c) {
        if (c == null) {
            return "?";
        }
        return cardName(c.kind) + "(" + c.ore + ")";
    }

    private static String cardName(FolioId kind) {
        if (kind == null) return "?";
        if (kind.equals(Card.ATTACK)) return "攻击";
        if (kind.equals(Card.BLOCK)) return "格挡";
        if (kind.equals(Card.APPLE)) return "金苹果";
        if (kind.equals(Card.TNT)) return "TNT";
        if (kind.equals(Card.MILK)) return "牛奶桶";
        if (kind.equals(Card.CHEST)) return "宝箱";
        if (kind.equals(Card.ROD)) return "钓鱼竿";
        if (kind.equals(Card.ENCHANT)) return "附魔";
        if (kind.equals(Card.PEARL)) return "末影珍珠";
        if (kind.equals(Card.HEALING)) return "治疗药水";
        if (kind.equals(Card.HARM)) return "伤害药水";
        if (kind.equals(Card.WEB)) return "蜘蛛网";
        if (kind.equals(Card.HUNGER)) return "饥饿药水";
        if (kind.equals(Card.STORM)) return "雷暴";
        if (kind.equals(Card.CROSSBOW)) return "弩";
        if (kind.equals(Card.SWORD)) return "钻石剑";
        if (kind.equals(Card.TRIDENT)) return "三叉戟";
        if (kind.equals(Card.PLATE)) return "胸甲";
        if (kind.equals(Card.TOTEM)) return "不死图腾";
        if (kind.equals(Card.HORSE)) return "骏马";
        if (kind.equals(Card.CAMEL)) return "骆驼";
        return kind.path;
    }

    private static void cards(StringBuilder out, String label, List<Card> cards) {
        out.append(label).append('=');
        for (Card c : cards) {
            out.append(c.instance).append('/').append(c.kind).append('/').append(c.ore).append(' ');
        }
    }
}
