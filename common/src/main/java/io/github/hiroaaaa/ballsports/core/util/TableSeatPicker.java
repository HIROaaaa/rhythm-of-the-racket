package io.github.hiroaaaa.ballsports.core.util;

/**
 * Pure-Java right-click seat resolver shared by Card, Xiangqi, and Mahjong tables.
 * Respects clicked chair/side selection rather than falling back to seat 0 when clicked side is occupied.
 */
public final class TableSeatPicker {

    public enum Status {
        SIT,
        OCCUPIED,
        FULL
    }

    public static final class Result {
        public final Status status;
        public final int seatIndex;

        public Result(Status status, int seatIndex) {
            this.status = status;
            this.seatIndex = seatIndex;
        }
    }

    private TableSeatPicker() {
    }

    public static Result pickExplicitSeat(int clickedSeat, boolean[] occupied) {
        if (occupied == null || occupied.length == 0) {
            return new Result(Status.FULL, -1);
        }
        if (clickedSeat < 0 || clickedSeat >= occupied.length) {
            return anyVacant(occupied) ? new Result(Status.OCCUPIED, -1) : new Result(Status.FULL, -1);
        }
        if (!occupied[clickedSeat]) {
            return new Result(Status.SIT, clickedSeat);
        }
        return anyVacant(occupied) ? new Result(Status.OCCUPIED, clickedSeat) : new Result(Status.FULL, -1);
    }

    public static Result pickByHitPosition(double hitX,
                                           double hitZ,
                                           double centerX,
                                           double centerZ,
                                           double playerX,
                                           double playerZ,
                                           double[] seatX,
                                           double[] seatZ,
                                           boolean[] occupied,
                                           double centerAmbiguityRadius) {
        if (occupied == null || seatX == null || seatZ == null
                || seatX.length != occupied.length || seatZ.length != occupied.length
                || occupied.length == 0) {
            return new Result(Status.FULL, -1);
        }
        if (!anyVacant(occupied)) {
            return new Result(Status.FULL, -1);
        }

        double distCenterSq = sqDist(hitX, hitZ, centerX, centerZ);
        if (distCenterSq < centerAmbiguityRadius * centerAmbiguityRadius) {
            int vacantNearest = -1;
            double bestDistSq = Double.MAX_VALUE;
            for (int i = 0; i < occupied.length; i++) {
                if (occupied[i]) {
                    continue;
                }
                double d = sqDist(playerX, playerZ, seatX[i], seatZ[i]);
                if (d < bestDistSq) {
                    bestDistSq = d;
                    vacantNearest = i;
                }
            }
            return vacantNearest >= 0 ? new Result(Status.SIT, vacantNearest) : new Result(Status.FULL, -1);
        }

        int nearest = -1;
        double bestHitDistSq = Double.MAX_VALUE;
        for (int i = 0; i < occupied.length; i++) {
            double d = sqDist(hitX, hitZ, seatX[i], seatZ[i]);
            if (d < bestHitDistSq) {
                bestHitDistSq = d;
                nearest = i;
            }
        }
        if (nearest < 0) {
            return new Result(Status.FULL, -1);
        }
        return occupied[nearest] ? new Result(Status.OCCUPIED, nearest) : new Result(Status.SIT, nearest);
    }

    private static boolean anyVacant(boolean[] occupied) {
        for (int i = 0; i < occupied.length; i++) {
            if (!occupied[i]) {
                return true;
            }
        }
        return false;
    }

    private static double sqDist(double ax, double az, double bx, double bz) {
        double dx = ax - bx;
        double dz = az - bz;
        return dx * dx + dz * dz;
    }
}
