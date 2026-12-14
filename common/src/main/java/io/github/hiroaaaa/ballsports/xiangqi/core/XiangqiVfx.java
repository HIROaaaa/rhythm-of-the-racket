package io.github.hiroaaaa.ballsports.xiangqi.core;

import net.minecraft.util.math.Direction;

/**
 * Pure-logic Xiangqi event particle presets, transition routing, and exact world-space
 * board intersection coordinates shared between server routing and client VFX rendering.
 */
public final class XiangqiVfx {

    public static final int MAX_PARTICLES_PER_EVENT = 44;
    public static final double SYNC_RADIUS = 40.0D;
    public static final double TABLE_WIDTH = 1.32D;
    public static final double TABLE_DEPTH = 1.40D;
    public static final double TABLE_HEIGHT = 0.52D;
    public static final double BOARD_WIDTH = 0.96D;
    public static final double BOARD_DEPTH = 1.08D;
    public static final double CELL_STEP_X = BOARD_WIDTH / 9.0D;
    public static final double CELL_STEP_Z = BOARD_DEPTH / 10.0D;
    public static final double BOARD_SURFACE_Y = 0.535D;
    public static final double BOARD_GRID_Y = 0.537D;
    public static final double BOARD_TOP_Y = 0.539D;

    public enum Preset {
        CAPTURE(10, 18, 0xE8B454),
        CANNON_CAPTURE(14, 28, 0xFF7B2E),
        CHECK(16, 26, 0xFF3E36),
        CHECKMATE_STALEMATE(22, 44, 0xD96BFF),
        WIN(20, 36, 0xFFD86B);

        public final int durationTicks;
        public final int particleBudget;
        public final int defaultRgb;

        Preset(int durationTicks, int particleBudget, int defaultRgb) {
            this.durationTicks = durationTicks;
            this.particleBudget = Math.min(MAX_PARTICLES_PER_EVENT, particleBudget);
            this.defaultRgb = defaultRgb;
        }

        public static Preset byOrdinal(int ord) {
            Preset[] vals = values();
            return ord >= 0 && ord < vals.length ? vals[ord] : null;
        }
    }

    public static final class Event {
        public final Preset preset;
        public final int fromCol;
        public final int fromRow;
        public final int toCol;
        public final int toRow;
        public final int checkCol;
        public final int checkRow;

        public Event(Preset preset, int fromCol, int fromRow, int toCol, int toRow, int checkCol, int checkRow) {
            this.preset = preset;
            this.fromCol = fromCol;
            this.fromRow = fromRow;
            this.toCol = toCol;
            this.toRow = toRow;
            this.checkCol = checkCol;
            this.checkRow = checkRow;
        }
    }

    private XiangqiVfx() {
    }

    public static Event route(XiangqiMoveEvent ev, XiangqiBoard board) {
        if (ev == null) {
            return null;
        }
        int gCol = 4;
        int gRow = 9;
        if (board != null) {
            XiangqiSide checkedSide = ev.winner != null ? ev.winner.opposite()
                    : (ev.actor != null ? ev.actor.opposite() : board.turn());
            int gIdx = board.generalIndex(checkedSide);
            if (gIdx >= 0) {
                gCol = XiangqiMove.colOf(gIdx);
                gRow = XiangqiMove.rowOf(gIdx);
            }
        }
        if (ev.hasTag(XiangqiMoveEvent.Type.CHECKMATE) || ev.hasTag(XiangqiMoveEvent.Type.STALEMATE)) {
            int tc = ev.toCol >= 0 ? ev.toCol : gCol;
            int tr = ev.toRow >= 0 ? ev.toRow : gRow;
            return new Event(Preset.CHECKMATE_STALEMATE, ev.fromCol, ev.fromRow, tc, tr, gCol, gRow);
        }
        if (ev.winner != null) {
            return new Event(Preset.WIN, ev.fromCol, ev.fromRow, ev.toCol, ev.toRow, gCol, gRow);
        }
        if (ev.hasTag(XiangqiMoveEvent.Type.CHECK)) {
            return new Event(Preset.CHECK, ev.fromCol, ev.fromRow, ev.toCol, ev.toRow, gCol, gRow);
        }
        if (ev.hasTag(XiangqiMoveEvent.Type.CANNON_CAPTURE)) {
            return new Event(Preset.CANNON_CAPTURE, ev.fromCol, ev.fromRow, ev.toCol, ev.toRow, gCol, gRow);
        }
        if (ev.hasTag(XiangqiMoveEvent.Type.CAPTURE)) {
            return new Event(Preset.CAPTURE, ev.fromCol, ev.fromRow, ev.toCol, ev.toRow, gCol, gRow);
        }
        return null;
    }

    /**
     * Converts board intersection (col 0..8, row 0..9) into world coordinates matching XiangqiTableRenderer.
     */
    public static double[] boardCellWorldPos(int tableX, int tableY, int tableZ, Direction facing, int col, int row) {
        Direction front = facing == null ? Direction.SOUTH : facing;
        double lx = (col - 4.0D) * CELL_STEP_X;
        double lz = (4.5D - row) * CELL_STEP_Z;
        double cosTheta = -front.getOffsetZ();
        double sinTheta = -front.getOffsetX();
        double wx = tableX + 0.5D + lx * cosTheta + lz * sinTheta;
        double wy = tableY + BOARD_TOP_Y;
        double wz = tableZ + 0.5D - lx * sinTheta + lz * cosTheta;
        return new double[]{wx, wy, wz};
    }
}
