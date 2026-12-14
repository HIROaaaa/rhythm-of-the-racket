package io.github.hiroaaaa.ballsports.mahjong;

import io.github.hiroaaaa.ballsports.mahjong.core.model.MahjongSameTileMatcher;
import io.github.hiroaaaa.ballsports.mahjong.core.model.MahjongTile;
import io.github.hiroaaaa.ballsports.mahjong.core.model.MeldType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MahjongSameTileMatcherTest {

    @Test
    void matchesPublicRiverAndOpenMeldsIncludingRedFives() {
        int wan5 = MahjongTile.WAN_5.getId();
        int tiao5 = MahjongTile.TIAO_5.getId();
        int bing5 = MahjongTile.BING_5.getId();
        int wan5RedFlag = wan5 | MahjongSameTileMatcher.RED_FIVE_FLAG;
        int tiao5RedFlag = tiao5 | MahjongSameTileMatcher.RED_FIVE_FLAG;
        int bing5RedFlag = bing5 | MahjongSameTileMatcher.RED_FIVE_FLAG;

        // Public river matches ordinary and red-five equivalents, never cross-suit
        assertTrue(MahjongSameTileMatcher.matchesRiverTile(wan5, wan5));
        assertTrue(MahjongSameTileMatcher.matchesRiverTile(wan5, MahjongSameTileMatcher.RED_WAN_5));
        assertTrue(MahjongSameTileMatcher.matchesRiverTile(MahjongSameTileMatcher.RED_WAN_5, wan5));
        assertTrue(MahjongSameTileMatcher.matchesRiverTile(wan5RedFlag, wan5));
        assertTrue(MahjongSameTileMatcher.matchesRiverTile(tiao5, tiao5RedFlag));
        assertTrue(MahjongSameTileMatcher.matchesRiverTile(tiao5, MahjongSameTileMatcher.RED_TIAO_5));
        assertTrue(MahjongSameTileMatcher.matchesRiverTile(bing5, bing5RedFlag));
        assertTrue(MahjongSameTileMatcher.matchesRiverTile(bing5, MahjongSameTileMatcher.RED_BING_5));
        assertFalse(MahjongSameTileMatcher.matchesRiverTile(wan5, tiao5));
        assertFalse(MahjongSameTileMatcher.matchesRiverTile(wan5, bing5));
        assertFalse(MahjongSameTileMatcher.matchesRiverTile(wan5, -1));

        // Open melds (CHI, PENG, MING_GANG, JIA_GANG) match visible face-up tiles
        assertTrue(MahjongSameTileMatcher.matchesOpenMeldTile(wan5, MeldType.CHI, "riichi", 1, wan5RedFlag));
        assertTrue(MahjongSameTileMatcher.matchesOpenMeldTile(tiao5RedFlag, MeldType.PENG, "sichuan", 0, tiao5));
        assertTrue(MahjongSameTileMatcher.matchesOpenMeldTile(bing5, MeldType.MIN_GANG, "riichi", 2, bing5));
        assertTrue(MahjongSameTileMatcher.matchesOpenMeldTile(MahjongTile.EAST.getId(), MeldType.JIA_GANG, "guobiao", 3, MahjongTile.EAST.getId()));
    }

    @Test
    void strictlyBlocksConcealedKongsWallsAndOtherPlayersHands() {
        int wan5 = MahjongTile.WAN_5.getId();
        int zhong = MahjongTile.ZHONG.getId();

        // AN_GANG must never be matched in Riichi (even middle indices) or non-Riichi rules
        for (int idx = 0; idx < 4; idx++) {
            assertFalse(MahjongSameTileMatcher.matchesOpenMeldTile(wan5, MeldType.AN_GANG, "riichi", idx, wan5));
            assertFalse(MahjongSameTileMatcher.matchesOpenMeldTile(wan5, MeldType.AN_GANG, "sichuan", idx, wan5));
            assertFalse(MahjongSameTileMatcher.matchesOpenMeldTile(zhong, MeldType.AN_GANG, "guobiao", idx, zhong));
        }

        // Hidden/desensitized tile IDs (-1) never match
        assertFalse(MahjongSameTileMatcher.matchesOpenMeldTile(wan5, MeldType.PENG, "riichi", 0, -1));
        assertFalse(MahjongSameTileMatcher.matchesRiverTile(-1, wan5));

        // Explicit invariant for closed hands (other players / maids), walls, and unrevealed ura-dora
        for (int id = 0; id < MahjongTile.ALL_TILE_KIND_COUNT; id++) {
            assertFalse(MahjongSameTileMatcher.matchesClosedOrHiddenZone(wan5, id));
            assertFalse(MahjongSameTileMatcher.matchesClosedOrHiddenZone(id, id));
        }
    }

    @Test
    void smoothLiftHeightAndThreeToFourTickInterpolation() {
        assertTrue(MahjongSameTileMatcher.MATCH_LIFT_HEIGHT >= 0.025F
                && MahjongSameTileMatcher.MATCH_LIFT_HEIGHT <= 0.040F);

        float lift = 0.0F;
        // 3 ticks = 0.15s, 4 ticks = 0.20s at 20 TPS
        for (int i = 0; i < 3; i++) {
            lift = MahjongSameTileMatcher.stepLift(lift, true, 0.05F);
        }
        assertTrue(lift > MahjongSameTileMatcher.MATCH_LIFT_HEIGHT * 0.85F,
                "Expected >=85% lift after 3 ticks, got " + lift);

        lift = MahjongSameTileMatcher.stepLift(lift, true, 0.05F); // 4th tick
        assertTrue(lift >= MahjongSameTileMatcher.MATCH_LIFT_HEIGHT * 0.94F,
                "Expected >=94% lift after 4 ticks, got " + lift);

        // Decays smoothly back to 0 when unselected
        for (int i = 0; i < 20; i++) {
            lift = MahjongSameTileMatcher.stepLift(lift, false, 0.05F);
        }
        assertEquals(0.0F, lift, 1.0e-5F);
    }
}
