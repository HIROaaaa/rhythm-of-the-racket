package io.github.hiroaaaa.ballsports.sport.soccer;

import io.github.hiroaaaa.ballsports.sport.soccer.core.*;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerGoalPredictor.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SoccerCloseupSafetyTest {
    private final SoccerFieldSpec field = SoccerFieldSpec.localDefault();
    private final SoccerGoalPredictor.Scratch preview = new SoccerGoalPredictor.Scratch();
    private final SoccerPhysics.Scratch physics = new SoccerPhysics.Scratch();
    private final List<SoccerPhysics.Event> events = new ArrayList<>();

    @Test void ricochetAndCrowdedCorridor() {
        SoccerPhysics.BallState b = new SoccerPhysics.BallState();
        b.setPosition(14,.5,2.05);
        b.setVelocity(24,2.4,1.48);
        PredictionResult p = SoccerGoalPredictor.predict(b,field,-1,Collections.emptyList());
        assertTrue(p.willScore && p.postDeflected && !p.eligibleForCloseup);
        b.setPosition(14,.6,0);
        b.setVelocity(30,3,0);
        assertTrue(SoccerGoalPredictor.predict(b,field,-1,Collections.emptyList()).eligibleForCloseup);
        assertFalse(SoccerGoalPredictor.predict(b,field,-1,Collections.singletonList(
                DefenderSnapshot.maidOutfield(17,0,.5,0,0,1,0,6.8,2))).eligibleForCloseup);
        b.setPosition(14,.6,2.4);
        assertFalse(SoccerGoalPredictor.predict(b,field,-1,Collections.emptyList()).eligibleForCloseup);
        b.setPosition(14,.35,0);
        b.vy=-3;
        p=SoccerGoalPredictor.predict(b,field,-1,Collections.emptyList());
        assertTrue(p.willScore && p.groundBounced && !p.eligibleForCloseup);
        assertEquals(24,SoccerCloseupTrack.duration(2,45,1));
        assertEquals(40,SoccerCloseupTrack.duration(25,25,25));
        assertTrue(SoccerCloseupTrack.duration(25,15,43)>43);
    }

    private static class Outcome {
        boolean show, cancelled, saved, deflected;
        int goal;
        UUID owner;
        double[] state;
    }

    private Outcome play(SoccerPhysics.BallState b, DefenderSnapshot actor, int mode, boolean interfere) {
        Outcome o = new Outcome();
        SoccerCloseupTrack track = null;
        if (mode!=0) {
            PredictionResult p=SoccerGoalPredictor.predict(b,field,-1,Collections.singletonList(actor),preview);
            if (p.eligibleForCloseup) {
                o.show=true;
                track=new SoccerCloseupTrack(field,p,preview);
                if (mode==2) assertTrue(track.coreTicks>track.goalTick);
            }
        }
        SoccerPossessionState possession=new SoccerPossessionState();
        MaidKeeper keeper=null;
        if (actor.isGk && !actor.isPlayer) {
            keeper=new MaidKeeper();
            keeper.start(actor,1,field);
        }
        double u=actor.u,w=actor.w;
        for (int t=0;t<70;t++) {
            // A late external impulse (e.g. another mod) was not observable at kick time.
            if (interfere && t==1) b.vw+=18;
            if (keeper==null) {
                double distance=Math.hypot(u-b.u,w-b.w);
                if (actor.isGk && distance<=2.25 && b.y<=2.35) {
                    o.saved=true;
                    b.setVelocity(-8,3,6);
                    o.deflected=true;
                } else if (possession.tryAcquire(new UUID(0,1),0,0,true,false,actor.isPlayer,distance,b.y,b,t)) {
                    o.owner=possession.carrierId();
                }
                if (o.saved || o.owner!=null) {
                    o.cancelled=o.show;
                    break;
                }
                double step=Math.min(1,actor.maxSpeedMs*.05/Math.max(.01,distance));
                u+=(b.u-u)*step;
                w+=(b.w-w)*step;
            }
            SoccerPhysics.stepTickScaled(b,field,true,true,1,events,physics,keeper);
            if (keeper!=null && keeper.saved()) {
                o.saved=true;
                o.deflected=!SoccerGoalPredictor.canHold(Math.hypot(b.u-u,b.w-keeper.positionW()),b.y,b.speed());
                if (!o.deflected) o.owner=new UUID(0,2);
            }
            for (SoccerPhysics.Event e:events) if (e.kind==SoccerPhysics.EventKind.POST_HIT) o.deflected=true;
            if (track!=null && (o.saved || o.deflected || !track.matches(b))) o.cancelled=true;
            if (b.scoringTeam!=0 || o.saved || b.u>field.halfLength+.3) break;
        }
        o.goal=b.scoringTeam;
        o.state=new double[]{b.u,b.y,b.w,b.vu,b.vy,b.vw};
        return o;
    }

    @Test void sameInputsWithIndependentViewers() {
        Random rng=new Random(66120);
        Random reflex=new Random(130);
        int total=6000,goals=0,eligible=0,shown=0,correct=0,cancel=0;
        int[] saves=new int[4],owned=new int[4];
        for(int i=0;i<total;i++) {
            double d=2+23*rng.nextDouble(), speed=17+25*rng.nextDouble();
            double startW=10*rng.nextDouble()-5;
            SoccerPhysics.BallState b=new SoccerPhysics.BallState();
            b.setPosition(field.halfLength-d,.19+rng.nextDouble(),startW);
            b.setVelocity(speed,9*rng.nextDouble()-1,(7*rng.nextDouble()-3.5-startW)*speed/d);
            b.wy=40*rng.nextDouble()-20;
            b.clampKickSpeedAndSpin();
            double w=18*rng.nextDouble()-9, u=field.halfLength-d*rng.nextDouble();
            int role=i%4;
            DefenderSnapshot actor=role==0 ? DefenderSnapshot.playerOutfield(u,0,w,0,0,-1,0)
                    : role==1 ? DefenderSnapshot.maidGk(field.halfLength-1,0,w*.65,0,0,-1,0,4,0,0,reflex.nextDouble())
                    : role==2 ? DefenderSnapshot.maidOutfield(u,0,w,0,0,1,0,7.85,4)
                    : DefenderSnapshot.playerGk(field.halfLength-1,0,w,0,0,-1,0);
            boolean inject=i%101==0;
            Outcome baseline=play(b.copy(),actor,0,inject);
            Outcome slow=play(b.copy(),actor,2,inject);
            for (Outcome view:new Outcome[]{play(b.copy(),actor,1,inject),slow}) {
                assertEquals(baseline.goal,view.goal);
                assertEquals(baseline.saved,view.saved);
                assertEquals(baseline.deflected,view.deflected);
                assertEquals(baseline.owner,view.owner);
                assertArrayEquals(baseline.state,view.state);
            }
            if (slow.saved) saves[role]++;
            if (slow.owner!=null) owned[role]++;
            if (slow.goal==-1) {
                goals++;
                if (slow.show) eligible++;
            }
            if (slow.show) shown++;
            if (slow.cancelled) cancel++;
            if (slow.goal==-1 && slow.show && !slow.cancelled) correct++;
        }
        double precision=100.*correct/shown,coverage=100.*correct/goals;
        System.out.printf(Locale.ROOT,"CLOSEUP %d %d %d %d %d %d %d %d %.2f %.2f saves=%s owned=%s%n",
                total,goals,eligible,shown,correct,shown-correct,cancel,goals-correct,precision,coverage,
                Arrays.toString(saves),Arrays.toString(owned));
        assertTrue(saves[1]>0 && saves[3]>0 && owned[0]>0 && owned[2]>0);
        assertTrue(cancel>0 && precision>=98 && coverage>=20);
    }
}
