package io.github.hiroaaaa.ballsports.card;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.util.StringIdentifiable;

public enum CardLayout implements StringIdentifiable {
    SQUARE(0x166954), OVAL(0x184467), PARTY(0x762954), DEALER(0x176d72);

    @Override
    public String asString() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    // Local chair joinery, shared by the mesh and the rotated collision sampler.
    public interface Part {
        void box(double x,double y,double z,double w,double h,double depth,int material);
    }

    public static void chair(Part p) {
        p.box(0,0,0,.5,.065,.46,0);
        p.box(0,.065,0,.42,.032,.38,1);
        p.box(0,.097,0,.19,.28,.19,0);
        p.box(0,.377,0,.42,.048,.39,1);
        p.box(0,.425,0,.62,.063,.56,0);
        p.box(0,.488,0,.60,.018,.54,1);
        p.box(0,.506,0,.57,.084,.51,2);
        for (int side=-1;side<=1;side+=2) {
            p.box(side*.262,.44,-.282,.088,.72,.08,0);
            p.box(side*.262,1.12,-.282,.092,.045,.085,1);
            p.box(side*.155,.59,-.282,.036,.51,.05,0);
        }
        p.box(0,.64,-.28,.47,.058,.06,0);
        p.box(0,.79,-.28,.26,.22,.07,2);
        p.box(0,.85,-.28,.09,.10,.078,1);
        p.box(0,1.06,-.28,.60,.075,.085,0);
        p.box(0,1.135,-.28,.48,.024,.09,1);
    }

    public final int felt;
    CardLayout(int felt) { this.felt = felt; }

    // Clockwise from the straight dealer edge. All surfaces are star-shaped about the pedestal.
    public double radius(double angle) {
        double x = Math.abs(Math.sin(angle)), z = Math.cos(angle);
        switch (this) {
            case SQUARE: return 1.06 / Math.max(x, Math.abs(z));
            case OVAL: return 1 / Math.hypot(x / 1.49, z / 1.08);
            case DEALER: return Math.min(1.44, z > 0 ? .54 / z : 1.44);
            default: return 1.38 / Math.cos(Math.IEEEremainder(angle, Math.PI / 4));
        }
    }

    public double angle(int index, int seats) {
        if (this == DEALER && index > 0) return Math.PI * (.45 + 1.1 * (index - 1) / (seats - 2));
        return 2 * Math.PI * index / seats;
    }

    public double distance(int index, int seats) {
        if (this == DEALER && index == 0) return 1.10;
        return radius(angle(index, seats)) + .56;
    }

    public static double seatScale(int i, int before, int after, double t) {
        return i >= before ? smooth((t-.75)*4) : i >= after ? smooth(1-t*4) : 1;
    }

    public double seatAngle(CardLayout target, int i, int before, int after, double t) {
        if (i >= before) return target.angle(i,after);
        if (i >= after) return angle(i,before);
        return mix(angle(i,before),target.angle(i,after),smooth((t-.25)*2));
    }

    public double seatRadius(CardLayout target, double angle, double t) {
        return mix(radius(angle),target.radius(angle),t) + .56 + .15*Math.sin(Math.PI*t);
    }

    /** Transient navigation progress. Restarting a brain cannot touch seat ownership. */
    public static final class Approach {
        private double best=Double.MAX_VALUE;
        private int stalled;

        public void reset() {
            stalled=0;
            best=Double.MAX_VALUE;
        }

        public boolean needsRecovery(double distance) {
            if (distance<best-.08) {
                best=distance;
                stalled=0;
            }
            if (++stalled<240) return false;
            reset();
            return true;
        }
    }

    public static double exitAngle(double angle,int n) {
        int step=n%32;
        return angle+(step%2==0?1:-1)*((step+1)/2)*Math.PI/16;
    }

    public static double progress(long start, long now, float partial) {
        if (start < 0 || now < start) return 1;
        double t = Math.min(1, (now - start + partial) / 20.0);
        return smooth(t);
    }

    public static double smooth(double t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }

    public static double mix(double a, double b, double t) { return a + (b - a) * t; }

    /** Minimum safety clearance (in blocks) around the center shared deck/board exclusion AABB. */
    public static final double DECK_SAFETY_MARGIN = 0.07D;
    /** Safe inner felt boundary fraction (actual felt inner rim is 0.96 * radius). */
    public static final double FELT_SAFE_RADIUS_SCALE = 0.92D;
    /** Minimum readable horizontal pitch as a fraction of rendered card width (keeps rank/suit visible). */
    public static final double MIN_STEP_WIDTH_RATIO = 0.36D;
    /** Row Z spacing as a fraction of rendered card depth when wrapping into 2 rows. */
    public static final double ROW_DEPTH_RATIO = 0.56D;

    /** Axis-aligned 2D bounding box in table-local XZ coordinates. */
    public static final class Rect2D {
        public final double minX, minZ, maxX, maxZ;

        public Rect2D(double minX, double minZ, double maxX, double maxZ) {
            this.minX = minX;
            this.minZ = minZ;
            this.maxX = maxX;
            this.maxZ = maxZ;
        }

        public boolean isEmpty() {
            return maxX <= minX || maxZ <= minZ;
        }

        public boolean intersects(Rect2D other) {
            if (other == null || isEmpty() || other.isEmpty()) return false;
            return minX < other.maxX && maxX > other.minX && minZ < other.maxZ && maxZ > other.minZ;
        }

        public Rect2D expanded(double margin) {
            if (isEmpty()) return this;
            return new Rect2D(minX - margin, minZ - margin, maxX + margin, maxZ + margin);
        }

        public Rect2D union(Rect2D other) {
            if (other == null || other.isEmpty()) return this;
            if (isEmpty()) return other;
            return new Rect2D(
                    Math.min(minX, other.minX),
                    Math.min(minZ, other.minZ),
                    Math.max(maxX, other.maxX),
                    Math.max(maxZ, other.maxZ)
            );
        }
    }

    /** Resolved 3D tabletop transform for a single flat card or slot in table-local space. */
    public static final class CardSlot {
        public final double x, yOffset, z, width, depth, scale, yawRad;
        public final Rect2D bounds;

        CardSlot(double x, double yOffset, double z, double width, double depth, double scale, double yawRad, Rect2D bounds) {
            this.x = x;
            this.yOffset = yOffset;
            this.z = z;
            this.width = width;
            this.depth = depth;
            this.scale = scale;
            this.yawRad = yawRad;
            this.bounds = bounds;
        }
    }

    /** Layout of the center deck and shared board/kitty cards, plus their safety exclusion AABB. */
    public static final class CenterTableLayout {
        public final boolean hasDeck;
        public final double deckX, deckZ, deckYawRad;
        public final List<CardSlot> boardSlots;
        public final List<CardSlot> bottomSlots;
        public final Rect2D rawBounds;
        public final Rect2D exclusionBounds;

        public CardSlot unoEndpoint(boolean pickup, int remaining) {
            if (!pickup) return boardSlots.get(0);
            return createSlot(deckX, 0.970D + Math.min(.18D, remaining * .0013D) - .975D, deckZ,
                    CardDisplay.STACK_W, CardDisplay.STACK_D, 0, CardDisplay.STACK_W / CardDisplay.WIDTH, deckYawRad);
        }

        CenterTableLayout(boolean hasDeck, double deckX, double deckZ, double deckYawRad,
                          List<CardSlot> boardSlots, List<CardSlot> bottomSlots,
                          Rect2D rawBounds, Rect2D exclusionBounds) {
            this.hasDeck = hasDeck;
            this.deckX = deckX;
            this.deckZ = deckZ;
            this.deckYawRad = deckYawRad;
            this.boardSlots = Collections.unmodifiableList(boardSlots);
            this.bottomSlots = Collections.unmodifiableList(bottomSlots);
            this.rawBounds = rawBounds;
            this.exclusionBounds = exclusionBounds;
        }
    }

    /** Layout of a single seat's flat cards on the felt, rotated to face the local observer. */
    public static final class SeatCardGroup {
        public final List<CardSlot> cards;
        public final Rect2D bounds;
        public final int rows;
        public final double stepX, scale;

        SeatCardGroup(List<CardSlot> cards, Rect2D bounds, int rows, double stepX, double scale) {
            this.cards = Collections.unmodifiableList(cards);
            this.bounds = bounds;
            this.rows = rows;
            this.stepX = stepX;
            this.scale = scale;
        }
    }

    /**
     * Converts a table-center-to-camera offset (dx, dz) into the polar angle convention used
     * by {@link #angle(int, int)} (0 = -Z, +PI/2 = +X, PI = +Z).
     */
    public static double viewerAngleFromCameraOffset(double dx, double dz, double fallbackAngle) {
        if (Math.hypot(dx, dz) < 1.0e-4D) {
            return fallbackAngle;
        }
        return Math.atan2(dx, -dz);
    }

    /** Y-rotation (radians) that orients a flat card upright & left-to-right for an observer at viewerAngle. */
    public static double cardYawForViewer(double viewerAngle) {
        return Math.PI - viewerAngle;
    }

    private static Rect2D slotBounds(double cx, double cz, double width, double depth, double border, double yawRad) {
        double hw = (width + border) * 0.5D;
        double hd = (depth + border) * 0.5D;
        double cos = Math.cos(yawRad);
        double sin = Math.sin(yawRad);
        double ex = hw * Math.abs(cos) + hd * Math.abs(sin);
        double ez = hw * Math.abs(sin) + hd * Math.abs(cos);
        return new Rect2D(cx - ex, cz - ez, cx + ex, cz + ez);
    }

    private static CardSlot createSlot(double cx, double yOffset, double cz, double width, double depth,
                                       double border, double scale, double yawRad) {
        return new CardSlot(cx, yOffset, cz, width, depth, scale, yawRad,
                slotBounds(cx, cz, width, depth, border, yawRad));
    }

    private static boolean slotInsideFelt(CardLayout layout, double cx, double cz,
                                          double width, double depth, double border, double yawRad) {
        double hw = (width + border) * 0.5D;
        double hd = (depth + border) * 0.5D;
        double cos = Math.cos(yawRad);
        double sin = Math.sin(yawRad);
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sz = -1; sz <= 1; sz += 2) {
                double lx = sx * hw;
                double lz = sz * hd;
                double px = cx + lx * cos + lz * sin;
                double pz = cz - lx * sin + lz * cos;
                double r = Math.hypot(px, pz);
                if (r > 1.0e-6D) {
                    double maxR = FELT_SAFE_RADIUS_SCALE * layout.radius(Math.atan2(px, -pz));
                    if (r > maxR) return false;
                }
            }
        }
        return true;
    }

    /**
     * Computes observer-oriented placements for the center deck, center board (UNO discard / Hold'em
     * community cards), and kitty cards (Dou Dizhu bottom), together with their collision-safe AABB.
     */
    public static CenterTableLayout layoutCenter(CardRules.Game game, CardLayout layout,
                                                 double viewerAngle, boolean hasDeck,
                                                 int boardCount, int bottomCount) {
        double yawRad = cardYawForViewer(viewerAngle);
        double rx = -Math.cos(viewerAngle);
        double rz = -Math.sin(viewerAngle);
        double nx = Math.sin(viewerAngle);
        double nz = -Math.cos(viewerAngle);

        List<CardSlot> boardSlots = new ArrayList<>();
        List<CardSlot> bottomSlots = new ArrayList<>();
        Rect2D raw = new Rect2D(0, 0, 0, 0);

        if (layout == DEALER) {
            double deckX = 0.52D;
            double deckZ = -0.22D;
            if (hasDeck) {
                raw = slotBounds(deckX, deckZ, 0.29D, 0.36D, 0.0D, 0.0D);
            } else {
                raw = slotBounds(deckX, deckZ, 0.29D, 0.36D, 0.0D, 0.0D);
            }
            return new CenterTableLayout(hasDeck, deckX, deckZ, 0.0D, boardSlots, bottomSlots,
                    raw, raw.expanded(DECK_SAFETY_MARGIN));
        }

        double deckX = 0.0D;
        double deckZ = 0.0D;

        if (game == CardRules.Game.TEXAS_HOLDEM) {
            double slotScale = 0.64D * CardDisplay.TEXAS_SCALE / CardDisplay.CARD_SCALE;
            double cardW = CardDisplay.WIDTH * slotScale;
            double cardD = CardDisplay.DEPTH * slotScale;
            double pitch = cardW * 1.04D + 0.008D;
            double boardOffsetZ = hasDeck ? 0.09D : 0.0D;
            if (hasDeck) {
                double deckObsZ = boardOffsetZ - (cardD * 1.04D + CardDisplay.STACK_D) * 0.5D - 0.035D;
                deckX = deckObsZ * nx;
                deckZ = deckObsZ * nz;
                raw = raw.union(slotBounds(deckX, deckZ, CardDisplay.STACK_W, CardDisplay.STACK_D, 0.008D, yawRad));
            }
            for (int j = 0; j < 5; j++) {
                double obsX = (j - 2) * pitch;
                double cx = obsX * rx + boardOffsetZ * nx;
                double cz = obsX * rz + boardOffsetZ * nz;
                CardSlot slot = createSlot(cx, j * 0.003D, cz, cardW, cardD, 0.008D * slotScale, slotScale, yawRad);
                boardSlots.add(slot);
                raw = raw.union(slot.bounds);
            }
        } else if (game == CardRules.Game.UNO) {
            double discardScale = 0.88D;
            double discardW = CardDisplay.WIDTH * discardScale;
            double discardD = CardDisplay.DEPTH * discardScale;
            double offset = (CardDisplay.STACK_W + discardW) * 0.25D + 0.04D;
            double deckObsX = boardCount > 0 ? -offset : 0.0D;
            double boardObsX = hasDeck ? offset : 0.0D;
            if (hasDeck) {
                deckX = deckObsX * rx;
                deckZ = deckObsX * rz;
                raw = raw.union(slotBounds(deckX, deckZ, CardDisplay.STACK_W, CardDisplay.STACK_D, 0.008D, yawRad));
            }
            if (boardCount > 0) {
                double cx = boardObsX * rx;
                double cz = boardObsX * rz;
                CardSlot slot = createSlot(cx, 0.0D, cz, discardW, discardD, 0.008D * discardScale, discardScale, yawRad);
                boardSlots.add(slot);
                raw = raw.union(slot.bounds);
            }
        } else if (game == CardRules.Game.DOU_DIZHU) {
            if (boardCount > 0) {
                hasDeck = false;
                bottomCount = 0;
                int rows = (boardCount - 1) * CardDisplay.WIDTH * MIN_STEP_WIDTH_RATIO + CardDisplay.WIDTH > 1.04D ? 2 : 1;
                int cols = (boardCount + rows - 1) / rows;
                double scale = rows == 1 ? 1.0D : 0.88D;
                double w = CardDisplay.WIDTH * scale, d = CardDisplay.DEPTH * scale;
                for (int j = 0; j < boardCount; j++) {
                    int row = j / cols, n = Math.min(cols, boardCount - row * cols);
                    double step = Math.min(w + 0.012D, (1.04D - w) / Math.max(1, n - 1));
                    double x = (j % cols - (n - 1) * 0.5D) * step;
                    double z = (row - (rows == 1 ? 0.0D : (double)(boardCount - cols) / boardCount)) * (d + 0.018D);
                    CardSlot slot = createSlot(x * rx + z * nx, j * 0.001D, x * rz + z * nz,
                            w, d, 0.004D, scale, yawRad);
                    boardSlots.add(slot);
                    raw = raw.union(slot.bounds);
                }
            }
            double offset = (CardDisplay.STACK_D + 0.10D) * 0.5D;
            double deckObsZ = bottomCount > 0 ? -offset : 0.0D;
            double bottomObsZ = hasDeck ? offset : 0.0D;
            if (hasDeck) {
                deckX = deckObsZ * nx;
                deckZ = deckObsZ * nz;
                raw = raw.union(slotBounds(deckX, deckZ, CardDisplay.STACK_W, CardDisplay.STACK_D, 0.008D, yawRad));
            }
            if (bottomCount > 0) {
                double step = Math.min(CardDisplay.BOTTOM_PITCH,
                        0.78D * CardDisplay.CARD_SCALE / Math.max(1, bottomCount - 1));
                for (int j = 0; j < bottomCount; j++) {
                    double obsX = (j - (bottomCount - 1) * 0.5D) * step;
                    double cx = obsX * rx + bottomObsZ * nx;
                    double cz = obsX * rz + bottomObsZ * nz;
                    CardSlot slot = createSlot(cx, j * 0.003D, cz, CardDisplay.STACK_W, CardDisplay.STACK_D,
                            0.004D, 1.0D, yawRad);
                    bottomSlots.add(slot);
                    raw = raw.union(slot.bounds);
                }
            }
        } else if (hasDeck) {
            raw = raw.union(slotBounds(0.0D, 0.0D, CardDisplay.STACK_W, CardDisplay.STACK_D, 0.008D, yawRad));
        }

        Rect2D exclusion = raw.expanded(DECK_SAFETY_MARGIN);
        return new CenterTableLayout(hasDeck, deckX, deckZ, yawRad, boardSlots, bottomSlots, raw, exclusion);
    }

    /**
     * Computes a collision-free, observer-oriented card group anchored in front of {@code seatIndex}.
     * Automatically pushes outward from {@code center.exclusionBounds}, compresses card horizontal step,
     * wraps long plays into 2 rows, and scales down only as a final safeguard so AABB overlap with the
     * center deck and felt boundary overflow are mathematically impossible.
     */
    public static SeatCardGroup layoutSeatCards(CardLayout layout, int seatIndex, int seatCount,
                                                double viewerAngle, CenterTableLayout center,
                                                int cardCount, boolean dealerMode) {
        if (cardCount <= 0 || seatCount <= 0) {
            return new SeatCardGroup(Collections.<CardSlot>emptyList(), new Rect2D(0, 0, 0, 0), 1, 0.0D, 1.0D);
        }
        double yawRad = cardYawForViewer(viewerAngle);
        double seatAngle = layout.angle(seatIndex, seatCount);
        double ux = Math.sin(seatAngle);
        double uz = -Math.cos(seatAngle);
        double rimRadius = layout.radius(seatAngle);
        boolean showdown = center != null && center.boardSlots.size() == 5 && cardCount == 2;
        double baseScale = showdown ? 0.82D : 0.72D;
        double nominalAnchorR = dealerMode
                ? (seatIndex == 0 ? 0.20D : 0.96D)
                : 0.60D * rimRadius;
        double minR = dealerMode && seatIndex == 0 ? 0.08D : 0.22D;
        double maxR = 0.93D * rimRadius;
        double baseAnchorX = (dealerMode && seatIndex == 0) ? -0.18D : 0.0D;
        double baseAnchorZ = (dealerMode && seatIndex == 0) ? -0.02D : 0.0D;

        double[] scales = {1.0D, 0.90D, 0.80D, 0.70D, 0.60D, 0.50D, 0.42D, 0.35D, 0.28D, 0.21D, 0.15D, 0.10D};
        int[] rowOptions = cardCount <= 1 ? new int[]{1}
                : cardCount <= 6 ? new int[]{1, 2}
                : new int[]{2, 1};

        for (double scaleFactor : scales) {
            double effectiveScale = baseScale * scaleFactor;
            double cardW = CardDisplay.WIDTH * effectiveScale;
            double cardD = CardDisplay.DEPTH * effectiveScale;
            double border = 0.008D * effectiveScale;
            double maxStep = cardW * 0.92D;
            double minStep = cardW * MIN_STEP_WIDTH_RATIO;
            double rowStep = cardD * ROW_DEPTH_RATIO;

            for (int rows : rowOptions) {
                int cols = (cardCount + rows - 1) / rows;
                int stepTries = cols <= 1 ? 1 : 9;
                for (int sIdx = 0; sIdx < stepTries; sIdx++) {
                    double frac = stepTries == 1 ? 1.0D : 1.0D - (double) sIdx / (stepTries - 1);
                    double stepX = minStep + (maxStep - minStep) * frac;

                    SeatCardGroup candidate = findBestRadialPlacement(
                            layout, ux, uz, baseAnchorX, baseAnchorZ,
                            minR, maxR, nominalAnchorR,
                            viewerAngle, yawRad, center,
                            cardCount, rows, cols,
                            cardW, cardD, border, effectiveScale, stepX, rowStep
                    );
                    if (candidate != null) {
                        return candidate;
                    }
                }
            }
        }

        // Ultra-defensive fallback: tight compact 2-row cluster at safest radial spot
        double fallbackScale = baseScale * 0.38D;
        int rows = cardCount > 1 ? 2 : 1;
        int cols = (cardCount + rows - 1) / rows;
        return buildSeatGroup(
                baseAnchorX + ux * Math.min(maxR, Math.max(minR, nominalAnchorR)),
                baseAnchorZ + uz * Math.min(maxR, Math.max(minR, nominalAnchorR)),
                viewerAngle, yawRad, cardCount, rows, cols,
                CardDisplay.WIDTH * fallbackScale, CardDisplay.DEPTH * fallbackScale,
                0.008D * fallbackScale, fallbackScale,
                CardDisplay.WIDTH * fallbackScale * MIN_STEP_WIDTH_RATIO,
                CardDisplay.DEPTH * fallbackScale * ROW_DEPTH_RATIO
        );
    }

    private static SeatCardGroup findBestRadialPlacement(CardLayout layout, double ux, double uz,
                                                         double baseAnchorX, double baseAnchorZ,
                                                         double minR, double maxR, double nominalR,
                                                         double viewerAngle, double yawRad,
                                                         CenterTableLayout center,
                                                         int cardCount, int rows, int cols,
                                                         double cardW, double cardD, double border,
                                                         double effectiveScale, double stepX, double rowStep) {
        // Translate a single set of bounds while sampling. Only allocate the winning hand.
        Rect2D bounds = new Rect2D(0, 0, 0, 0);
        double sin = Math.sin(viewerAngle), cos = Math.cos(viewerAngle);
        for (int row = 0; row < rows; row++) {
            int count = Math.min(cols, cardCount - row * cols);
            double z = (row - (rows - 1) * 0.5D) * rowStep;
            bounds = bounds.union(slotBounds(z * sin, -z * cos, cardW + (count - 1) * stepX,
                    cardD, border, yawRad));
        }
        double bestScore = Double.MAX_VALUE, bestR = 0;
        for (int k = 0; k <= 25; k++) {
            double r = minR + (maxR - minR) * (k / 25.0D);
            double score = Math.abs(r - nominalR);
            if (score >= bestScore) continue;
            double ax = baseAnchorX + ux * r, az = baseAnchorZ + uz * r;
            if (center != null) {
                Rect2D box = center.exclusionBounds;
                if (!box.isEmpty() && ax + bounds.minX < box.maxX && ax + bounds.maxX > box.minX
                        && az + bounds.minZ < box.maxZ && az + bounds.maxZ > box.minZ) continue;
            }
            boolean inside = true;
            for (int row = 0; row < rows; row++) {
                int count = Math.min(cols, cardCount - row * cols);
                double z = (row - (rows - 1) * 0.5D) * rowStep;
                if (!slotInsideFelt(layout, ax + z * sin, az - z * cos,
                        cardW + (count - 1) * stepX, cardD, border, yawRad)) {
                    inside = false;
                    break;
                }
            }
            if (inside) {
                bestR = r;
                bestScore = score;
            }
        }
        return bestScore == Double.MAX_VALUE ? null : buildSeatGroup(baseAnchorX + ux * bestR,
                baseAnchorZ + uz * bestR, viewerAngle, yawRad, cardCount, rows, cols,
                cardW, cardD, border, effectiveScale, stepX, rowStep);
    }

    private static SeatCardGroup buildSeatGroup(double anchorX, double anchorZ,
                                              double viewerAngle, double yawRad,
                                              int cardCount, int rows, int cols,
                                              double cardW, double cardD, double border,
                                              double effectiveScale, double stepX, double rowStep) {
        double rx = -Math.cos(viewerAngle);
        double rz = -Math.sin(viewerAngle);
        double nx = Math.sin(viewerAngle);
        double nz = -Math.cos(viewerAngle);

        List<CardSlot> slots = new ArrayList<>(cardCount);
        Rect2D bounds = new Rect2D(0, 0, 0, 0);
        for (int idx = 0; idx < cardCount; idx++) {
            int row = idx / cols;
            int col = idx % cols;
            int rowCount = Math.min(cols, cardCount - row * cols);
            double obsX = (col - (rowCount - 1) * 0.5D) * stepX;
            // Row 0 is placed slightly farther (-obsZ), row 1 slightly nearer (+obsZ) & higher Y
            // so the top-left rank/suit of row 0 remains cleanly readable above row 1.
            double obsZ = rows == 1 ? 0.0D : (row - (rows - 1) * 0.5D) * rowStep;
            double cx = anchorX + obsX * rx + obsZ * nx;
            double cz = anchorZ + obsX * rz + obsZ * nz;
            double yOffset = idx * 0.002D;
            CardSlot slot = createSlot(cx, yOffset, cz, cardW, cardD, border, effectiveScale, yawRad);
            slots.add(slot);
            bounds = bounds.union(slot.bounds);
        }
        return new SeatCardGroup(slots, bounds, rows, stepX, effectiveScale);
    }
}
