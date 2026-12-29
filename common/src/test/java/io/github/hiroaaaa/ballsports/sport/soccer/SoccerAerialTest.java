package io.github.hiroaaaa.ballsports.sport.soccer;

import io.github.hiroaaaa.ballsports.sport.soccer.core.*;
import io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerAnimationState;
import static io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerAerial.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SoccerAerialTest {
    @Test void matchEffortTracksMovementAndRequiresRecovery() {
        SoccerStamina runner = new SoccerStamina();
        SoccerStamina carrier = new SoccerStamina();
        for (int i = 0; i <= 180; i++) {
            runner.tick(i * .4, 0, true, true, false);
            carrier.tick(i * .4, 0, true, true, true);
        }
        assertTrue(carrier.tired());
        assertFalse(runner.tired());
        for (int i = 0; i < 45; i++) carrier.tick(72, 0, true, true, true);
        assertTrue(carrier.tired());
        for (int i = 0; i < 70; i++) carrier.tick(72, 0, true, true, true);
        assertFalse(carrier.tired());
        assertTrue(carrier.percent() > 28);
        int before = carrier.percent();
        carrier.spend(6);
        assertEquals(before - 6, carrier.percent());
        carrier.tick(0, 0, false, true, true);
        assertTrue(carrier.percent() >= before - 6);
    }

    @Test void bodyScreenProtectsTheFarFootButNotAnOverrunBall() {
        assertTrue(SoccerPossessionState.maidCoversBall(-.7, 0, .5, 0, false, 0));
        assertTrue(SoccerPossessionState.maidCoversBall(1.25, 0, .55, 0, true, 4));
        assertFalse(SoccerPossessionState.maidCoversBall(1.25, 0, .55, 0, true, 0));
        assertFalse(SoccerPossessionState.maidCoversBall(.55, .23, .55, 0, true, 4));
        assertFalse(SoccerPossessionState.maidCoversBall(2, 0, 1.3, 0, true, 4));
    }

    @Test void heightAndReachSelectDistinctMaidContacts() {
        assertEquals(Reception.HEAD, reception(1.6, .6, -4, true));
        assertEquals(Reception.CHEST, reception(1.2, .5, -4, true));
        assertEquals(Reception.THIGH, reception(.78, .5, -4, true));
        assertEquals(Reception.NONE, reception(1.5, .95, -4, true));
        assertEquals(Reception.NONE, reception(1.5, .3, 4, true));
        assertEquals(Reception.NONE, reception(1.5, .3, -4, false));
        SoccerAnimationState.Tracker t = new SoccerAnimationState.Tracker();
        SoccerAnimationState.Pose p = new SoccerAnimationState.Pose();
        for (SoccerAnimationState.Action a : new SoccerAnimationState.Action[]{
                SoccerAnimationState.Action.CHEST_TRAP, SoccerAnimationState.Action.THIGH_TRAP}) {
            t.trigger(1, a, 1, 1, 0);
            assertTrue(t.sample(1, 3, p));
            assertTrue(p.hasHeadOverride && p.bodyPitch < 0);
            assertEquals(a == SoccerAnimationState.Action.THIGH_TRAP, p.rightLegPitch < -.7);
            assertFalse(t.sample(1, 12, p));
        }
    }

    @Test void heightsAndAirborneVelocity() {
        assertEquals(Strike.HEADER,classify(1.7,1.45,1,true,false,true,.8F));
        assertEquals(Strike.VOLLEY,classify(.55,.55,1,true,true,false,1));
        assertEquals(Strike.VOLLEY,classify(1.14,1.14,1,true,true,false,1));
        assertEquals(Strike.FLYING_KICK,classify(1.15,1.15,1,true,true,false,.8F));
        assertEquals(Strike.FLYING_KICK,classify(.95,.35,1,true,false,false,.3F));
        assertEquals(Strike.MISS,classify(2.36,1.42,1,true,false,false,1));
        assertEquals(Strike.MISS,classify(1.8,1.8,1,false,true,false,1));
        assertEquals(-.19,jumpVelocity(false,-.19));
        assertEquals(.46,jumpVelocity(true,0));
    }

    @Test void predictThenRequireActualContact() {
        SoccerPhysics.BallState b=new SoccerPhysics.BallState();
        b.setPosition(-2,2.3,0);
        b.setVelocity(8,-1,0);
        SoccerFieldSpec field=SoccerFieldSpec.localDefault();
        int eta=arrival(b,field,0,0);
        assertTrue(eta>=2);
        assertEquals(-2,b.u);
        assertEquals(Phase.TAKEOFF,phase(0,true,false));
        assertEquals(Phase.AIRBORNE,phase(1,false,false));
        assertEquals(Phase.RECOVERY,phase(eta,true,false));
        assertEquals(Phase.CONTACT,phase(eta,false,false));
        double feet=0,v=JUMP;
        for(int i=0;i<eta;i++) {
            SoccerPhysics.stepTick(b,field,true);
            feet+=v;
            v=(v-.08)*.98;
        }
        assertTrue(contact(b.y,b.y-feet,Math.abs(b.u),true));
        assertFalse(contact(b.y,b.y-feet,1.33,true));
        assertFalse(contact(b.y,b.y-feet,1,false));
        assertEquals(Phase.RECOVERY,phase(eta+1,false,true));
        assertEquals(Phase.RECOVERY,phase(8,false,false));
        assertEquals(-1,arrival(b,field,-6,0));
    }

    @Test void airbornePose() {
        SoccerAnimationState.Pose p = new SoccerAnimationState.Pose();
        SoccerAnimationState.evaluatePose(SoccerAnimationState.Action.FLYING_KICK,.32F,1,true,p);
        assertTrue(p.rightLegPitch < -2 && p.leftLegPitch > 1 && p.bodyRoll < -1);
        assertTrue(p.leftArmRoll < -1 && p.rightArmRoll > 1);
    }
}
