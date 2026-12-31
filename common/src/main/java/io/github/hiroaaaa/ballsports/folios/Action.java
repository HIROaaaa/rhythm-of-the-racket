package io.github.hiroaaaa.ballsports.folios;

import java.util.Objects;

public final class Action {
    public enum Kind { PLAY, DISCARD, PASS, DETONATE, HORDE, CHARGE, BLAST, SONIC, GUARD,
        PUNCH, REVIVE, TELEPORT, STEAL, MOVE, BREW, POISON, TRADE, OFFER, SUPPLY, CRAFT, ARRANGE, XP_ENCHANT }
    public enum Source { AI, PLAYER, TIMEOUT, DISCONNECT }

    public final Kind kind;
    public final int seat, card, target;
    /** Second cost or selected public card, and effect-specific count or source seat. */
    public final int other, option;

    public Action(Kind kind, int seat, int card, int target) {
        this(kind, seat, card, target, -1, 0);
    }

    public Action(Kind kind, int seat, int card, int target, int other, int option) {
        this.other = other;
        this.option = option;
        this.kind = Objects.requireNonNull(kind);
        this.seat = seat;
        this.card = card;
        this.target = target;
    }

    @Override public boolean equals(Object obj) {
        if (!(obj instanceof Action)) return false;
        Action a = (Action) obj;
        return kind == a.kind && seat == a.seat && card == a.card && target == a.target
                && other == a.other && option == a.option;
    }
    @Override public int hashCode() { return Objects.hash(kind, seat, card, target, other, option); }
    @Override public String toString() { return kind + "(" + seat + "," + card + "," + target + "," + other + "," + option + ")"; }
}
