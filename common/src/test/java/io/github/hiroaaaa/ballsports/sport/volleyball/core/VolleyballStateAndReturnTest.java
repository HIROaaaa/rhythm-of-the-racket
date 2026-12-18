package io.github.hiroaaaa.ballsports.sport.volleyball.core;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import java.util.UUID;
import io.github.hiroaaaa.ballsports.core.match.volleyball.*;
import io.github.hiroaaaa.ballsports.core.match.NetPlane.Result;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;
import io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyballMatchLogic.Shot;
import static io.github.hiroaaaa.ballsports.core.match.volleyball.VolleyballRuleConfig.*;

class VolleyballStateAndReturnTest {

    @Test void inputScope() {
        VolleyballState s = new VolleyballState();
        assertTrue(s.active(true,true));
        assertFalse(s.active(false,true));
        assertFalse(s.active(true,false));
        assertEquals(4,VolleyballState.tier(4,false,9,1));
        assertEquals(9,VolleyballState.tier(4,true,9,0));
        assertEquals(8,VolleyballState.tier(9,true,0,-1));
        assertEquals(5,VolleyballState.tier(4,true,0,1));
        assertEquals(1,VolleyballState.tier(1,true,0,-1));
    }

    @Test void oneReturnOnly() {
        UUID owner = UUID.randomUUID(), server = UUID.randomUUID();
        VolleyballState practice = new VolleyballState();
        assertEquals(owner,practice.finish(owner,null));
        assertFalse(practice.active(true,true));
        assertNull(practice.finish(owner,server));
        VolleyballState match = new VolleyballState();
        assertEquals(server,match.finish(owner,server));
        assertNull(match.finish(owner,null));
    }

    @Test void fullInventory() {
        assertTrue(VolleyballState.mustDrop(false,1));
        assertFalse(VolleyballState.mustDrop(true,0));
        assertFalse(VolleyballState.mustDrop(false,0));
    }
}
