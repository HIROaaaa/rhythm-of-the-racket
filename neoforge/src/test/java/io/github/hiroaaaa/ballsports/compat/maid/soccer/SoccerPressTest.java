package io.github.hiroaaaa.ballsports.compat.maid.soccer;

import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.*;
import io.github.hiroaaaa.ballsports.sport.soccer.core.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SoccerPressTest {
    private final SoccerFieldSpec field = SoccerFieldSpec.localDefault();
    private final UUID human = new UUID(1,1), maid = new UUID(2,2);

    @Test void recoveryRunMeetsASprinterFromTheGoalSideOnEitherHalf() {
        for (int team : new int[]{-1,1}) {
            AgentSnapshot runner = new AgentSnapshot(human,-team,Role.FW,0,0,team*9,2,true);
            AgentSnapshot behind = new AgentSnapshot(maid,team,Role.FW,-team*2,1,0,0,false);
            AgentSnapshot ahead = new AgentSnapshot(new UUID(3,3),team,Role.DF,team*12,0,0,0,false);
            BallSnapshot ball = new BallSnapshot(team,.19,0,0,0,0,human,-team);
            assertTrue(SoccerRoleExecutor.drivingAtGoal(runner,4));
            assertFalse(SoccerRoleExecutor.drivingAtGoal(runner,1));
            SoccerTacticalController tactics = new SoccerTacticalController();
            tactics.updateIfDue(10,true,field,ball,Arrays.asList(runner,behind,ahead),4);
            assertTrue(tactics.orderFor(ahead.id).secondDefenderLaneCut);
            ExecutionOrder press = SoccerRoleExecutor.interceptRun(behind,runner,ball,field,4,false,12);
            ExecutionOrder block = SoccerRoleExecutor.interceptRun(ahead,runner,ball,field,4,true,12);
            assertTrue(press.maxSpeedMs > Math.hypot(runner.vu,runner.vw));
            assertTrue(block.moveU*team > 7 && block.moveW > 1);
            assertFalse(press.attemptSteal || block.attemptSteal);
        }
    }

    @Test void stationaryCarrierCannotStrandThePresserAtANavigationEndpoint() {
        for (int team : new int[]{1,-1}) for (Role role : new Role[]{Role.DF,Role.FW}) {
            AgentSnapshot carrier = new AgentSnapshot(human,-team,Role.FW,-team*.88,0,0,0,true);
            BallSnapshot ball = new BallSnapshot(0,.19,0,0,0,0,human,-team);
            for (double distance : new double[]{3.15,3.33,3.72,6}) {
                AgentSnapshot defender = new AgentSnapshot(maid,team,role,team*distance,0,0,0,false);
                List<AgentSnapshot> roster = Arrays.asList(carrier,defender);
                SoccerTacticalController tc = new SoccerTacticalController();
                tc.updateIfDue(30,true,field,ball,roster,4);
                ExecutionOrder order = SoccerRoleExecutor.decide(defender,tc.orderFor(maid),field,ball,
                        roster,null,null,4,1,0,false,true);
                assertFalse(order.attemptSteal);
                assertTrue(Math.hypot(order.moveU,order.moveW)<1.25, "Press through the last navigation node");
            }
        }
    }

    @Test void legalStandingChallengeActuallyTransfersPossession() {
        SoccerPossessionState pos = new SoccerPossessionState();
        SoccerPhysics.BallState b = new SoccerPhysics.BallState();
        b.setPosition(0,.19,0);
        assertTrue(pos.tryAcquire(human,0,0,false,false,true,18,.88,.19,b,0));
        assertFalse(pos.tryAcquire(maid,0,0,false,false,false,18,1,.19,b,17));
        assertTrue(SoccerRoleExecutor.facingTackle(-1.4,0,-1,0));
        assertTrue(pos.tryAcquire(maid,0,0,false,false,false,18,1.4,.19,b,18));
        assertEquals(maid,pos.carrierId());
        assertFalse(pos.tryAcquire(human,0,0,false,false,true,18,.9,.19,b,19));
    }

    @Test void turnoverInterruptsAnObsoleteReceiverRunImmediately() {
        SoccerTacticalController tc = new SoccerTacticalController();
        List<AgentSnapshot> roster = Arrays.asList(new AgentSnapshot(maid,1,Role.FW,3,0,0,0,false),
                new AgentSnapshot(human,-1,Role.FW,0,0,0,0,true));
        tc.registerPendingPass(new UUID(3,3),maid,1,-6,5,1,40);
        tc.updateIfDue(1,true,field,new BallSnapshot(0,.19,0,8,0,0,null,0),roster,4);
        tc.onPossessionChanged(human,-1,2);
        tc.updateIfDue(2,false,field,new BallSnapshot(0,.19,0,0,0,0,human,-1),roster,4);
        assertEquals(maid,tc.primaryPresser(1));
        assertFalse(tc.orderFor(maid).isPendingPassReceiver);
    }

    @Test void eliteCarrierProtectsAgainstSideAndRearPressure() {
        AgentSnapshot self = new AgentSnapshot(maid,-1,Role.FW,-8,0,5,0,false);
        BallSnapshot b = new BallSnapshot(-7.3,.19,0,4,0,0,maid,-1);
        for(double x:new double[]{-8,-9}) {
            AgentSnapshot marker = new AgentSnapshot(human,1,Role.FW,x,1.4,0,0,true);
            ExecutionOrder e = SoccerRoleExecutor.decide(self,null,field,b,Arrays.asList(self,marker),
                    null,null,4,1,10,false,true);
            assertTrue(e.shield);
            assertTrue(e.moveW<0);
        }
    }

    @Test void blindOrDistantLungeCannotStripAMaid() {
        for(double[] challenge : new double[][]{{1,1},{2,-1}}) {
            SoccerPossessionState pos = new SoccerPossessionState();
            SoccerPhysics.BallState b = new SoccerPhysics.BallState();
            b.setPosition(0,.19,0);
            assertTrue(pos.tryAcquire(maid,0,0,false,false,false,18,.8,.19,b,0));
            pos.tryPlayerTackle(human,challenge[0],0,0,0,challenge[1],0,.19,false,b,40);
            assertEquals(maid,pos.carrierId());
            assertEquals(SoccerPossessionState.TackleOutcome.CLEAN_STEAL,
                    pos.tryPlayerTackle(human,1,0,0,0,-1,0,.19,false,b,41));
        }
    }

    @Test void receiverMeetsRollingBallBeforeTheMarkedPassTarget() {
        AgentSnapshot runner = new AgentSnapshot(maid,1,Role.FW,-8,0,0,0,false);
        List<AgentSnapshot> roster = Collections.singletonList(runner);
        SoccerTacticalController tc = new SoccerTacticalController();
        tc.registerPendingPass(new UUID(3,3),maid,1,-8,0,1,40);
        BallSnapshot b = new BallSnapshot(0,.19,0,-9,0,0,null,0);
        tc.updateIfDue(1,true,field,b,roster,4);
        ExecutionOrder e = SoccerRoleExecutor.decide(runner,tc.orderFor(maid),field,b,roster,
                null,null,4,1,0,false,true);
        assertTrue(e.moveU > -7 && e.moveU < 0);
        assertFalse(e.attemptSteal);
    }

    @Test void firstSidestepAfterWinningTheBallDoesNotReverseAsFeetCrossTheBall() {
        AgentSnapshot marker = new AgentSnapshot(human,-1,Role.FW,-.88,.05,0,0,true);
        BallSnapshot b = new BallSnapshot(0,.19,.05,0,0,0,maid,1);
        double lastSide = 0;
        for(double w : new double[]{.12,-.15,.12}) {
            AgentSnapshot self = new AgentSnapshot(maid,1,Role.FW,.61,w,0,0,false);
            ExecutionOrder e = SoccerRoleExecutor.decide(self,null,field,b,Arrays.asList(self,marker),
                    null,null,4,1,5,false,true);
            assertTrue(e.shield);
            if(lastSide!=0) assertEquals(lastSide,Math.signum(e.aimW));
            lastSide = Math.signum(e.aimW);
        }
    }
}
