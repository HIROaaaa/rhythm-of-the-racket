package io.github.hiroaaaa.ballsports.mahjong.core.model;

/**
 * Pure-logic matcher and smooth-lift integrator for highlighting visible table tiles
 * matching the local player's selected/hovered hand tile.
 *
 * <p>Anti-leak invariant: only public discard rivers and face-up open melds can ever match.
 * Concealed kongs (AN_GANG), face-down tiles, walls, and all other players' hands are
 * strictly excluded.</p>
 */
public final class MahjongSameTileMatcher {

    /** Vertical lift in blocks for matched river and open-meld tiles (0.025..0.04). */
    public static final float MATCH_LIFT_HEIGHT = 0.032F;

    /** Exponential smoothing rate (1/s) giving ~3-4 tick (0.15-0.20s) settle. */
    public static final float LIFT_SMOOTH_RATE = 15.0F;

    /** Optional bit flag or dedicated IDs for Riichi red-five tiles (aka-dora 5m/5p/5s). */
    public static final int RED_FIVE_FLAG = 0x100;
    public static final int RED_WAN_5 = 42;
    public static final int RED_TIAO_5 = 43;
    public static final int RED_BING_5 = 44;

    private MahjongSameTileMatcher() {
    }

    /**
     * Normalizes a tile ID to its canonical tile kind, folding red fives (5m/5p/5s)
     * into ordinary 5m/5p/5s so they always match each other.
     */
    public static int canonicalTileKind(int tileId) {
        if (tileId < 0) {
            return -1;
        }
        int base = tileId & ~RED_FIVE_FLAG;
        if (base == RED_WAN_5) {
            return MahjongTile.WAN_5.getId();
        }
        if (base == RED_TIAO_5) {
            return MahjongTile.TIAO_5.getId();
        }
        if (base == RED_BING_5) {
            return MahjongTile.BING_5.getId();
        }
        if (base >= 0 && base < MahjongTile.ALL_TILE_KIND_COUNT) {
            return base;
        }
        return -1;
    }

    public static boolean isSameTileKind(int tileA, int tileB) {
        int a = canonicalTileKind(tileA);
        return a >= 0 && a == canonicalTileKind(tileB);
    }

    /** Matches a visible tile in any player's discard river. */
    public static boolean matchesRiverTile(int selectedTileId, int riverTileId) {
        return isSameTileKind(selectedTileId, riverTileId);
    }

    /**
     * Matches a face-up tile inside an open meld (CHI, PENG, MING_GANG, JIA_GANG).
     * Concealed kongs (AN_GANG) and any face-down tile are unconditionally rejected.
     */
    public static boolean matchesOpenMeldTile(int selectedTileId,
                                              MeldType meldType,
                                              String ruleId,
                                              int tileIndex,
                                              int meldTileId) {
        if (meldType == null || !meldType.isOpen()) {
            return false;
        }
        if (Meld.isFaceDown(meldType, ruleId, tileIndex)) {
            return false;
        }
        if (meldTileId < 0) {
            return false;
        }
        return isSameTileKind(selectedTileId, meldTileId);
    }

    /**
     * Explicit security invariant: other players' hands, tile walls, and unrevealed
     * ura-dora are never highlighted or lifted.
     */
    public static boolean matchesClosedOrHiddenZone(int selectedTileId, int candidateTileId) {
        return false;
    }

    /** Smoothly interpolates tile lift height toward MATCH_LIFT_HEIGHT or 0. */
    public static float stepLift(float currentLift, boolean matched, float frameDtSeconds) {
        float target = matched ? MATCH_LIFT_HEIGHT : 0.0F;
        float dt = Math.max(0.001F, Math.min(0.1F, frameDtSeconds));
        float alpha = 1.0F - (float) Math.exp(-dt * LIFT_SMOOTH_RATE);
        float next = currentLift + (target - currentLift) * alpha;
        if (!matched && next < 0.0004F) {
            return 0.0F;
        }
        if (matched && Math.abs(target - next) < 0.0004F) {
            return target;
        }
        return next;
    }
}
