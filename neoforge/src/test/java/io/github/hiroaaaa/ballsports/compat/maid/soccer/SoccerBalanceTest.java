package io.github.hiroaaaa.ballsports.compat.maid.soccer;

import io.github.hiroaaaa.ballsports.sport.soccer.core.*;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.*;
import static io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerRoleExecutor.*;
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
import java.util.*;

/** Paired attacking possessions. Navigation is straight-line, with no MC pathfinding or animation. */
class SoccerBalanceTest {
    private final SoccerPhysics.Scratch scratch = new SoccerPhysics.Scratch();
    private final List<SoccerPhysics.Event> events = new ArrayList<>();
    private final SoccerTrajectoryGuard.Scratch guard = new SoccerTrajectoryGuard.Scratch();
    private final SoccerFieldSpec[] fields = {SoccerFieldSpec.localDefault(), SoccerFieldSpec.standard5v5(0,0,0,true)};

    private final Random reflex = new Random(66120);
    private SoccerGoalPredictor.MaidKeeper keeper(SoccerFieldSpec f, int tier, double u, double w) {
        SoccerGoalPredictor.MaidKeeper k = new SoccerGoalPredictor.MaidKeeper();
        k.start(SoccerGoalPredictor.DefenderSnapshot.maidGk(u,0,w,0,0,-1,0,tier,0,0,reflex.nextDouble()),1,f);
        return k;
    }

    private int result(SoccerFieldSpec f, SoccerPhysics.BallState b, SoccerGoalPredictor.MaidKeeper k) {
        for (int t=0; t<70; t++) {
            SoccerPhysics.stepTickScaled(b,f,true,true,1,events,scratch,k);
            if (k!=null && k.saved()) return 1;
            if (b.scoringTeam==-1) return 2;
            if (Math.abs(b.u)>f.halfLength+0.3 || b.vu<=0) break;
        }
        return 0;
    }

    @Test void fastLowReflexIsRolledOnceAndRespectsDifficulty() {
        SoccerFieldSpec f = fields[0];
        int[] saves = new int[5];
        for (int tier = 0; tier < 5; tier++) for (int i = 0; i < 100; i++) {
            SoccerPhysics.BallState b = new SoccerPhysics.BallState();
            b.setPosition(f.halfLength - 5,.45,.78);
            b.setVelocity(39,1,0);
            SoccerGoalPredictor.MaidKeeper k = new SoccerGoalPredictor.MaidKeeper();
            k.start(SoccerGoalPredictor.DefenderSnapshot.maidGk(f.halfLength-1,0,0,0,0,-1,0,
                    tier,0,0,(i+.5)/100),1,f);
            if (result(f,b,k)==1) saves[tier]++;
        }
        assertArrayEquals(new int[]{6,18,34,55,82},saves);
    }

    @Test void tracksRollingCornersAndCommitsBeforeContact() {
        for (SoccerFieldSpec f : fields) {
            SoccerGoalPredictor.MaidKeeper k = keeper(f,4,f.halfLength-1, -1);
            SoccerPhysics.BallState b = new SoccerPhysics.BallState();
            b.setPosition(f.halfLength-9,f.ballRadius,2.25);
            b.setVelocity(12,0,0);
            assertEquals(1,result(f,b,k));
            assertTrue(k.positionW() > 0.9);
            k = keeper(f,4,f.halfLength-1,0);
            b.setPosition(f.halfLength-13,.8,2.15);
            b.setVelocity(26,0,0);
            for (int i=0;i<9;i++) SoccerPhysics.stepTickScaled(b,f,true,true,1,events,scratch,k);
            assertTrue(k.diving());
            assertFalse(k.saved());
        }
    }

    @Test void midfieldDrivesGiveKeeperTimeToReadTheLine() {
        for (SoccerFieldSpec f : fields) {
            Random rng = new Random(3107);
            int onTarget = 0;
            int[] saves = new int[5];
            for (int i=0; i<1000; i++) {
                double start = rng.nextDouble()*10-5;
                double aim = (rng.nextDouble()*2-1)*(f.halfGoalWidth-.22);
                double speed = 36+7*rng.nextDouble();
                SoccerPhysics.BallState b = new SoccerPhysics.BallState();
                b.setPosition(0,f.ballRadius,start);
                b.setVelocity(speed,2+rng.nextDouble()*5,(aim-start)*speed/f.halfLength);
                double pos = (rng.nextDouble()*2-1)*f.halfGoalWidth*.62;
                if (result(f,b.copy(),null)!=2) continue;
                onTarget++;
                for (int tier=0;tier<5;tier++)
                    if (result(f,b.copy(),keeper(f,tier,f.halfLength-1.3,pos))==1) saves[tier]++;
            }
            System.out.printf("MID %.1f %d %s%n",f.halfGoalWidth,onTarget,Arrays.toString(saves));
            assertTrue(onTarget > 300);
            assertTrue(saves[4] >= .93*onTarget);
        }
    }

    @Test void keeperMatrix() {
        // Longitudinal distance, initial forward m/s, target fraction range, shooter width, spin Y.
        double[][] cases = {{10,32,0,.68,2,0},{19,35,.25,.88,5,0},{12,41,.65,.90,4,0},
                {16,36,.73,.90,6,26},{4,39,0,.90,3,0},{5,30,.35,.85,2,0}};
        for (SoccerFieldSpec f : fields) {
            for (int i=0;i<cases.length;i++) {
                Random rng=new Random(66120+i);
                int[] saved=new int[5];
                int onTarget=0;
                double[] c=cases[i];
                for (int j=0;j<1000;j++) {
                    double goalW=-(c[2]+rng.nextDouble()*(c[3]-c[2]))*f.halfGoalWidth;
                    double startW=rng.nextDouble()*c[4];
                    double vu=c[1]-3*rng.nextDouble();
                    double time=c[0]/vu;
                    double y=i==4?1.35:f.ballRadius;
                    double vy=(.4+1.9*rng.nextDouble()-y)/time+6*time;
                    double vw=(goalW-startW)/time+0.57*SoccerPhysics.MAGNUS_COEFF*c[5]*c[0];
                    SoccerPhysics.BallState b=new SoccerPhysics.BallState();
                    b.setPosition(f.halfLength-c[0],y,startW);
                    b.setVelocity(vu,vy,vw);
                    b.setSpin(0,c[5],0);
                    double kw=i==5?f.halfGoalWidth*1.1:(rng.nextDouble()-.5)*f.halfGoalWidth*.94+startW*.12;
                    if (result(f,b.copy(),null)!=2) continue;
                    onTarget++;
                    for (int d=0;d<5;d++) if (result(f,b.copy(),keeper(f,d,f.halfLength-1.1,kw))==1) saved[d]++;
                }
                System.out.printf("GK %.1f %d %d %s%n",f.halfGoalWidth,i,onTarget,Arrays.toString(saved));
                assertTrue(onTarget>300);
                int[] min = {80,65,35,20,15,0}, max = {95,85,60,45,40,15};
                double rate = 100.0 * saved[4] / onTarget;
                assertTrue(rate >= min[i] && rate <= max[i], "scenario "+i+" save rate "+rate);
            }
        }
    }

    static class Stats {
        int goals, passes, completed, attempts, tackles, ticks, possessions, curves, kicks, shots, flying, wins;
        String report(int games) {
            return String.format(Locale.ROOT,"%.1f %d %.1f %.2f %.1f %.2f %.1f %d",100.*wins/games,goals,
                    100.*completed/Math.max(1,passes),1.*shots/games,100.*tackles/Math.max(1,attempts),
                    .05*ticks/possessions,100.*curves/kicks,flying);
        }
    }

    @Test void pairedMatches() {
        int games=100;
        for (SoccerFieldSpec f:fields) for (int low=0;low<=4;low++) {
            int a=low==4?0:low, d=Math.min(4,low+1);
            Stats l=new Stats(), h=new Stats();
            for(int game=0;game<games;game++) {
                int before=h.goals-l.goals;
                for(int p=0;p<10;p++) {
                    long seed=33000+10*game+p;
                    attack(f,a,d,l,h,new Random(seed));
                    attack(f,d,a,h,l,new Random(seed));
                }
                if(h.goals-l.goals>before) h.wins++;
                if(h.goals-l.goals<before) l.wins++;
            }
            assertTrue(h.wins>l.wins && h.goals>l.goals);
            System.out.printf(Locale.ROOT,"AI %.1f %d-%d %.2f | %s | %s%n",f.halfGoalWidth,a,d,
                    (h.goals-l.goals)/(double)games,l.report(games),h.report(games));
        }
    }

    private AgentSnapshot agent(int id,int team,Role role,double u,double w) {
        return new AgentSnapshot(new UUID(team,id),team,role,u,w,0,0,false);
    }

    private void attack(SoccerFieldSpec f,int a,int d,Stats off,Stats def,Random rng) {
        List<AgentSnapshot> players=new ArrayList<>();
        int n=f.is5v5()?5:3;
        double u=f.halfLength-7-rng.nextDouble()*16, w=(rng.nextDouble()-.5)*f.halfWidth*1.4;
        players.add(agent(0,-1,Role.FW,u,w));
        players.add(agent(1,-1,Role.GK,1-f.halfLength,0));
        players.add(agent(2,1,Role.GK,f.halfLength-1.2,(rng.nextDouble()-.5)*f.halfGoalWidth));
        for(int i=2;i<n;i++) players.add(agent(i+1,-1,i==2?Role.FW:Role.LMF,
                Math.min(f.halfLength-3,u-6+rng.nextDouble()*13),(rng.nextDouble()-.5)*f.halfWidth*1.5));
        for(int i=1;i<n;i++) players.add(agent(i+n,1,i==1?Role.DF:Role.FW,
                Math.min(f.halfLength-2,u+2+rng.nextDouble()*7),i==1?w*(.2+rng.nextDouble()):rng.nextDouble()*16-8));
        SoccerTacticalController tc=new SoccerTacticalController(), attacking=new SoccerTacticalController();
        int carrier=0, held=0, windup=0, ready=0;
        off.possessions++;
        for(int t=0;t<120;t++) {
            AgentSnapshot self=players.get(carrier);
            BallSnapshot ball=new BallSnapshot(self.u,f.ballRadius,self.w,0,0,0,self.id,-1);
            tc.updateIfDue(t,held==0,f,ball,players,d);
            attacking.updateIfDue(t,held==0,f,ball,players,a);
            List<AgentSnapshot> next=new ArrayList<>();
            ExecutionOrder ex=null;
            boolean pressure=false;
            for (AgentSnapshot p:players) {
                int diff=p.team==-1?a:d;
                ExecutionOrder move=decide(p,(p.team==-1?attacking:tc).orderFor(p.id),f,ball,players,null,null,diff,
                        skillForDifficulty(diff),held,false,true);
                if (p==self) ex=move;
                if(p.team==1 && move.attemptSteal && Math.hypot(p.u-self.u,p.w-self.w)<=2.35) pressure=true;
                double du=move.moveU-p.u, dw=move.moveW-p.w;
                double scale=Math.min(20,move.maxSpeedMs/Math.max(.001,Math.hypot(du,dw)));
                next.add(new AgentSnapshot(p.id,p.team,p.role,p.u+du*scale*.05,p.w+dw*scale*.05,du*scale,dw*scale,false));
            }
            off.ticks++;
            held++;
            windup=pressure?windup+1:0;
            if(t>=ready && windup>=tackleWindupForDifficulty(d)) {
                def.attempts++;
                ready=t+tackleCooldownForDifficulty(d);
                if(evaluateTackleSuccess(d,ex.shield,false,rng.nextDouble())) {
                    def.tackles++;
                    return;
                }
            }
            players=next;
            if(ex.kickIntent==KickIntent.NONE) continue;
            computeValidatedMaidKick(f,self,ex,self.u,f.ballRadius,self.w,a,2*rng.nextDouble()-1,guard,players);
            SoccerPhysics.BallState b=new SoccerPhysics.BallState();
            b.setPosition(self.u,f.ballRadius,self.w);
            b.setVelocity(guard.outVu,guard.outVy,guard.outVw);
            b.setSpin(guard.outWu,guard.outWy,guard.outWw);
            off.kicks++;
            if(Math.abs(b.wy)>12 || b.vy>Math.hypot(b.vu,b.vw)*.45) off.curves++;
            if(ex.kickIntent==KickIntent.SHOOT) {
                AgentSnapshot g=players.get(2);
                int outcome=result(f,b,keeper(f,d,g.u,g.w));
                if(outcome!=0) off.shots++;
                if(outcome==2) off.goals++;
                return;
            }
            off.passes++;
            boolean received=false;
            int jumped = -1;
            AgentSnapshot runner = null;
            for (AgentSnapshot p:players) if (p.id.equals(ex.passTargetId)) runner=p;
            double feet=0, vertical=SoccerAerial.JUMP;
            for(int flight=1;flight<=55 && !received;flight++) {
                SoccerPhysics.stepTick(b,f,true,true,events,scratch);
                if (runner!=null && jumped<0 && b.y>=.95 && b.vy < 2
                        && Math.hypot(f.halfLength-runner.u,runner.w)<16
                        && SoccerAerial.arrival(b,f,runner.u,runner.w)>0) {
                    if (rng.nextDouble()<SoccerAerial.chance(a)) {
                        jumped=flight;
                        off.flying++;
                    } else runner=null;
                }
                if (jumped>=0 && flight>jumped) {
                    feet+=vertical;
                    vertical=(vertical-.08)*.98;
                    double dist=Math.hypot(runner.u-b.u,runner.w-b.w);
                    if (SoccerAerial.phase(flight-jumped,feet<=0,false)==SoccerAerial.Phase.CONTACT
                            && SoccerAerial.contact(b.y,b.y-feet,dist,true)) {
                        off.completed++;
                        off.kicks++;
                        new SoccerPossessionState().executeKick(runner.id,SoccerPossessionState.KickAction.SHOOT,
                                .9F,f.halfLength-b.u,-Math.copySign(f.halfGoalWidth*.68,b.w)-b.w,0,0,b,t,true);
                        AgentSnapshot g=players.get(2);
                        int outcome=result(f,b,keeper(f,d,g.u,g.w));
                        if (outcome!=0) off.shots++;
                        if (outcome==2) off.goals++;
                        return;
                    }
                }
                if(b.y>1.55) continue;
                for(int i=0;i<players.size();i++) {
                    AgentSnapshot p=players.get(i);
                    if(i==carrier || jumped>=0 && p==runner) continue;
                    double reach=1.48;
                    if(p.id.equals(ex.passTargetId)) reach+=Math.min(3,flight*.05*maxSprintSpeedMs(a));
                    if(Math.hypot(p.u-b.u,p.w-b.w)>reach) continue;
                    if(p.team==1) return;
                    carrier=i;
                    received=true;
                    off.completed++;
                    off.possessions++;
                    held=0;
                    t+=flight;
                    break;
                }
            }
            if(!received) return;
        }
    }
}
