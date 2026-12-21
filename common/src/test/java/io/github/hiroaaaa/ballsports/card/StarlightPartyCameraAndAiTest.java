package io.github.hiroaaaa.ballsports.card;

import java.util.Random;
import org.junit.jupiter.api.Test;
import static io.github.hiroaaaa.ballsports.card.StarlightParty.*;
import static org.junit.jupiter.api.Assertions.*;

class StarlightPartyCameraAndAiTest {
    @Test void smoothRestore() {
        StarlightParty g=new StarlightParty();
        assertEquals(PartyArena.GAME_COUNT,MinigameCameraPreset.values().length);
        for (int i=1;i<=PartyArena.GAME_COUNT;i++) {
            g.arena.start(15,i);
            g.phase=INTRO; g.age=0;
            assertEquals(0,MinigameCameraPreset.blend(g,0));
            assertTrue(MinigameCameraPreset.blend(g,.5f)<.01);
            g.age=14;
            assertEquals(1,MinigameCameraPreset.blend(g,0));
            g.phase=RETURN;
            assertEquals(0,MinigameCameraPreset.blend(g,0));
            g.phase=WON;
            assertEquals(0,MinigameCameraPreset.blend(g,0));
            assertEquals(0,MinigameCameraPreset.blend(null,0));
        }
    }
    @Test void survivalAndCoinAdvantage() {
        for (int round:new int[]{1,5}) {
            int advantage=0;
            for (int seed=0;seed<40;seed++) for (int tier:new int[]{0,4}) {
                Random r=new Random(seed);
                PartyArena a=new PartyArena();
                a.start(15,round);
                while (!a.tick(r,15,tier)) assertTrue(a.time<a.duration());
                for (int score:a.score) advantage+=(tier==4?1:-1)*score;
            }
            assertTrue(advantage>0);
        }
    }
    @Test void routeAndRaceAdvantage() {
        Random r=new Random(20);
        StarlightParty g=new StarlightParty();
        g.phase=FORK; g.pos[0]=1; g.star=8;
        int routes=0,lead=0;
        for (int j=0;j<50;j++) {
            routes+=g.choose(4,r)-g.choose(0,r);
            for (int tier:new int[]{0,4}) {
                PartyArena a=new PartyArena();
                a.start(15,7);
                while (!a.tick(r,15,tier)) assertTrue(a.time<400);
                lead+=(tier==4?1:-1)*a.score[0];
            }
        }
        assertTrue(routes>10);
        assertTrue(lead>0);
    }

    @Test void orbCornerOverlapAndEmptyField() {
        for (int tier=0;tier<5;tier++) {
            // Corner-trapped ball and exact player-ball overlap must yield valid non-zero velocity and movement.
            PartyArena a=new PartyArena();
            a.start(15,10);
            assertEquals(PartyArena.ORB,a.game);
            a.x[0]=a.ox[0]=470; a.z[0]=a.oz[0]=470; a.kind[0]=1; a.vx[0]=0; a.vz[0]=0;
            a.x[1]=0; a.z[1]=0; a.ox[1]=0; a.oz[1]=0; a.kind[1]=1; a.vx[1]=0; a.vz[1]=0;
            a.x[2]=-470; a.z[2]=-470;
            a.x[3]=200; a.z[3]=200;
            Random r=new Random(300+tier);
            a.tick(r,15,tier);
            assertTrue(a.kind[0]==0 || a.vx[0]<0 || a.vz[0]<0,"Corner ball stayed dead at tier "+tier);
            assertTrue(a.kind[1]==0 || a.vx[1]!=0 || a.vz[1]!=0,"Overlap ball stayed dead at tier "+tier);
            for (int t=0;t<60;t++) a.tick(r,15,tier);
            for (int i=0;i<4;i++) {
                assertTrue(Math.abs(a.x[i])<=470 && Math.abs(a.z[i])<=470);
                assertTrue(a.stuck[i]<=10);
            }
            // No balls on field: bots keep moving into ready positions rather than stalling.
            PartyArena empty=new PartyArena();
            empty.start(15,10);
            java.util.Arrays.fill(empty.kind,0);
            int[] startX=empty.x.clone(),startZ=empty.z.clone();
            int movedBots=0;
            for (int t=0;t<25;t++) {
                empty.time=10+t; // keep outside %52==1 spawn tick
                if (empty.time%52==1) java.util.Arrays.fill(empty.kind,0);
                empty.tick(new Random(700+tier),15,tier);
            }
            for (int i=0;i<4;i++) {
                if (Math.abs(empty.x[i]-startX[i])+Math.abs(empty.z[i]-startZ[i])>20) movedBots++;
            }
            assertTrue(movedBots>=3,"Expected bots to reposition when no balls exist, tier="+tier);
        }
    }

    @Test void paintAllOwnedAndSameTileDuel() {
        for (int tier=0;tier<5;tier++) {
            // Two opposing bots overlapping exact center of the same tile must leave and paint elsewhere.
            PartyArena duel=new PartyArena();
            duel.start(15,2);
            assertEquals(PartyArena.PAINT,duel.game);
            duel.x[0]=62; duel.z[0]=-62;
            duel.x[2]=62; duel.z[2]=-62;
            Random r=new Random(900+tier);
            int maxStreak=0;
            int[] px=duel.x.clone(),pz=duel.z.clone(),streak=new int[4];
            for (int t=0;t<80;t++) {
                duel.tick(r,15,tier);
                for (int i=0;i<4;i++) {
                    int d=Math.abs(duel.x[i]-px[i])+Math.abs(duel.z[i]-pz[i]);
                    streak[i]=d<=2 && duel.stun[i]==0?streak[i]+1:0;
                    maxStreak=Math.max(maxStreak,streak[i]);
                    px[i]=duel.x[i]; pz[i]=duel.z[i];
                }
            }
            assertTrue(maxStreak<=12,"PAINT same-tile duel stalled "+maxStreak+" ticks at tier "+tier);

            // All 64 tiles already owned by seat 0's team: bots still patrol actively.
            PartyArena owned=new PartyArena();
            owned.start(15,2);
            java.util.Arrays.fill(owned.grid,owned.team[0]+1);
            int sx=owned.x[0],sz=owned.z[0];
            Random r2=new Random(1100+tier);
            for (int t=0;t<25;t++) owned.tick(r2,15,tier);
            assertTrue(Math.abs(owned.x[0]-sx)+Math.abs(owned.z[0]-sz)>20,
                    "PAINT bot froze when all tiles owned at tier "+tier);
        }
    }

    @Test void stuckDetectorAndAllMinigames() {
        int[] rot={1,2,3,4,5,6,7,8,9,10,11,12,13};
        for (int round:rot) for (int mask:new int[]{5,11,15}) for (int tier=0;tier<5;tier++) {
            PartyArena a=new PartyArena();
            a.start(mask,round);
            Random r=new Random(round*31+mask*7+tier);
            int[] px=a.x.clone(),pz=a.z.clone(),streak=new int[4];
            while (!a.tick(r,mask,tier)) {
                for (int i=0;i<4;i++) if (a.has(i) && a.out[i]==0) {
                    assertTrue(Math.abs(a.x[i])<=470 && Math.abs(a.z[i])<=470);
                    boolean exempt=a.stun[i]>0
                            || a.game==PartyArena.RACE
                            || a.game==PartyArena.BOSS && i==a.boss
                            || a.game==PartyArena.REDLIGHT && a.subPhase!=0
                            || a.game==PartyArena.MEMORY
                            || a.game==PartyArena.HAMMER && i==a.boss && a.charge>0
                            || a.game==PartyArena.ICE && a.grid[Math.max(0,Math.min(5,(a.x[i]+500)*6/1000))+6*Math.max(0,Math.min(5,(a.z[i]+500)*6/1000))]==0;
                    int d=Math.abs(a.x[i]-px[i])+Math.abs(a.z[i]-pz[i]);
                    if (exempt || d>2) streak[i]=0;
                    else streak[i]++;
                    assertTrue(streak[i]<=12,"Stuck game="+a.game+" mask="+mask+" tier="+tier+" seat="+i+" streak="+streak[i]);
                    px[i]=a.x[i]; pz[i]=a.z[i];
                }
            }
        }
        // RELAY bot placed directly behind a pillar from its target star must route around it.
        PartyArena relay=new PartyArena();
        relay.start(15,6);
        java.util.Arrays.fill(relay.kind,0);
        relay.kind[0]=3; relay.ox[0]=0; relay.oz[0]=0;
        relay.x[0]=-260; relay.z[0]=260;
        Random r=new Random(123);
        int startDist=Math.abs(relay.x[0])+Math.abs(relay.z[0]);
        for (int t=0;t<45;t++) relay.tick(r,1,4);
        assertTrue(relay.carry[0]==3 || Math.abs(relay.x[0])+Math.abs(relay.z[0])<startDist-100);
        // ICE fallback when every tile is cracking/broken still moves toward longest-lived tile.
        PartyArena ice=new PartyArena();
        ice.start(15,5);
        java.util.Arrays.fill(ice.grid,-1);
        ice.grid[35]=25;
        ice.x[0]=-300; ice.z[0]=-300;
        ice.tick(new Random(7),1,4);
        assertTrue(ice.x[0]>-300 || ice.z[0]>-300);
        // Snapshot round-trip preserves stuck detector state.
        StarlightParty p=new StarlightParty();
        p.phase=PLAY;
        p.arena.start(15,10);
        p.arena.stuck[1]=5; p.arena.escape[2]=4; p.arena.escapeKey[2]=6;
        StarlightParty copy=new StarlightParty();
        copy.restore(p.snapshot());
        assertArrayEquals(p.snapshot(),copy.snapshot());
    }
}
