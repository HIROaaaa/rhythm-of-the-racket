package io.github.hiroaaaa.ballsports.sport.volleyball;

import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;
import io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyMotion;
import net.minecraft.util.math.Vec3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class VolleyballDecisionTest {
    @Test void lineReadingUsesLandingAndNeverAbandonsATeammatesPass() {
        for (boolean alongX : new boolean[]{true,false}) {
            VolleyCourt c = new VolleyCourt(new Vec3d(-14.5,64,8.5),alongX);
            VolleyMotion path = new VolleyMotion();
            path.project(c.at(7.8,2,0),c.at(1,-.5,0).subtract(c.center),c.center.y,0);
            assertTrue(c.rule.inside(c.u(path.reception),c.w(path.reception)));
            assertFalse(c.rule.inside(c.u(path.landing),c.w(path.landing)));
            assertTrue(VolleyballAI.shouldLeave(c,path,MaidPingPongDifficulty.GODLIKE,true));
            assertFalse(VolleyballAI.shouldLeave(c,path,MaidPingPongDifficulty.EASY,true));
            assertFalse(VolleyballAI.shouldLeave(c,path,MaidPingPongDifficulty.GODLIKE,false));
            path.project(c.at(7.8,2,0),c.at(.3,-.5,0).subtract(c.center),c.center.y,0);
            assertFalse(VolleyballAI.shouldLeave(c,path,MaidPingPongDifficulty.GODLIKE,true));
        }
    }
}
