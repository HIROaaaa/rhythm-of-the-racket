package io.github.hiroaaaa.ballsports.card;

import io.github.hiroaaaa.ballsports.aeroplane.AirBoard;
import java.util.EnumSet;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;

class BoardPresentationTest {
    @Test void orbitAndZoom() {
        AirBoard.View v=new AirBoard.View();
        v.rotate(1);
        v.step(.1);
        assertEquals(14.0625,v.yaw);
        v.step(.3);
        assertEquals(90,v.yaw);
        v.rotate(-1);
        v.step(.4);
        assertEquals(0,v.yaw);
        v.drag(-100);
        v.step(.05);
        assertTrue(v.yaw<0 && v.yaw>-24);
        v.step(1);
        assertEquals(-24,v.yaw,1e-7);
        v.rotate(0);
        v.step(.4);
        assertEquals(0,v.yaw);
        v.scroll(100); v.step(3);
        assertEquals(6,v.zoom,1e-8);
        v.scroll(-100); v.step(3);
        assertEquals(.48,v.zoom,1e-8);
        v.rotate(-1); v.reset(); v.step(1);
        assertEquals(0,v.yaw);
        assertEquals(1,v.zoom);

        // Intuitive Q/E key mapping: Q (81) -> +90 deg yaw (board turns left/CCW), E (69) -> -90 deg, R (82) -> reset.
        assertEquals(1,AirBoard.View.quarterForKey(81));
        assertEquals(-1,AirBoard.View.quarterForKey(69));
        assertEquals(0,AirBoard.View.quarterForKey(82));
        v.rotate(AirBoard.View.quarterForKey(81));
        v.step(.4);
        assertEquals(90,v.yaw,1e-7);
        v.rotate(AirBoard.View.quarterForKey(69));
        v.step(.4);
        assertEquals(0,v.yaw,1e-7);
        v.rotate(AirBoard.View.quarterForKey(69));
        v.step(.4);
        assertEquals(-90,v.yaw,1e-7);
        v.rotate(AirBoard.View.quarterForKey(82));
        v.step(.4);
        assertEquals(0,v.yaw,1e-7);
    }
    @ParameterizedTest @ValueSource(ints={0,1,2,3})
    void screenAxes(int side) {
        double r=side*Math.PI/2;
        for (int key:new int[]{1,2,4,8,17,26})
            assertEquals(key,MinigameCameraPreset.project(key,MinigameCameraPreset.yaw(r),r));
        assertEquals(2,MinigameCameraPreset.project(4,270+side*90,r));
        assertEquals(8,MinigameCameraPreset.project(2,270+side*90,r));
        // Verify WASD screen projection and 3D plane picking across Q/E rotated yaw steps.
        AirBoard.View v=new AirBoard.View();
        int[] planes=new int[16];
        java.util.Arrays.fill(planes,-1);
        double[] target=AirBoard.slot(planes,3);
        for (int step=0;step<4;step++) {
            double camYaw=MinigameCameraPreset.yaw(r)+v.yaw;
            assertEquals(MinigameCameraPreset.project(1,camYaw,r),
                    MinigameCameraPreset.project(1,MinigameCameraPreset.yaw(r+Math.toRadians(v.yaw)),r));
            double rad=Math.toRadians(v.yaw);
            double ox=target[0]+Math.sin(rad)*0.6, oz=target[2]+Math.cos(rad)*0.6;
            double oy=target[1]+2.0;
            double dx=target[0]-ox, dy=(target[1]+0.032)-oy, dz=target[2]-oz;
            double len=Math.sqrt(dx*dx+dy*dy+dz*dz);
            assertEquals(3,AirBoard.pick(planes,15,new double[]{ox,oy,oz},new double[]{dx/len,dy/len,dz/len}));
            v.rotate(AirBoard.View.quarterForKey(81));
            v.step(.4);
        }
    }
    @Test void ownershipAndRisk() {
        Monopoly g=new Monopoly();
        g.start(15,0);
        g.owner[1]=1;
        assertFalse(g.monopoly(1));
        g.owner[3]=1;
        assertTrue(g.monopoly(1));
        assertFalse(g.danger(1));
        g.houses[1]=1;
        for (int d=0;d<32;d++) {
            g.pos[0]=(33-d)%32;
            assertEquals(d>=2 && d<=12,g.danger(1));
        }
        g.pos[0]=31;
        g.loan[1]=1;
        assertFalse(g.danger(1));
        assertEquals(0,g.rent(1,7));
        g.loan[1]=0;
        g.owner[1]=0;
        assertFalse(g.danger(1));
        g.owner[1]=1; g.phase=Monopoly.DICE;
        assertFalse(g.danger(1));
    }
    @Test void vanillaSoundBindings() throws java.io.IOException {
        java.nio.file.Path file=java.nio.file.Paths.get("src/main/java/io/github/hiroaaaa/ballsports/card/CardTableBlockEntity.java");
        String src=new String(java.nio.file.Files.readAllBytes(file),java.nio.charset.StandardCharsets.UTF_8);
        assertFalse(src.contains("UI_TOAST_"+"CHALLENGE_COMPLETE"));
        for (BoardCue.Tone tone:BoardCue.Tone.values())
            assertTrue(src.contains("case "+tone+": return SoundEvents."),tone.name());
        for (BoardCue cue:BoardCue.values()) {
            if (cue.ordinal()>BoardCue.DASH.ordinal() || cue==BoardCue.CHAMPION)
                assertTrue(src.contains("BoardCue."+cue.name()),cue.name());
        }
    }
    @Test void dashWindow() {
        PartyArena a=new PartyArena();
        a.start(15,4);
        int i=(a.boss+1)%4;
        a.input[i]=16;
        for (int tick=0;tick<=PartyArena.DASH_TICKS;tick++) {
            a.kind[0]=1;
            a.ox[0]=a.x[i]; a.oz[0]=a.z[i];
            a.tick(new Random(1),0,2);
            assertEquals(tick==PartyArena.DASH_TICKS?1:0,a.out[i]);
            assertEquals(PartyArena.DASH_COOLDOWN-tick,a.cool[i]);
        }
    }
    @Test void cueCoverage() {
        EnumSet<BoardCue> heard=EnumSet.noneOf(BoardCue.class);
        for (BoardCue cue:BoardCue.values()) {
            assertNotNull(cue.tone);
            assertTrue(cue.volume>0 && cue.volume<=.65f && cue.pitches.length>0);
            for (float pitch:cue.pitches) assertTrue(pitch>=.5f && pitch<=2);
        }
        for (int seed=0;seed<24;seed++) {
            StarlightParty g=new StarlightParty();
            Random r=new Random(seed);
            g.audio=heard::add;
            g.start(15,r);
            for (int tick=0;tick<20000 && g.active();tick++) g.tick(r,15,seed%5);
            assertFalse(g.active());
        }
        EnumSet<BoardCue> missing=EnumSet.range(BoardCue.JUMP,BoardCue.DASH);
        missing.remove(BoardCue.CHAMPION);
        missing.removeAll(heard);
        assertTrue(missing.isEmpty(),missing.toString());
    }
    @ParameterizedTest @ValueSource(ints={0,1,2,3,4})
    void bossBalance(int tier) {
        int wins=0;
        for (int seed=0;seed<400;seed++) {
            Random r=new Random(seed);
            PartyArena a=new PartyArena();
            a.start(15,4);
            while (!a.tick(r,15,tier)) assertTrue(a.time<400);
            wins+=a.score[a.boss];
        }
        System.out.println("Boss tier "+tier+" wins "+wins+"/400");
        assertTrue(wins>=140 && wins<=260);
    }
}
