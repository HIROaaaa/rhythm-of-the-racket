package io.github.hiroaaaa.ballsports.compat.maid.soccer;

import io.github.hiroaaaa.ballsports.sport.soccer.core.*;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.*;
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
import java.util.*;

class SoccerArcTest {
    @Test void mirrorLaunchAndCompareWithZeroSpin() {
        SoccerFieldSpec f = SoccerFieldSpec.standard5v5(0,0,0,true);
        for (int sign : new int[]{1,-1}) {
            for (int i=0;i<5;i++) {
                boolean shot = i<2, punt = i==4;
                double u = sign*(shot ? f.halfLength-15 : punt ? 2-f.halfLength : -10);
                double w = i==0 ? 5 : i==2 ? 9 : 0;
                double du = sign*(shot ? 15 : i==2 ? 12 : punt ? 36 : 20);
                double dw = i==0 ? -7.5 : -w;
                AgentSnapshot self = new AgentSnapshot(new UUID(0,1),-sign,punt?Role.GK:Role.FW,u,w,0,0,false);
                AgentSnapshot g = new AgentSnapshot(new UUID(0,2),sign,Role.GK,sign*(f.halfLength-(i==1?6:1)),0,0,0,false);
                List<AgentSnapshot> players = Arrays.asList(self,g);
                ExecutionOrder ex = new ExecutionOrder(u,w,1,false,false,
                        shot?KickIntent.SHOOT:punt?KickIntent.GK_PUNT:KickIntent.PASS,du,dw,punt?.4F:.92F,-12,false,false);
                SoccerPhysics.BallState b = new SoccerPhysics.BallState();
                b.setPosition(u,punt?1:f.ballRadius,w);
                SoccerPossessionState p = new SoccerPossessionState();
                SoccerRoleExecutor.Launch k = SoccerRoleExecutor.planKick(f,self,ex,players,u,b.y,w,4,0);
                if (punt) {
                    p.enterGkHold(self.id,self.team,false,48,b,10);
                    p.executeGkPunt(self.id,ex.kickCharge,du,dw,-12,b,10,u,w);
                } else {
                    p.executeKick(self.id,k.action,k.charge,k.u,k.w,k.pitch,k.swipe,b,10);
                    assertEquals(i==0?"SHOOT":"LOB",k.action.name());
                }
                SoccerTrajectoryGuard.Scratch sc = new SoccerTrajectoryGuard.Scratch();
                SoccerRoleExecutor.computeValidatedMaidKick(f,self,ex,u,punt?1:f.ballRadius,w,4,0,sc,players);
                String raw = vector(b);
                b.setVelocity(sc.outVu,sc.outVy,sc.outVw);
                b.setSpin(sc.outWu,sc.outWy,sc.outWw);
                String validated = vector(b);
                SoccerPhysics.BallState control = b.copy();
                control.setSpin(0,0,0);
                double max=0, lateral=0, error=999;
                for(int t=0;t<80 && error==999;t++) {
                    double before=b.u, bw=b.w;
                    List<SoccerPhysics.Event> events = SoccerPhysics.stepTick(b,f,true);
                    SoccerPhysics.stepTick(control,f,false);
                    max=Math.max(max,b.y);
                    lateral=Math.max(lateral,Math.abs((control.w-b.w)*du-(control.u-b.u)*dw)/Math.hypot(du,dw));
                    if(shot && sign*(b.u-u-du)>=0) {
                        error=Math.abs(bw+(b.w-bw)*(u+du-before)/(b.u-before)-w-dw);
                        assertTrue(b.scoringTeam==self.team || SoccerGoalPredictor.predict(b,f,self.team,Collections.emptyList()).willScore);
                    }
                    for(SoccerPhysics.Event ev:events) if(ev.kind==SoccerPhysics.EventKind.GROUND_BOUNCE) {
                        assertFalse(shot);
                        error=Math.hypot(ev.u-u-du,ev.w-w-dw);
                    }
                }
                System.out.printf(Locale.ROOT,"%d %s %s %s -> %s peak %.3f curve %.3f error %.3f%n",
                        sign,ex.kickIntent,punt?"PUNT":k.action,raw,validated,max,lateral,error);
                assertTrue(max>1.6);
                if(i==0) {
                    assertTrue(sc.outWy*sign>20 && lateral>1);
                }
                assertTrue(error<(punt?6:1));
            }
        }
    }

    private static String vector(SoccerPhysics.BallState b) {
        return String.format(Locale.ROOT,"%.2f,%.2f,%.2f/%.2f,%.2f,%.2f",b.vu,b.vy,b.vw,b.wu,b.wy,b.ww);
    }
}
