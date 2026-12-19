package io.github.hiroaaaa.ballsports.sport.volleyball.core;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyballMatchLogic.*;
import static io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyballMatchLogic.Shot.*;

class VolleyControlsTest {
    private final UUID player = UUID.randomUUID(), maid = UUID.randomUUID();

    @Test void explicitSpikeOverridesTossAndBlockAfterProtection() {
        for (int t=0;t<5;t++) assertFalse(ready(true,t));
        assertTrue(ready(true,5));
        assertTrue(ready(false,4));
        assertEquals(SERVE,playerShot(false,true,false,true));
        assertEquals(BUMP,playerShot(false,false,false,false));
        assertEquals(SET,playerShot(false,false,false,true));
        assertEquals(BLOCK,playerShot(false,false,true,true));
        assertEquals(SPIKE,playerShot(true,true,false,false));
        assertEquals(SPIKE,playerShot(true,false,true,true));
        for (boolean high : new boolean[]{true,false}) {
            assertTrue(speed(true,high,0)>speed(false,high,1));
            assertTrue(lift(true,high,1)<0 && lift(false,high,1)>0);
        }
    }

    @Test void assistedSpikeClearsTapeAndLandsInside() {
        for (double[] input : new double[][]{{2,4.5,4},{8,7.56,3.8},{5,7.56,2}}) {
            double depth = input[0], y = input[2], x = -depth;
            Flight f = attack(depth+input[1],.13-y,depth/(depth+input[1]),2.54-y,speed(true,y>2.4,1));
            if (depth==2) assertTrue(f.lift<-.4);
            assertTrue(f.lift<lift(false,false,1));
            double vx = f.speed, vy = f.lift;
            for (int i=0;i<40 && y>.131;i++) {
                if (x<0 && x+vx>=0) assertTrue(y-vy*x/vx>2.4);
                x+=vx;
                y+=vy;
                vx*=DRAG;
                vy=vy*DRAG-GRAVITY;
            }
            assertEquals(input[1],x,.001);
            assertEquals(.13,y,.001);
        }
    }

    @Test void onlyGroundedSideJumpStartsDive() {
        assertEquals(1,dive(true,true,true,0,true,true,false));
        assertEquals(-1,dive(true,true,true,0,true,false,true));
        assertEquals(0,dive(true,true,true,0,true,false,false));
        assertEquals(0,dive(true,true,true,0,true,true,true));
        assertEquals(0,dive(false,true,true,0,true,true,false));
        assertEquals(0,dive(true,false,true,0,true,true,false));
        assertEquals(0,dive(true,true,false,0,true,true,false));
        assertEquals(0,dive(true,true,true,0,false,true,false));
        for (int t=1;t<=DIVE+RECOVERY;t++) assertEquals(0,dive(true,true,true,t,true,true,false));
    }

    @Test void diveIsOneTeamTouchAndCannotBypassFaults() {
        VolleyballMatchLogic r = new VolleyballMatchLogic();
        assertNull(r.contact(player,1,DIVE_LEFT));
        assertEquals(1,r.touches);
        assertEquals("double",r.contact(player,1,DIVE_RIGHT));
        assertNull(r.contact(maid,1,BUMP));
        assertNull(r.contact(player,1,SET));
        assertEquals("four",r.contact(maid,1,DIVE_RIGHT));
    }

    @Test void practiceRequiresStockAndReturnsOnce() {
        assertFalse(VolleyPracticeRules.canToss(false,false,0,false));
        assertFalse(VolleyPracticeRules.canToss(false,false,1,true));
        assertFalse(VolleyPracticeRules.canToss(false,true,1,false));
        assertFalse(VolleyPracticeRules.canToss(true,false,1,false));
        assertFalse(VolleyPracticeRules.retain(true,true,true,0));
        assertTrue(VolleyPracticeRules.canToss(false,false,1,false));
        VolleyballState ball = new VolleyballState();
        assertEquals(maid,ball.finish(maid,null));
        assertNull(ball.finish(maid,null));
    }

    @Test void onlyDesignatedServerMayOpenAnIdleRally() {
        assertFalse(canServe(maid,player,true,false,0));
        assertTrue(canServe(player,player,true,false,0));
        assertFalse(canServe(maid,maid,true,true,0));
        assertFalse(canServe(maid,maid,false,false,0));
        assertFalse(canServe(maid,maid,true,false,1));
        assertTrue(canServe(maid,maid,true,false,0));
    }

    @Test void sideOutRotatesOnlyReceivingTeamAndOpeningAlternates() {
        int[] slots = {0,0};
        int team = openingTeam(0,0);
        int[] winners = {0,1,1,0,1,0};
        int[] expected = {0,1,1,1,0,0};
        for (int i=0;i<winners.length;i++) {
            int winner = winners[i];
            slots[winner] = rotate(slots[winner],2,winner!=team);
            assertEquals(expected[i],slots[winner]);
            team = winner;
        }
        assertEquals(0,rotate(0,1,true));
        assertEquals(1,openingTeam(0,1));
        assertEquals(0,openingTeam(0,2));
    }

    @Test void hudReservesBannerCrosshairAndVanillaRows() {
        for (int[] screen : new int[][]{{1280,960},{1920,1080},{2560,1440},{3840,2160}})
            for (int scale=1;scale<=4;scale++) for (boolean match : new boolean[]{false,true}) {
                int width=screen[0]/scale, height=screen[1]/scale;
                VolleyLayout ui = new VolleyLayout(width,height,match);
                assertEquals(0,ui.power.overlap(ui.stamina));
                assertTrue(ui.power.top>32);
                assertTrue(ui.stamina.bottom<height/2-8);
                assertTrue(ui.stamina.bottom<height-80);
            }
    }
}
