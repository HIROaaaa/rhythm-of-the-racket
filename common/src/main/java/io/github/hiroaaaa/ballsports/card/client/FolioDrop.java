package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.folios.Action;
import java.util.List;

final class FolioDrop {
    private FolioDrop() {}

    static boolean supplyHeal(Action action) {
        return action.kind == Action.Kind.SUPPLY && action.option == 2 && action.other < 0;
    }

    static boolean moved(double dx, double dy) {
        return dx * dx + dy * dy > 36;
    }

    /** Exact zone card first. Body drops prefer a hand or mark, then the first legal public card. */
    static Action resolve(List<Action> legalAtSeat, int zoneCard) {
        if (zoneCard >= 0) {
            for (Action a : legalAtSeat) if (a.other == zoneCard) return a;
        }
        for (Action a : legalAtSeat) if (a.other < 0) return a;
        return legalAtSeat.isEmpty() ? null : legalAtSeat.get(0);
    }
}
