package io.github.hiroaaaa.ballsports.folios;

import java.util.List;

public final class BasicAi {
    private BasicAi() {}

    public static Action choose(PlayerPrivateView view) {
        List<Action> moves = view.legal();
        Action best = null;
        int highest = Integer.MIN_VALUE;
        for (Action move : moves) {
            int score = score(view, move);
            if (score > highest) {
                highest = score;
                best = move;
            }
        }
        if (best == null) throw new IllegalStateException("No decision available");
        return best;
    }

    private static int score(PlayerPrivateView view, Action move) {
        if (move.kind == Action.Kind.PASS) return 0;
        if (move.kind == Action.Kind.HORDE) return 2;
        if (move.kind == Action.Kind.DETONATE) return -1;
        for (Card card : view.hand) {
            if (card.instance != move.card) continue;
            if (move.kind == Action.Kind.DISCARD) {
                return card.kind.equals(Card.APPLE) ? 0 : card.kind.equals(Card.BLOCK) ? 1 : 2;
            }
            if (card.kind.equals(Card.APPLE)) return view.ally(move.target) ? 20 : -1;
            if (card.kind.equals(Card.ATTACK)) return view.ally(move.target) ? -1 : 10 - view.hp(move.target);
            if (card.kind.equals(Card.MILK)) return -1;
            return 1;
        }
        throw new IllegalStateException("Unknown card");
    }
}
