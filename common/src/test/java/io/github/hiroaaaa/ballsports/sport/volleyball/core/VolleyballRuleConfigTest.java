package io.github.hiroaaaa.ballsports.sport.volleyball.core;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import java.util.UUID;
import io.github.hiroaaaa.ballsports.core.match.volleyball.*;
import io.github.hiroaaaa.ballsports.core.match.NetPlane.Result;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;
import io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyballMatchLogic.Shot;
import static io.github.hiroaaaa.ballsports.core.match.volleyball.VolleyballRuleConfig.*;

class VolleyballRuleConfigTest {

    @Test void rotatedDeckAndMarkings() {
        net.minecraft.util.math.BlockPos origin = new net.minecraft.util.math.BlockPos(-25,70,92);
        for (boolean x : new boolean[]{false,true}) {
            java.util.Set<net.minecraft.util.math.BlockPos> tiles = new java.util.HashSet<>();
            int anchors=0;
            for (int u=-INDOOR.halfDeckLength();u<=INDOOR.halfDeckLength();u++) {
                for (int w=-INDOOR.halfDeckWidth();w<=INDOOR.halfDeckWidth();w++) {
                    net.minecraft.util.math.BlockPos p = io.github.hiroaaaa.ballsports.sport.volleyball.VolleyCourt.tile(origin,x,u,w);
                    assertEquals(x ? -u : w,p.getX()-origin.getX());
                    assertEquals(x ? w : u,p.getZ()-origin.getZ());
                    assertTrue(tiles.add(p));
                    if (INDOOR.panel(u,w)==6) anchors++;
                }
            }
            assertEquals(1,anchors);
            assertEquals(27*15,tiles.size());
        }
        assertEquals(1,INDOOR.panel(3,0));
        assertEquals(1,INDOOR.panel(-3,0));
        assertEquals(7,INDOOR.panel(12,0));
        assertEquals(12,INDOOR.panel(-10,-4));
        assertEquals(15,INDOOR.panel(10,4));
    }

    @Test void onlySupportedFormats() {
        assertEquals(11,INDOOR.nextTarget(25));
        assertEquals(15,INDOOR.nextTarget(11));
        assertEquals(25,INDOOR.nextTarget(15));
        assertEquals(25,INDOOR.target(21,3,0,0));
        assertEquals(21,BEACH.target(21,3,0,0));
    }

    @Test void indoor() {
        assertEquals(18,INDOOR.length);
        assertEquals(9,INDOOR.width);
        assertEquals(3,INDOOR.attackLine);
        assertEquals(25,INDOOR.points);
        assertEquals(1.4,INDOOR.bottom);
        assertEquals(2.4,INDOOR.top);
        assertEquals(0,INDOOR.windAccel);
        assertEquals(3,INDOOR.maxTeamSize);
    }

    @Test void futureCourt() {
        assertEquals(16,BEACH.length);
        assertEquals(8,BEACH.width);
        assertEquals(0,BEACH.attackLine);
        assertEquals(21,BEACH.points);
        assertEquals(15,BEACH.decidingPoints);
        assertNotEquals(INDOOR.top,BEACH.top);
        assertNotEquals(INDOOR.skin,BEACH.skin);
        assertNotEquals(INDOOR.floor,BEACH.floor);
        assertNotEquals(0,BEACH.windAccel);
    }
}
