package io.github.hiroaaaa.ballsports.sport.volleyball.core;

import java.util.UUID;

public final class VolleyballMatchLogic {
    public enum Shot { TOSS, SERVE, BUMP, SET, SPIKE, BLOCK }
    public int side, touches;
    private UUID last;

    public String contact(UUID hitter, int team, Shot shot) {
        if (team != side) {
            last = null;
            touches = 0;
            side = team;
        }
        if (shot == Shot.BLOCK) {
            last = null;
        } else {
            if (hitter.equals(last)) return "double";
            if (++touches > 3) return "four";
            last = hitter;
        }
        return null;
    }

    public static int rotate(int slot, int size, boolean gainedServe) {
        return gainedServe ? (slot + 1) % size : slot;
    }

    public static boolean won(int a, int b, int target) {
        return Math.max(a, b) >= target && Math.abs(a - b) >= 2;
    }

    public static int landing(int side, boolean crossed, boolean inside, double u) {
        return crossed && inside && side * u < 0 ? side : -side;
    }
}
