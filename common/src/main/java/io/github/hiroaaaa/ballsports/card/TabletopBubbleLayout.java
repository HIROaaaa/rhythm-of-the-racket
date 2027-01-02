package io.github.hiroaaaa.ballsports.card;

/**
 * Pure Java 8 Z-layer order contract and screen-space overhead placement solver for top-layer
 * maid dialogue bubbles rendered inside tabletop interaction and spectator screens
 * ({@code FolioActionScreen}, {@code RoundScreen}, {@code CardSpectatorScreen}).
 *
 * <p>Guarantees bubbles always render strictly above all hand fan cards, hovered/dragged cards,
 * glowing Bezier aiming arrows, workbench craft modals, overhead heart plaques, and hover detail
 * cards, while remaining below the virtual pointer cursor and strictly clamped inside the viewport
 * without overlapping the speaking maid's overhead heart plaque.</p>
 */
public final class TabletopBubbleLayout {
    /** Highest Z plane used by resting / hovered curved hand fan cards. */
    public static final float FAN_MAX_Z = 240.0F;
    /** Z plane used by docked/dragged cards, workbench dragged cards, and aiming arrows. */
    public static final float DRAG_CARD_Z = 260.0F;
    /** Z plane used by bottom-right hover detail overlays. */
    public static final float DETAIL_OVERLAY_Z = 450.0F;
    /** Top-layer Z plane for tabletop maid speech bubbles (strictly above all cards &amp; modals). */
    public static final float BUBBLE_TOP_Z = 480.0F;
    /** Virtual cursor plane in captured pointer mode (remains above bubbles). */
    public static final float CURSOR_Z = 500.0F;

    public static final int EDGE_PAD = 6;
    public static final int PLAQUE_GAP = 6;
    public static final int HEAD_GAP = 8;

    public static final class Placement {
        public final int x;
        public final int y;
        public final int width;
        public final int height;
        public final boolean drawTail;
        public final int tailX;
        public final float z;

        public Placement(int x, int y, int width, int height, boolean drawTail, int tailX, float z) {
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
            this.drawTail = drawTail;
            this.tailX = tailX;
            this.z = z;
        }
    }

    private TabletopBubbleLayout() {
    }

    /**
     * Places a maid dialogue bubble in scaled GUI coordinates at {@link #BUBBLE_TOP_Z}.
     *
     * <ol>
     *   <li>If the speaking maid has a visible overhead seat plaque (non-self-capsule), places the
     *       bubble cleanly above the plaque (or beside/below it if clipped at the top edge) with
     *       zero overlap against the plaque's hearts.</li>
     *   <li>Else if the speaking maid's 3D head projected onto the screen, places the bubble
     *       centered directly above the head point, clamped inside the viewport.</li>
     *   <li>Otherwise falls back to the upper-center safe strip so lines stay readable even when
     *       the speaking maid is outside the current camera frustum.</li>
     * </ol>
     */
    public static Placement place(int sw, int sh, int boxW, int boxH,
                                  int topSafeY, int bottomSafeY,
                                  boolean hasPlaque, float plaqueX, float plaqueY,
                                  float plaqueW, float plaqueH, boolean plaqueIsSelfCapsule,
                                  boolean headVisible, float headX, float headY) {
        int clampedW = Math.max(40, Math.min(boxW, Math.max(40, sw - EDGE_PAD * 2)));
        int clampedH = Math.max(16, Math.min(boxH, Math.max(16, sh - topSafeY - bottomSafeY)));
        int minX = EDGE_PAD;
        int maxX = Math.max(minX, sw - clampedW - EDGE_PAD);
        int minY = Math.max(EDGE_PAD, topSafeY);
        int maxY = Math.max(minY, sh - clampedH - Math.max(EDGE_PAD, bottomSafeY));

        if (hasPlaque && !plaqueIsSelfCapsule) {
            float plaqueCenterX = plaqueX + plaqueW * 0.5F;
            int prefX = clampInt(Math.round(plaqueCenterX - clampedW * 0.5F), minX, maxX);
            int aboveY = Math.round(plaqueY) - PLAQUE_GAP - clampedH;

            // Preferred: directly above the overhead heart plaque with pointer tail
            if (aboveY >= minY) {
                int y = clampInt(aboveY, minY, maxY);
                if (!overlaps(prefX, y, clampedW, clampedH, plaqueX, plaqueY, plaqueW, plaqueH)) {
                    int tailX = clampTailX(Math.round(plaqueCenterX), prefX, clampedW);
                    return new Placement(prefX, y, clampedW, clampedH, true, tailX, BUBBLE_TOP_Z);
                }
            }
            // Secondary: top-clamped above plaque if still completely clear of the plaque top
            if (minY + clampedH + 3 <= Math.round(plaqueY)) {
                int tailX = clampTailX(Math.round(plaqueCenterX), prefX, clampedW);
                return new Placement(prefX, minY, clampedW, clampedH, true, tailX, BUBBLE_TOP_Z);
            }
            // Tertiary: place cleanly beside the plaque (side with more available viewport space)
            int rightX = Math.round(plaqueX + plaqueW) + PLAQUE_GAP;
            int leftX = Math.round(plaqueX) - PLAQUE_GAP - clampedW;
            boolean fitsRight = rightX + clampedW <= sw - EDGE_PAD;
            boolean fitsLeft = leftX >= EDGE_PAD;
            int sideY = clampInt(Math.round(plaqueY + (plaqueH - clampedH) * 0.5F), minY, maxY);
            if (fitsRight && (!fitsLeft || (sw - rightX) >= (leftX + clampedW))) {
                return new Placement(rightX, sideY, clampedW, clampedH, false, rightX, BUBBLE_TOP_Z);
            }
            if (fitsLeft) {
                return new Placement(leftX, sideY, clampedW, clampedH, false, leftX + clampedW, BUBBLE_TOP_Z);
            }
            // Last plaque-avoiding option: directly below the plaque
            int belowY = clampInt(Math.round(plaqueY + plaqueH) + PLAQUE_GAP, minY, maxY);
            return new Placement(prefX, belowY, clampedW, clampedH, false, prefX + clampedW / 2, BUBBLE_TOP_Z);
        }

        if (headVisible) {
            int prefX = clampInt(Math.round(headX - clampedW * 0.5F), minX, maxX);
            int prefY = clampInt(Math.round(headY) - HEAD_GAP - clampedH, minY, maxY);
            boolean above = prefY + clampedH <= Math.round(headY) + 4;
            int tailX = clampTailX(Math.round(headX), prefX, clampedW);
            return new Placement(prefX, prefY, clampedW, clampedH, above, tailX, BUBBLE_TOP_Z);
        }

        // Off-screen speaker fallback: upper-center safe zone (strictly above bottom hand fan)
        int fallbackX = clampInt((sw - clampedW) / 2, minX, maxX);
        int fallbackY = clampInt(minY + 10, minY, maxY);
        return new Placement(fallbackX, fallbackY, clampedW, clampedH, false, fallbackX + clampedW / 2, BUBBLE_TOP_Z);
    }

    public static boolean overlaps(float ax, float ay, float aw, float ah,
                                   float bx, float by, float bw, float bh) {
        return ax < bx + bw && ax + aw > bx && ay < by + bh && ay + ah > by;
    }

    private static int clampTailX(int targetX, int boxX, int boxW) {
        int pad = Math.min(10, Math.max(4, boxW / 4));
        return clampInt(targetX, boxX + pad, boxX + boxW - pad);
    }

    private static int clampInt(int value, int min, int max) {
        if (max < min) return min;
        return Math.max(min, Math.min(max, value));
    }
}
