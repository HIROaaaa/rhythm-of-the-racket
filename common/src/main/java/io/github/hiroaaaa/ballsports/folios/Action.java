package io.github.hiroaaaa.ballsports.folios;

import java.util.Objects;

public final class Action {
    public enum Kind { PLAY, DISCARD, PASS, DETONATE, HORDE }
    public enum Source { AI, PLAYER, TIMEOUT, DISCONNECT }

    public final Kind kind;
    public final int seat, card, target;

    public Action(Kind kind, int seat, int card, int target) {
        this.kind = Objects.requireNonNull(kind);
        this.seat = seat;
        this.card = card;
        this.target = target;
    }

    @Override public boolean equals(Object obj) {
        if (!(obj instanceof Action)) return false;
        Action a = (Action) obj;
        return kind == a.kind && seat == a.seat && card == a.card && target == a.target;
    }
    @Override public int hashCode() { return Objects.hash(kind, seat, card, target); }
    @Override public String toString() { return kind + "(" + seat + "," + card + "," + target + ")"; }
}
