package io.github.hiroaaaa.ballsports.sport.soccer;

import io.github.hiroaaaa.ballsports.sport.soccer.core.*;
import io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerAnimationState;
import static io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerAerial.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SoccerAerialTest {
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
