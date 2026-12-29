package io.github.hiroaaaa.ballsports.sport.volleyball.core;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import java.util.UUID;
import io.github.hiroaaaa.ballsports.core.match.volleyball.*;
import io.github.hiroaaaa.ballsports.core.match.NetPlane.Result;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;
import io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyballMatchLogic.Shot;
import static io.github.hiroaaaa.ballsports.core.match.volleyball.VolleyballRuleConfig.*;

class VolleyballMatchLogicTest {

    private final UUID a = UUID.randomUUID(), b = UUID.randomUUID();

    @Test void deuceAndDeciders() {
        for (int target : new int[]{11,15,25}) for (int best : new int[]{3,5}) {
            assertEquals(target,INDOOR.target(target,best,0,0));
            assertFalse(VolleyballMatchLogic.won(target,target-1,target));
            assertTrue(VolleyballMatchLogic.won(target+1,target-1,target));
            assertFalse(VolleyballMatchLogic.won(31,30,target));
            assertEquals(15,INDOOR.target(target,best,best/2,best/2));
        }
    }

    @Test void rotateOnlyOnSideOut() {
        assertEquals(0,VolleyballMatchLogic.rotate(0,2,false));
        assertEquals(1,VolleyballMatchLogic.rotate(0,2,true));
        assertEquals(0,VolleyballMatchLogic.rotate(1,2,true));
        assertEquals(2,VolleyballMatchLogic.rotate(1,3,true));
    }

    @Test void doubleAndBlock() {
        VolleyballMatchLogic r = new VolleyballMatchLogic();
        assertNull(r.contact(a,1,Shot.SERVE));
        assertTrue(r.isServeFlight());
        assertNull(r.contact(b,-1,Shot.BLOCK));
        assertFalse(r.isServeFlight());
        assertEquals(0,r.touches);
        assertNull(r.contact(b,-1,Shot.BUMP));
        assertEquals("double",r.contact(b,-1,Shot.SET));
    }

    @Test void blockedBallAllowsSamePlayerAndThreeMoreContacts() {
        VolleyballMatchLogic r = new VolleyballMatchLogic();
        assertNull(r.contact(a,1,Shot.BLOCK));
        assertNull(r.contact(a,1,Shot.BUMP));
        assertNull(r.contact(b,1,Shot.SET));
        assertNull(r.contact(a,1,Shot.SPIKE));
        assertEquals(3,r.touches);
        assertNull(r.contact(b,-1,Shot.BUMP));
        assertEquals(1,r.touches);
    }

    @Test void fourth() {
        VolleyballMatchLogic r = new VolleyballMatchLogic();
        assertNull(r.contact(a,1,Shot.BUMP));
        assertNull(r.contact(b,1,Shot.SET));
        assertNull(r.contact(a,1,Shot.SPIKE));
        assertEquals("four",r.contact(b,1,Shot.BUMP));
    }

    @Test void linesAndOut() {
        assertTrue(INDOOR.inside(9,4.5));
        assertFalse(INDOOR.inside(-9.001,0));
        assertEquals(-1,VolleyballMatchLogic.landing(1,true,false,-1));
        assertEquals(-1,VolleyballMatchLogic.landing(1,false,true,-1));
    }
}
