package io.github.hiroaaaa.ballsports.card;

import java.util.Arrays;
import java.util.Random;
import net.minecraft.nbt.NbtCompound;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import static org.junit.jupiter.api.Assertions.*;
import static io.github.hiroaaaa.ballsports.card.CardRules.Game.*;
import static io.github.hiroaaaa.ballsports.card.CardDisplay.*;

class CardDisplayTest {
    @Test void preferences() {
        Random rng=new Random(21);
        CardRules rules=new CardRules();
        rules.read(new NbtCompound());
        assertEquals(CardRules.MaidPlaySpeed.NORMAL,rules.speed());
        assertTrue(rules.sounds());
        assertEquals(14,rules.soundRadius(3));
        assertEquals(0,rules.soundRadius(2));
        rules.cycle(CardRules.SOUNDS);
        int[][] ranges={{80,110},{55,80},{42,62},{24,38},{10,18}};
        for (int i=0;i<ranges.length;i++) {
            CardRules.MaidPlaySpeed speed=rules.speed();
            assertArrayEquals(ranges[speed.ordinal()],new int[]{speed.min,speed.max});
            assertTrue(speed.min>PREVIEW && speed.max<120);
            for (int j=0;j<500;j++) {
                int delay=speed.delay(rng);
                assertTrue(delay>=speed.min && delay<=speed.max);
            }
            NbtCompound tag=new NbtCompound();
            rules.write(tag);
            CardRules copy=new CardRules();
            copy.read(tag);
            assertEquals(speed,copy.speed());
            assertEquals(0,copy.soundRadius(100));
            rules.cycle(CardRules.SPEED);
        }
        assertEquals(CardRules.MaidPlaySpeed.NORMAL,rules.speed());
    }

    @Test void previewAndLanding() {
        assertEquals(0,lift(0,2,5));
        assertTrue(lift(14,4,5)>0);
        assertTrue(lift(7,2,5)>lift(14,4,5));
        assertEquals(0,lift(7,1,5));
        assertEquals(1,flight(0));
        assertEquals(.5,flight(4.5));
        assertEquals(0,flight(9));
    }

    @ParameterizedTest @EnumSource(value=CardRules.Game.class,mode=EnumSource.Mode.EXCLUDE,names={"AEROPLANE","MONOPOLY","STARLIGHT","SPIRIT_FOLIOS"})
    void publicCardsOnly(CardRules.Game game) {
        CardRules rules=new CardRules();
        rules.selectGame(game);
        CardRound round=CardRound.create(rules,new Random(1),0,new int[]{100,100,100,100});
        round.timeout();
        round.hands.get(0).clear();
        round.hands.get(0).addAll(Arrays.asList(7,8));
        round.hands.get(1).add(51);
        round.board.clear();
        round.board.add(4);
        CardRound.View pub=CardSnapshot.decode(CardSnapshot.encode(round.view(-1)));
        assertNotNull(pub.lastAction);
        assertTrue(pub.lastSeat>=0);
        assertEquals(0,faces(game,CardSnapshot.decode(CardSnapshot.encode(round.view(1)))).length);
        switch (game) {
            case ELEVEN_POINTS: assertArrayEquals(new int[]{8},faces(game,pub)); break;
            case BLACKJACK: assertArrayEquals(new int[]{7},faces(game,pub)); break;
            case ZHA_JIN_HUA:
                assertEquals(0,faces(game,pub).length);
                round.exposed[0]=true;
                round.finish();
                assertArrayEquals(new int[]{7,8},faces(game,round.view(-1)));
                break;
            default: assertArrayEquals(new int[]{4},faces(game,pub));
        }
    }

    @Test void passKeepsLeader() {
        CardRules rules=new CardRules();
        rules.selectGame(DOU_DIZHU);
        CardRound round=CardRound.create(rules,new Random(1),0,null);
        assertTrue(round.act(0,CardRound.Action.BID,3));
        assertTrue(round.act(0,CardRound.Action.PLAY,0,0));
        assertTrue(round.act(1,CardRound.Action.PASS,0));
        CardRound.View v=CardSnapshot.decode(CardSnapshot.encode(round.view(-1)));
        assertEquals(0,v.leader);
        assertEquals(1,v.lastSeat);
        assertEquals(CardRound.Action.PASS,v.lastAction);
        assertEquals("pattern_SINGLE",pattern(faces(DOU_DIZHU,v)));
    }

    @ParameterizedTest @EnumSource(CardLayout.class)
    void feltAndChips(CardLayout layout) {
        for (int n=2;n<=8;n++) {
            CardRules.Game game=layout==CardLayout.DEALER?BLACKJACK:TEXAS_HOLDEM;
            if (!game.accepts(n) || game.layout(n)!=layout) continue;
            if (layout==CardLayout.DEALER) {
                for (int i=0;i<n;i++) for (int j=0;j<12;j++)
                    check(layout,n,layout.angle(i,n),dealerX(i,j,12),dealerZ(i));
            } else {
                for (int j=0;j<5;j++) check(layout,n,0,boardX(game,j,5),0);
                for (int j=0;j<40;j++) check(layout,n,0,boardX(DOU_DIZHU,j,40),0);
                check(layout,n,0,boardX(UNO,0,1),0);
            }
        }
    }

    private void check(CardLayout layout,int n,double angle,double x,double z) {
        for (int a:new int[]{-1,1}) for (int b:new int[]{-1,1}) {
            double u=x+a*(WIDTH/2+.004),v=z+b*(DEPTH/2+.004);
            assertTrue(Math.hypot(u,v)<.9*layout.radius(angle+Math.atan2(u,-v)),layout+" "+n);
        }
        for (int i=0;i<n;i++) {
            double theta=layout.angle(i,n),d=theta-angle;
            double cx=chipX(layout,i);
            double cz=chipZ(layout,i,layout.radius(theta));
            double dx=Math.abs(cx*Math.cos(d)-cz*Math.sin(d)-x)-WIDTH/2;
            double dz=Math.abs(cx*Math.sin(d)+cz*Math.cos(d)-z)-DEPTH/2;
            assertTrue(Math.hypot(Math.max(0,dx),Math.max(0,dz))>.049,layout+" "+n+" "+i);
        }
    }
}
