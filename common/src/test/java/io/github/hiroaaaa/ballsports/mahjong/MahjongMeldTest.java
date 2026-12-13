package io.github.hiroaaaa.ballsports.mahjong;

import io.github.hiroaaaa.ballsports.mahjong.core.model.Meld;
import io.github.hiroaaaa.ballsports.mahjong.core.model.MeldType;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableLayout.MeldGroup;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableLayout.MeldTilePlacement;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableLayout.*;
import static org.junit.jupiter.api.Assertions.*;

class MahjongMeldTest {
    @Test
    void savedCallsPreserveSourceAndTile() {
        Meld chi = new Meld(MeldType.CHI, Arrays.asList(2, 3, 4), 3, 4);
        Meld copy = Meld.restore("CHI", chi.saveData());
        assertEquals(4, copy.getCalledTile());
        assertEquals(3, copy.getTargetSeat());
        assertEquals(2, Meld.restore("CHI", new int[]{3, 2, 3, 4}).getCalledTile());
        assertNull(Meld.restore("", new int[0]));
        assertNull(Meld.restore("PENG", new int[]{2, 99, 99, 99}));
        Meld kong = new Meld(MeldType.PENG, Arrays.asList(5, 5, 5), 2).upgradeToJiaGang();
        assertEquals(2, Meld.restore("JIA_GANG", kong.saveData()).getTargetSeat());
        List<MeldTilePlacement> tiles = computeMeldLayout(new MeldGroup(MeldType.CHI, 0, 3, 2)).getTiles();
        assertEquals(2, tiles.get(0).getTileIndex());
        assertEquals(0, tiles.get(1).getTileIndex());
        assertEquals(1, tiles.get(2).getTileIndex());
        assertEquals(90F, tiles.get(0).getRotYDeg());
    }

    @Test
    void concealedKongFacesDependOnRuleEvenForTheOwner() {
        for (int i = 0; i < 4; i++) {
            assertEquals(i == 0 || i == 3, Meld.isFaceDown(MeldType.AN_GANG, "riichi", i));
            for (String rule : Arrays.asList("guobiao", "sichuan", "hk")) {
                assertTrue(Meld.isFaceDown(MeldType.AN_GANG, rule, i));
                assertFalse(Meld.isFaceDown(MeldType.JIA_GANG, rule, i));
            }
        }
    }

    @Test
    void sourceAndStackForEverySeat() {
        for (int seat = 0; seat < 4; seat++) {
            for (int offset = 1; offset <= 3; offset++) {
                for (MeldType type : new MeldType[]{MeldType.PENG, MeldType.MIN_GANG, MeldType.JIA_GANG}) {
                    int width = type == MeldType.MIN_GANG ? 4 : 3;
                    int side = offset == 3 ? 0 : offset == 2 ? 1 : width - 1;
                    MeldGroup group = new MeldGroup(type, seat, (seat + offset) % 4, 0);
                    List<MeldTilePlacement> tiles = computeMeldLayout(group).getTiles();
                    assertEquals(type.getTileCount(), tiles.size());
                    for (int i = 0; i < width; i++) {
                        assertEquals(i == side ? 90F : 0F, tiles.get(i).getRotYDeg());
                        if (i > 0) assertTrue(tiles.get(i).getCenterX() > tiles.get(i - 1).getCenterX());
                    }
                    if (type == MeldType.JIA_GANG) {
                        assertEquals(tiles.get(side).getCenterX(), tiles.get(3).getCenterX());
                        assertEquals(tiles.get(side).getCenterZ(), tiles.get(3).getCenterZ());
                        assertEquals(MELD_TILE_T, tiles.get(3).getLift());
                        assertEquals(90F, tiles.get(3).getRotYDeg());
                    }
                }
            }
        }
    }

    @Test
    void allCombinationsStayClearOfRimHandWallsAndOtherGroups() {
        for (int code = 0; code < 625; code++) {
            MeldGroup[] groups = new MeldGroup[4];
            int v = code;
            for (int i = 0; i < 4; i++, v /= 5) {
                groups[i] = new MeldGroup(MeldType.values()[v % 5], 0, 3, 0);
            }
            MeldLayoutResult layout = computeMeldLayout(groups);
            List<MeldTilePlacement> tiles = layout.getTiles();
            for (int i = 0; i < tiles.size(); i++) {
                MeldTilePlacement a = tiles.get(i);
                assertTrue(Math.max(a.getCenterX() + a.getSizeX()/2, a.getCenterZ() + a.getSizeZ()/2) <= INNER_WOOD_EDGE);
                assertTrue(Math.max(a.getCenterX() - a.getSizeX()/2, a.getCenterZ() - a.getSizeZ()/2) > WALL_SLOT_OUTER_Z);
                for (int j = 0; j < i; j++) {
                    MeldTilePlacement b = tiles.get(j);
                    assertTrue(a.getLift() != b.getLift()
                        || Math.abs(a.getCenterX() - b.getCenterX()) >= (a.getSizeX() + b.getSizeX()) / 2
                        || Math.abs(a.getCenterZ() - b.getCenterZ()) >= (a.getSizeZ() + b.getSizeZ()) / 2);
                }
            }
            assertTrue(drawnTileCenterX(1, true, computeHandShiftX(1, true, layout)) + TILE_W/2 < layout.getFrontMinX());
        }
    }
}
