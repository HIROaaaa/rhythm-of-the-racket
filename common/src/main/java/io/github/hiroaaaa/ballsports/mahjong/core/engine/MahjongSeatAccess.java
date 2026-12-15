package io.github.hiroaaaa.ballsports.mahjong.core.engine;

import java.util.UUID;

/** Pure seat-composition rules deciding who may start, stop or manage a Mahjong table. */
public final class MahjongSeatAccess {

    private MahjongSeatAccess() {
    }

    public static int countSeatedHumans(boolean[] occupied, boolean[] isHuman) {
        int n = 0;
        for (int s = 0; s < 4 && s < occupied.length && s < isHuman.length; s++) {
            if (occupied[s] && isHuman[s]) n++;
        }
        return n;
    }

    public static int countSeatedMaids(boolean[] occupied, boolean[] isHuman) {
        int n = 0;
        for (int s = 0; s < 4 && s < occupied.length && s < isHuman.length; s++) {
            if (occupied[s] && !isHuman[s]) n++;
        }
        return n;
    }

    public static boolean isAllFourMaids(boolean[] occupied, boolean[] isHuman) {
        return countSeatedHumans(occupied, isHuman) == 0 && countSeatedMaids(occupied, isHuman) == 4;
    }

    public static boolean canStart(boolean[] occupied, boolean[] isHuman, boolean animatingStart, GamePhase phase) {
        boolean idle = phase == GamePhase.INIT || phase == GamePhase.AGARI || phase == GamePhase.RYUKYOKU;
        return idle && !animatingStart
                && (countSeatedHumans(occupied, isHuman) > 0 || isAllFourMaids(occupied, isHuman));
    }

    /**
     * With no human seated any nearby player (or operator) manages the table; once a human sits only
     * seated players (the host, or anyone while no host is recorded) and operators may.
     */
    public static boolean canControlTable(UUID actor, int actorSeat, UUID hostUuid, boolean isAdmin,
                                          boolean withinRange, boolean[] occupied, boolean[] isHuman) {
        if (actor == null) return false;
        if (countSeatedHumans(occupied, isHuman) == 0) return withinRange || isAdmin;
        return isAdmin || (actorSeat >= 0 && (hostUuid == null || actor.equals(hostUuid)));
    }
}
