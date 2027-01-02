package io.github.hiroaaaa.ballsports.card;

import io.github.hiroaaaa.ballsports.folios.Action;
import io.github.hiroaaaa.ballsports.folios.Card;
import io.github.hiroaaaa.ballsports.folios.api.FolioId;

/**
 * Server-synced 3D card presentation cue definitions and classifier for Spirit Folios.
 *
 * <p>Classifies every public card play, skill activation, craft, and ambient lightning strike
 * into distinct 3D motion & particle styles (self showcase vs. aggressive attack lunge vs.
 * AOE burst vs. smooth ally support arc vs. delayed status placement vs. utility tether)
 * without ever exposing hidden hands or private zones.</p>
 */
public final class FolioPlayAnim {
    public enum Style {
        SELF_BUFF(22),
        SELF_GEAR(24),
        ATTACK_SINGLE(20),
        ATTACK_AOE(26),
        OTHER_SUPPORT(24),
        OTHER_STATUS(24),
        OTHER_UTILITY(24),
        TOTEM_POP(28),
        DIMENSION_SHIFT(30),
        LIGHTNING_BOLT(24),
        TELEPORT_WARP(22),
        XP_ENCHANT_GLOW(24);

        public final int durationTicks;

        Style(int durationTicks) {
            this.durationTicks = durationTicks;
        }

        public static Style byOrdinal(int ord) {
            Style[] all = values();
            return ord >= 0 && ord < all.length ? all[ord] : SELF_BUFF;
        }
    }

    public static final class Cue {
        public final int seq;
        public final Style style;
        public final int actorSeat;
        public final int targetSeat;
        public final int targetMask;
        public final int cardKindIndex;
        public final int cardOreIndex;
        public final int skillKindOrdinal;

        public Cue(int seq, Style style, int actorSeat, int targetSeat, int targetMask,
                   int cardKindIndex, int cardOreIndex, int skillKindOrdinal) {
            this.seq = seq;
            this.style = style == null ? Style.SELF_BUFF : style;
            this.actorSeat = actorSeat;
            this.targetSeat = targetSeat;
            this.targetMask = targetMask;
            this.cardKindIndex = cardKindIndex;
            this.cardOreIndex = cardOreIndex;
            this.skillKindOrdinal = skillKindOrdinal;
        }

        public boolean isSelfTarget() {
            return style == Style.SELF_BUFF || style == Style.SELF_GEAR
                    || (targetSeat >= 0 && targetSeat == actorSeat);
        }

        public boolean isAttack() {
            return style == Style.ATTACK_SINGLE || style == Style.ATTACK_AOE;
        }
    }

    private FolioPlayAnim() {
    }

    public static boolean isGear(FolioId kind) {
        if (kind == null) return false;
        return kind.equals(Card.CROSSBOW) || kind.equals(Card.SWORD) || kind.equals(Card.TRIDENT)
                || kind.equals(Card.PLATE) || kind.equals(Card.TOTEM)
                || kind.equals(Card.HORSE) || kind.equals(Card.CAMEL);
    }

    public static boolean isDelayedStatus(FolioId kind) {
        if (kind == null) return false;
        return kind.equals(Card.WEB) || kind.equals(Card.HUNGER) || kind.equals(Card.STORM);
    }

    public static Cue classifyCardPlay(int seq, int actorSeat, int targetSeat, int aliveMask,
                                       FolioId cardKind, Card.Ore ore) {
        int kindIdx = FolioSyncSnapshot.kindIndex(cardKind);
        int oreIdx = ore == null ? 0 : ore.ordinal();
        int selfMask = actorSeat >= 0 && actorSeat < 4 ? (1 << actorSeat) : 0;

        if (cardKind == null) {
            return new Cue(seq, Style.SELF_BUFF, actorSeat, actorSeat, selfMask, -1, oreIdx, -1);
        }
        if (cardKind.equals(Card.TNT)) {
            int mask = aliveMask & ~selfMask;
            return new Cue(seq, Style.ATTACK_AOE, actorSeat, -1, mask, kindIdx, oreIdx, -1);
        }
        if (cardKind.equals(Card.ATTACK) || cardKind.equals(Card.HARM)) {
            int t = targetSeat >= 0 && targetSeat < 4 ? targetSeat : -1;
            return new Cue(seq, Style.ATTACK_SINGLE, actorSeat, t, t >= 0 ? (1 << t) : 0, kindIdx, oreIdx, -1);
        }
        if (isGear(cardKind)) {
            return new Cue(seq, Style.SELF_GEAR, actorSeat, actorSeat, selfMask, kindIdx, oreIdx, -1);
        }
        if (isDelayedStatus(cardKind)) {
            int t = targetSeat >= 0 && targetSeat < 4 ? targetSeat : actorSeat;
            return new Cue(seq, Style.OTHER_STATUS, actorSeat, t, t >= 0 ? (1 << t) : selfMask, kindIdx, oreIdx, -1);
        }
        if (cardKind.equals(Card.APPLE) || cardKind.equals(Card.HEALING)) {
            int t = targetSeat >= 0 && targetSeat < 4 ? targetSeat : actorSeat;
            Style style = t == actorSeat ? Style.SELF_BUFF : Style.OTHER_SUPPORT;
            return new Cue(seq, style, actorSeat, t, t >= 0 ? (1 << t) : selfMask, kindIdx, oreIdx, -1);
        }
        if (cardKind.equals(Card.ROD)) {
            int t = targetSeat >= 0 && targetSeat < 4 ? targetSeat : -1;
            return new Cue(seq, Style.OTHER_UTILITY, actorSeat, t, t >= 0 ? (1 << t) : 0, kindIdx, oreIdx, -1);
        }
        if (cardKind.equals(Card.MILK)) {
            int t = targetSeat >= 0 && targetSeat < 4 ? targetSeat : actorSeat;
            Style style = t == actorSeat ? Style.SELF_BUFF : Style.OTHER_UTILITY;
            return new Cue(seq, style, actorSeat, t, t >= 0 ? (1 << t) : selfMask, kindIdx, oreIdx, -1);
        }
        // CHEST, ENCHANT, PEARL, BLOCK -> upright self showcase + soft buff/shield finish
        return new Cue(seq, Style.SELF_BUFF, actorSeat, actorSeat, selfMask, kindIdx, oreIdx, -1);
    }

    public static Cue classifySkill(int seq, int actorSeat, int targetSeat, int aliveMask,
                                    Action.Kind skill, Card.Ore ore) {
        int oreIdx = ore == null ? 0 : ore.ordinal();
        int skillOrd = skill == null ? -1 : skill.ordinal();
        int selfMask = actorSeat >= 0 && actorSeat < 4 ? (1 << actorSeat) : 0;
        if (skill == null) {
            return new Cue(seq, Style.SELF_BUFF, actorSeat, actorSeat, selfMask, -1, oreIdx, -1);
        }
        int t = targetSeat >= 0 && targetSeat < 4 ? targetSeat : actorSeat;
        int tMask = t >= 0 ? (1 << t) : 0;
        switch (skill) {
            case DETONATE:
                return new Cue(seq, Style.ATTACK_AOE, actorSeat, t,
                        t >= 0 ? tMask : (aliveMask & ~selfMask),
                        FolioSyncSnapshot.kindIndex(Card.TNT), oreIdx, skillOrd);
            case BLAST:
            case SONIC:
            case PUNCH:
                return new Cue(seq, Style.ATTACK_SINGLE, actorSeat, t, tMask,
                        FolioSyncSnapshot.kindIndex(Card.ATTACK), oreIdx, skillOrd);
            case POISON:
                return new Cue(seq, Style.ATTACK_SINGLE, actorSeat, t, tMask,
                        FolioSyncSnapshot.kindIndex(Card.HARM), oreIdx, skillOrd);
            case BREW:
                return new Cue(seq, t == actorSeat ? Style.SELF_BUFF : Style.OTHER_SUPPORT,
                        actorSeat, t, tMask,
                        FolioSyncSnapshot.kindIndex(Card.HEALING), oreIdx, skillOrd);
            case GUARD:
                return new Cue(seq, Style.OTHER_SUPPORT, actorSeat, t, tMask,
                        FolioSyncSnapshot.kindIndex(Card.BLOCK), oreIdx, skillOrd);
            case CRAFT: {
                FolioId icon = ore == Card.Ore.EMERALD ? Card.CHEST : Card.ENCHANT;
                if (t != actorSeat) {
                    return new Cue(seq, Style.OTHER_SUPPORT, actorSeat, t, tMask,
                            FolioSyncSnapshot.kindIndex(icon), oreIdx, skillOrd);
                }
                return new Cue(seq, Style.SELF_BUFF, actorSeat, actorSeat, selfMask,
                        FolioSyncSnapshot.kindIndex(icon), oreIdx, skillOrd);
            }
            case STEAL:
            case MOVE:
            case TRADE:
            case OFFER:
                return new Cue(seq, Style.OTHER_UTILITY, actorSeat, t, tMask,
                        FolioSyncSnapshot.kindIndex(Card.ROD), oreIdx, skillOrd);
            case SUPPLY:
                return new Cue(seq, t == actorSeat ? Style.SELF_BUFF : Style.OTHER_SUPPORT,
                        actorSeat, t, tMask,
                        FolioSyncSnapshot.kindIndex(Card.CHEST), oreIdx, skillOrd);
            case TELEPORT:
                return new Cue(seq, Style.TELEPORT_WARP, actorSeat, actorSeat, selfMask,
                        FolioSyncSnapshot.kindIndex(Card.PEARL), oreIdx, skillOrd);
            case XP_ENCHANT:
                return new Cue(seq, Style.XP_ENCHANT_GLOW, actorSeat, actorSeat, selfMask,
                        FolioSyncSnapshot.kindIndex(Card.ENCHANT), oreIdx, skillOrd);
            default:
                // CHARGE, REVIVE, HORDE
                return new Cue(seq, Style.SELF_BUFF, actorSeat, actorSeat, selfMask,
                        FolioSyncSnapshot.kindIndex(Card.PEARL), oreIdx, skillOrd);
        }
    }

    public static Cue lightningStrike(int seq, int victimSeat) {
        int t = victimSeat >= 0 && victimSeat < 4 ? victimSeat : -1;
        return new Cue(seq, Style.LIGHTNING_BOLT, -1, t, t >= 0 ? (1 << t) : 0,
                FolioSyncSnapshot.kindIndex(Card.STORM), 0, -1);
    }

    public static Cue totemTrigger(int seq, int seat) {
        int s = seat >= 0 && seat < 4 ? seat : 0;
        return new Cue(seq, Style.TOTEM_POP, s, s, 1 << s,
                FolioSyncSnapshot.kindIndex(Card.TOTEM), Card.Ore.EMERALD.ordinal(), -1);
    }

    public static Cue dimensionShift(int seq, int dimensionOrdinal) {
        return new Cue(seq, Style.DIMENSION_SHIFT, -1, -1, Math.max(0, dimensionOrdinal),
                -1, 0, -1);
    }

    public static Cue teleportWarp(int seq, int seat, int attackerSeat) {
        int s = seat >= 0 && seat < 4 ? seat : 0;
        return new Cue(seq, Style.TELEPORT_WARP, s, attackerSeat, 1 << s,
                FolioSyncSnapshot.kindIndex(Card.PEARL), Card.Ore.AMETHYST.ordinal(),
                Action.Kind.TELEPORT.ordinal());
    }

    public static Cue xpEnchant(int seq, int seat, int option) {
        int s = seat >= 0 && seat < 4 ? seat : 0;
        return new Cue(seq, Style.XP_ENCHANT_GLOW, s, s, Math.max(1, option),
                FolioSyncSnapshot.kindIndex(Card.ENCHANT), Card.Ore.LAPIS.ordinal(),
                Action.Kind.XP_ENCHANT.ordinal());
    }
}
