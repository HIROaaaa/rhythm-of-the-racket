package io.github.hiroaaaa.ballsports.sport.volleyball.core;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import java.util.UUID;
import io.github.hiroaaaa.ballsports.core.match.volleyball.*;
import io.github.hiroaaaa.ballsports.core.match.NetPlane.Result;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;
import io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyballMatchLogic.Shot;
import static io.github.hiroaaaa.ballsports.core.match.volleyball.VolleyballRuleConfig.*;

class VolleyballNetCrossingTest {

    @Test void interpolationBothAxesAndSides() {
        for (boolean x : new boolean[]{true,false}) for (int s : new int[]{-1,1}) {
            for (double y : new double[]{1.39,1.4,2,2.399,2.4,3}) {
                Result r = INDOOR.sweep(x,0,x?s*3:0,y,x?0:s*3,x?-s*12:0,y,x?0:-s*12);
                assertEquals(y<1.4 ? Result.UNDER : y<2.4 ? Result.MESH : Result.OVER,r);
                assertEquals(r==Result.OVER?s:-s,VolleyballMatchLogic.landing(s,r==Result.OVER,true,-s));
            }
            assertEquals(Result.MESH,INDOOR.sweep(x,64,x?-2:0,65,x?0:-2,x?6:0,69,x?0:6));
        }
    }

    @Test void tapeAndLateralLimit() {
        assertEquals(Result.OVER,INDOOR.sweep(true,0,-1,2.3,4,1,2.5,5));
        assertEquals(Result.NONE,INDOOR.sweep(true,0,-1,1,4.1,1,1,5));
        assertEquals(Result.NONE,INDOOR.sweep(false,0,1,1,-2,1,1,-1));
    }
}
