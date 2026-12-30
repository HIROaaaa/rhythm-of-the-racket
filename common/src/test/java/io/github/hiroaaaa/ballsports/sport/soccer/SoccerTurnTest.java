package io.github.hiroaaaa.ballsports.sport.soccer;

import io.github.hiroaaaa.ballsports.sport.soccer.core.*;
import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class SoccerTurnTest {
    @Test void normalizedConeAndRelease() {
        for (double r : new double[]{.01, .9, 1.15, 1.35, 1.36, 1.48}) {
            assertTrue(SoccerPossessionState.inFront(r*.26,r*.965,10,0));
            assertFalse(SoccerPossessionState.inFront(r*.25,r*.968,10,0));
            UUID id = UUID.randomUUID();
            SoccerPossessionState p = new SoccerPossessionState();
            SoccerPhysics.BallState b = new SoccerPhysics.BallState();
            assertTrue(p.trapBall(id,false,20,b,0));
            b.u = -r;
            b.vu = -2;
            for (int i=1; i<=8; i++) {
                assertFalse(p.allowMaidTouch(b.u,0,1,0,i));
                assertEquals(-2,b.vu);
            }
            assertEquals(r<=1.35,p.carrierId()!=null);
            if (r>1.35) {
                assertFalse(p.canAcquire(id,2));
                assertTrue(p.canAcquire(UUID.randomUUID(),2));
                assertTrue(p.canAcquire(id,9));
            }
        }
        assertTrue(SoccerPossessionState.inFront(0,0,0,0));
    }

    @Test void manualTurnRetainsCutback() {
        SoccerPossessionState p = new SoccerPossessionState();
        SoccerPhysics.BallState b = new SoccerPhysics.BallState();
        p.trapBall(UUID.randomUUID(),true,20,b,0);
        b.u = -1.46;
        b.vu = -3;
        assertEquals(SoccerPossessionState.TouchResult.CUTBACK,p.applyDribbleTouch(b,.19,0,0,3,0,1,0,false,false,12));
    }
}
