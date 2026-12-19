package io.github.hiroaaaa.ballsports.sport.volleyball.core;

import java.util.UUID;
import static io.github.hiroaaaa.ballsports.core.match.volleyball.VolleyballRuleConfig.INDOOR;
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
    }

    @Test void spikesScaleByTierAndAlwaysDescend() {
        for (double h : new double[]{-1,0,2}) for (double pitch : new double[]{-90,0,60,90}) {
            double previous = 0;
            for (int tier=1;tier<=9;tier++) {
                Flight f = spike(tier/9.0,pitch,h);
                double total = Math.hypot(f.speed,f.lift);
                assertTrue(f.lift<0 && total>previous);
                assertEquals(.52+.215*(tier-1),total,1e-8);
                previous = total;
            }
        }
        assertFalse(maidSpike(false,2));
        assertFalse(maidSpike(true,.2));
        assertTrue(maidSpike(true,.21));
    }

    @Test void fullSpeedSweepHitsMeshOrLandsAcrossNet() {
        for (boolean alongX : new boolean[]{true,false}) for (double start : new double[]{2,2.4,4.4}) {
            double x=-1.7, y=start;
            Flight f=spike(1,60,y-2.4);
            double vx=f.speed, vy=f.lift;
            boolean mesh=false, over=false;
            for (int tick=0;tick<30 && y>.13 && !mesh;tick++) {
                int n=substeps(Math.hypot(vx,vy));
                assertTrue(Math.hypot(vx,vy)/n<=.12);
                for (int i=0;i<n && y>.13 && !mesh;i++) {
                    double q=x+vx/n, h=y+vy/n;
                    switch (INDOOR.sweep(alongX,0,alongX?x:0,y,alongX?0:x,alongX?q:0,h,alongX?0:q)) {
                        case MESH: mesh=true; break;
                        case OVER: over=true; break;
                        case UNDER: fail("under mesh"); break;
                        default: break;
                    }
                    x=q;
                    y=h;
                }
                vx*=DRAG;
                vy=vy*DRAG-GRAVITY;
            }
            assertEquals(start<=2.4,mesh);
            assertEquals(start>2.4,over);
            if (over) assertTrue(y<=.13 && y>0 && x>0 && x<9);
        }
    }

    @Test void onlyIncomingAirborneBlocksCanReachAcross() {
        for (Shot shot : new Shot[]{SET,BUMP,SPIKE,DIVE_LEFT,DIVE_RIGHT}) {
            assertFalse(legalContact(shot,.6,-.01,true));
            assertFalse(legalContact(shot,-.1,.2,true));
            assertTrue(legalContact(shot,.6,.01,false));
        }
        assertTrue(legalContact(BLOCK,.6,-.35,canBlock(SPIKE,true,true,.6,-.35,-.15,1,-.2)));
        assertFalse(canBlock(SET,true,true,.6,-.1,.3,.1,.2));
        assertFalse(canBlock(SPIKE,true,false,.6,-.1,.3,1,-.1));
        assertFalse(canBlock(SPIKE,true,true,.6,-.36,.3,1,-.1));
        assertFalse(canBlock(SPIKE,true,true,.6,-.1,.3,-1,-.1));
        assertFalse(canBlock(SPIKE,true,true,1.11,-.1,.3,1,-.1));
        assertFalse(canBlock(SPIKE,true,true,.6,-.1,-.16,1,-.1));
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
