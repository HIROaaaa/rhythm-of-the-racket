package io.github.hiroaaaa.ballsports.card;

import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;

class StarlightPartyNewGamesTest {
    @Test void balancedRotationAndModes() {
        int seen4=0,prevMode=-1;
        for (int round=1;round<=PartyArena.GAME_COUNT;round++) {
            PartyArena a=new PartyArena();
            a.start(15,round);
            int mode=PartyArena.isFfa(a.game)?0:PartyArena.isBoss(a.game)?2:1;
            assertNotEquals(prevMode,mode,"Consecutive same mode at round "+round);
            prevMode=mode;
            seen4|=1<<a.game;
        }
        assertEquals((1<<PartyArena.GAME_COUNT)-1,seen4);
        int ffa=0,team=0,boss=0;
        for (int g=0;g<PartyArena.GAME_COUNT;g++) {
            if (PartyArena.isFfa(g)) ffa++;
            else if (PartyArena.isBoss(g)) boss++;
            else team++;
        }
        assertEquals(7,ffa);
        assertEquals(4,team);
        assertEquals(2,boss);
        for (int mask:new int[]{3,5,7,11,13}) {
            int seenSolo=0;
            for (int round=1;round<=8;round++) {
                PartyArena a=new PartyArena();
                a.start(mask,round);
                assertTrue(a.ffa());
                seenSolo|=1<<a.game;
            }
            assertEquals(8,Integer.bitCount(seenSolo));
        }
    }

    @Test void cameraPresetsAndTrack() {
        assertEquals(36,MinigameCameraPreset.REDLIGHT.pitch,1e-6);
        assertEquals(86,MinigameCameraPreset.MEMORY.pitch,1e-6);
        assertEquals(48,MinigameCameraPreset.RELAY.pitch,1e-6);
        assertEquals(46,MinigameCameraPreset.HAMMER.pitch,1e-6);
        assertEquals(58,MinigameCameraPreset.ZONE.pitch,1e-6);
        assertEquals(52,MinigameCameraPreset.CROWN.pitch,1e-6);
        assertEquals(50,MinigameCameraPreset.LASER.pitch,1e-6);
        PartyArena a=new PartyArena();
        a.start(15,3);
        assertEquals(PartyArena.REDLIGHT,a.game);
        double t0=MinigameCameraPreset.REDLIGHT.track(a);
        for (int i=0;i<4;i++) a.x[i]=300;
        assertTrue(MinigameCameraPreset.REDLIGHT.track(a)>t0);
        // Verify 86-deg overhead MEMORY WASD strictly matches camera facing for all 4 table sides.
        for (int side=0;side<4;side++) {
            double rot=side*Math.PI/2;
            for (int key:new int[]{1,2,4,8,16}) {
                assertEquals(key,MinigameCameraPreset.project(key,MinigameCameraPreset.yaw(rot),rot));
            }
        }
    }

    @Test void redLightMechanics() {
        PartyArena a=new PartyArena();
        a.start(15,3);
        assertEquals(PartyArena.REDLIGHT,a.game);
        assertEquals(480,a.duration());
        Random r=new Random(1);
        // Green light sprint + dash
        a.input[0]=20; // W + Space
        a.tick(r,0,0);
        assertTrue(a.x[0]>-450);
        assertTrue(a.cool[0]>0);
        // Force red light after 2 ticks of turning grace -> moving player gets zapped & knocked back
        a.subPhase=2; a.subTimer=30; a.auxTimer=4;
        a.x[0]=0; a.stun[0]=0; a.jump[0]=0; a.input[0]=4;
        a.tick(r,0,0);
        assertEquals(PartyArena.RED_STUN_TICKS,a.stun[0]);
        assertTrue(a.x[0]<0);
        assertEquals(0,a.beamTarget);
        assertTrue(a.beamTimer>0);
        // Finish line awards rank score > 1000
        a.x[1]=448; a.stun[1]=0; a.input[1]=4;
        a.tick(r,0,0);
        assertEquals(1,a.out[1]);
        assertTrue(a.score[1]>1000);
        // Snapshot round-trip
        StarlightParty p=new StarlightParty();
        p.phase=StarlightParty.PLAY;
        p.arena.start(15,3);
        p.arena.beamTarget=2; p.arena.beamTimer=7;
        StarlightParty copy=new StarlightParty();
        copy.restore(p.snapshot());
        assertArrayEquals(p.snapshot(),copy.snapshot());
    }

    @Test void memoryMatchMechanics() {
        PartyArena a=new PartyArena();
        a.start(15,9);
        assertEquals(PartyArena.MEMORY,a.game);
        assertEquals(520,a.duration());
        int[] counts=new int[4];
        for (int j=0;j<16;j++) counts[a.grid[j]]++;
        assertArrayEquals(new int[]{4,4,4,4},counts);
        // Place seat 0 on a target tile and seat 1 on a wrong tile
        int goodTile=-1,badTile=-1;
        for (int j=0;j<16;j++) {
            if (a.grid[j]==a.target && goodTile<0) goodTile=j;
            if (a.grid[j]!=a.target && badTile<0) badTile=j;
        }
        a.x[0]=(2*(goodTile%4)+1)*125-500; a.z[0]=(2*(goodTile/4)+1)*125-500;
        a.x[1]=(2*(badTile%4)+1)*125-500; a.z[1]=(2*(badTile/4)+1)*125-500;
        a.subPhase=1; a.subTimer=1;
        a.tick(new Random(5),0,2);
        assertEquals(2,a.subPhase);
        assertEquals(0,a.out[0]);
        assertEquals(1,a.score[0]);
        assertEquals(1,a.out[1]);
        assertEquals(0,a.score[1]);
        assertEquals(-1,a.grid[badTile]);
    }

    @Test void relayRushMechanics() {
        PartyArena a=new PartyArena();
        a.start(15,6);
        assertEquals(PartyArena.RELAY,a.game);
        assertEquals(480,a.duration());
        int s0=0,mate=-1,foe=-1;
        for (int j=1;j<4;j++) if (a.team[j]==a.team[s0]) mate=j; else foe=j;
        // Pass star to teammate
        a.carry[s0]=3;
        a.x[s0]=0; a.z[s0]=0;
        a.x[mate]=-160; a.z[mate]=-160;
        a.input[s0]=16;
        a.tick(new Random(7),0,2);
        assertEquals(0,a.carry[s0]);
        boolean foundTossed=false;
        for (int k=0;k<a.kind.length;k++) if (a.kind[k]==13) foundTossed=true;
        assertTrue(foundTossed);
        // Run ticks until mate catches or star drops
        for (int t=0;t<14 && a.carry[mate]==0;t++) a.tick(new Random(7),0,2);
        assertEquals(3,a.carry[mate]);
        assertTrue(a.boost[mate]>0);
        // Enemy dash steal
        a.x[foe]=a.x[mate]+50; a.z[foe]=a.z[mate]; a.stun[foe]=0; a.cool[foe]=0; a.input[foe]=16;
        a.tick(new Random(7),0,2);
        assertEquals(0,a.carry[mate]);
        assertTrue(a.stun[mate]>0);
        // Deposit at own base scores both teammates
        int bx=a.team[s0]==0?-PartyArena.RELAY_BASE_X:PartyArena.RELAY_BASE_X;
        int bz=a.team[s0]==0?-PartyArena.RELAY_BASE_Z:PartyArena.RELAY_BASE_Z;
        a.carry[s0]=3; a.x[s0]=bx; a.z[s0]=bz; a.input[s0]=0;
        a.tick(new Random(7),0,2);
        assertEquals(0,a.carry[s0]);
        assertEquals(3,a.score[s0]);
        assertEquals(3,a.score[mate]);
    }

    @Test void hammerShockwaveMechanics() {
        PartyArena a=new PartyArena();
        a.start(15,8);
        assertEquals(PartyArena.HAMMER,a.game);
        assertEquals(400,a.duration());
        int b=a.boss;
        int h1=(b+1)%4,h2=(b+2)%4,h3=(b+3)%4;
        // Charge 0.45s (9 ticks) then slam
        a.input[b]=16;
        a.tick(new Random(3),0,2);
        assertEquals(PartyArena.HAMMER_CHARGE_TICKS,a.charge);
        a.input[b]=0;
        // Put h1 right next to boss for direct hit KO, h2 further to jump wave, h3 to take wave hit
        a.x[h1]=a.x[b]+60; a.z[h1]=a.z[b];
        a.x[h2]=a.x[b]+200; a.z[h2]=a.z[b];
        a.x[h3]=a.x[b]+200; a.z[h3]=a.z[b]; a.z[h3]=-200;
        for (int t=0;t<PartyArena.HAMMER_CHARGE_TICKS;t++) a.tick(new Random(3),0,2);
        assertEquals(1,a.out[h1]); // direct slam KO
        assertEquals(0,a.out[h2]);
        // Jump h2 over ring while h3 stays grounded
        a.input[h2]=16; a.input[h3]=0;
        for (int t=0;t<14;t++) {
            a.tick(new Random(3),0,2);
            if (t==0) a.input[h2]=0;
        }
        assertEquals(2,a.hp[h2]); // jumped cleanly over ring!
        assertTrue(a.hp[h3]<2); // grounded hero took shockwave damage!
        // Time-out with >=1 hero alive rewards heroes +8 each, boss 0
        a.time=399;
        assertTrue(a.tick(new Random(3),0,2));
        assertEquals(0,a.reward[b]);
        assertEquals(8,a.reward[h2]);
    }

    @ParameterizedTest @ValueSource(ints={0,1,2,3,4})
    void hammerBalance(int tier) {
        int bossWins=0;
        for (int seed=0;seed<400;seed++) {
            Random r=new Random(seed+1000*tier);
            PartyArena a=new PartyArena();
            a.start(15,8);
            while (!a.tick(r,15,tier)) assertTrue(a.time<400);
            bossWins+=a.score[a.boss];
        }
        System.out.println("Hammer tier "+tier+" bossWins "+bossWins+"/400 ("+(bossWins/4.0)+"%)");
        assertTrue(bossWins>=140 && bossWins<=260,
                "Tier "+tier+" out of 35-65% band: "+bossWins+"/400");
    }
}
