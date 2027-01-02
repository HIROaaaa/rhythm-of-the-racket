package io.github.hiroaaaa.ballsports.card;

import java.util.*;
import net.minecraft.nbt.NbtCompound;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import static org.junit.jupiter.api.Assertions.*;
import static io.github.hiroaaaa.ballsports.card.CardRoundTest.*;
import static io.github.hiroaaaa.ballsports.card.CardRules.Game.*;
import static io.github.hiroaaaa.ballsports.card.CardRules.Rule.*;
import static io.github.hiroaaaa.ballsports.card.CardRound.Action.*;

class CardHudTest {
    private static CardRound.View packet(CardRound round,int viewer) {
        return CardSnapshot.decode(CardSnapshot.encode(round.view(viewer)));
    }

    @ParameterizedTest @EnumSource(value=CardRules.Game.class,mode=EnumSource.Mode.EXCLUDE,names={"AEROPLANE","MONOPOLY","STARLIGHT","SPIRIT_FOLIOS"})
    void spectatorPrivacy(CardRules.Game game) {
        CardRules original=rules(game,3);
        assertFalse(original.spectators());
        original.cycle(CardRules.SPECTATORS);
        NbtCompound tag=new NbtCompound();
        original.write(tag);
        CardRules copy=new CardRules();
        copy.read(tag);
        assertTrue(copy.spectators());
        CardRound r=round(copy,0);
        while (r.phase==CardRound.Phase.WAGER) r.timeout();
        CardSnapshot.publish(tag,r);
        CardRound.View pub=CardSnapshot.decode(tag.getIntArray("tableView"));
        CardRound.View watch=CardSnapshot.decode(CardSnapshot.encode(r.recipient(-1)));
        assertTrue(watch.spectator);
        assertTrue(pub.publicOnly);
        for (int i=0;i<3;i++) {
            assertArrayEquals(CardRound.array(r.hands.get(i)),watch.hands[i]);
            for (int j=0;j<pub.hands[i].length;j++)
                if (game!=BLACKJACK || i!=0 || j!=0) assertEquals(-1,pub.hands[i][j]);
            for (int seat=0;seat<3;seat++) if (seat!=i) {
                CardRound.View player=CardSnapshot.decode(CardSnapshot.encode(r.recipient(seat)));
                assertFalse(player.spectator);
                assertArrayEquals(pub.hands[i],player.hands[i]);
            }
        }
        copy.cycle(CardRules.SPECTATORS);
        for (int i=0;i<3;i++) {
            assertArrayEquals(pub.hands[i],r.recipient(-1).hands[i]);
            assertArrayEquals(pub.hands[i],r.recipient((i+1)%3).hands[i]);
        }
    }

    @Test void spectatorSeatChange() {
        CardRound r=round(rules(ZHA_JIN_HUA,3,DARK),0);
        r.rules.cycle(CardRules.SPECTATORS);
        CardSnapshot.Spectators cache=new CardSnapshot.Spectators();
        cache.receive(3,r.recipient(-1));
        assertNull(cache.get(2,-1,true));
        assertNotNull(cache.get(3,-1,true));
        cache.receive(4,r.recipient(-1));
        assertNotNull(cache.get(3,-1,true));
        assertNull(cache.get(3,1,true));
        assertNull(cache.get(3,-1,true));
        assertNotNull(cache.get(4,-1,true));
        assertNull(cache.get(4,-1,false));
        assertNull(cache.get(4,-1,true));
        assertEquals(-1,r.recipient(1).hands[1][0]);
    }

    @Test void interleavedViewsPreserveFan() {
        CardRound r=round(rules(DOU_DIZHU,3),0);
        CardSnapshot.Cache cache=new CardSnapshot.Cache();
        CardDisplay.Fan fan=new CardDisplay.Fan();
        cache.receive(0,1,packet(r,1));
        cache.update(1,1,packet(r,-1));
        CardRound.View first=cache.hand(null);
        assertTrue(fan.update(1,first));
        fan.picked.set(2);
        fan.offset=3;
        assertTrue(r.act(0,BID,3));
        cache.update(2,1,packet(r,-1));
        assertSame(first,cache.hand(packet(r,-1)));
        assertTrue(cache.waiting(2));
        assertFalse(fan.update(1,cache.hand(null)));
        cache.receive(2,2,packet(r,1));
        assertTrue(r.act(0,PLAY,0,0));
        cache.receive(2,3,packet(r,1));
        assertFalse(fan.update(1,cache.hand(null)));
        cache.update(3,1,packet(r,-1));
        assertFalse(fan.update(1,cache.hand(null)));
        assertTrue(fan.picked.get(2));
        assertEquals(3,fan.offset);
        r.hands.get(1).remove(0);
        cache.update(4,1,packet(r,-1));
        cache.receive(4,4,packet(r,1));
        assertTrue(fan.update(1,cache.hand(null)));
        assertTrue(fan.picked.isEmpty());
        cache.update(5,2,null);
        assertNull(cache.hand(null));
    }

    @Test void closedResultDoesNotReplaceOwnCardsWithBacks() {
        CardRound r=round(rules(TEXAS_HOLDEM,3),0);
        CardSnapshot.Cache cache=new CardSnapshot.Cache();
        cache.update(1,1,packet(r,-1));
        cache.receive(1,1,packet(r,1));
        r.finish();
        CardRound.View pub=packet(r,-1);
        cache.update(2,1,pub);
        cache.result(2,1,pub);
        assertArrayEquals(CardRound.array(r.hands.get(1)),cache.hand(pub).hands[1]);
        assertArrayEquals(new int[]{-1,-1},pub.hands[1]);
        assertArrayEquals(new int[]{-1,-1},cache.hand(pub).hands[2]);
        assertEquals(0,cache.hand(pub).mask);
    }

    @Test void blindComparisonOnlyShowsAtShowdown() {
        CardRound r=round(rules(ZHA_JIN_HUA,3,DARK),0);
        assertTrue(r.act(1,COMPARE,2));
        for (int[] hand:packet(r,-1).hands) assertArrayEquals(new int[]{-1,-1,-1},hand);
        int opponent=r.out[1]?2:1;
        assertTrue(r.act(0,COMPARE,opponent));
        assertTrue(r.done());
        CardRound.View pub=packet(r,-1);
        assertArrayEquals(CardRound.array(r.hands.get(0)),pub.hands[0]);
        assertArrayEquals(CardRound.array(r.hands.get(opponent)),pub.hands[opponent]);
        assertEquals(6,CardDisplay.core(ZHA_JIN_HUA,pub).length);
    }

    @ParameterizedTest @EnumSource(value=CardRules.Game.class,names={"BLACKJACK","ELEVEN_POINTS"})
    void dealerPrivacy(CardRules.Game game) {
        DealerRound r=(DealerRound)round(rules(game,3),0);
        while (r.phase==CardRound.Phase.WAGER) r.timeout();
        assertFalse(r.done());
        r.hands.get(1).add(5);
        if (game==BLACKJACK) r.first.get(1).add(7);
        for (int viewer=-1;viewer<3;viewer++) {
            CardRound.View v=packet(r,viewer);
            if (game==BLACKJACK) assertArrayEquals(new int[]{r.hands.get(0).get(0),-1},v.hands[0]);
            else if (viewer!=0) assertEquals(-1,v.hands[0][0]);
            if (viewer!=1) for (int c:v.hands[1]) assertEquals(-1,c);
            else assertEquals(5,v.hands[1][v.hands[1].length-1]);
        }
        while (!r.done()) r.timeout();
        assertArrayEquals(CardRound.array(r.hands.get(0)),packet(r,-1).hands[0]);
    }

    @Test void directionSurvivesWire() {
        UnoRound r=(UnoRound)round(rules(UNO,3),0);
        r.direction=-1;
        assertEquals(-1,packet(r,-1).direction);
    }

    @Test void publicHudAndCounts() {
        CardRound r=round(rules(TEXAS_HOLDEM,3),0);
        r.board.addAll(Arrays.asList(4,5,6));
        CardRound.View pub=packet(r,-1);
        assertArrayEquals(new int[]{4,5,6,-1,-1},CardDisplay.core(TEXAS_HOLDEM,pub));
        assertEquals(Arrays.stream(r.paid).sum(),CardDisplay.pot(pub));
        r=round(rules(DOU_DIZHU,3),0);
        assertTrue(r.act(0,BID,3));
        assertTrue(r.act(0,PLAY,0,0));
        pub=packet(r,-1);
        assertArrayEquals(CardRound.array(r.bottom),pub.bottom);
        assertEquals(3,pub.bottom.length);
        assertArrayEquals(CardRound.array(r.board),CardDisplay.core(DOU_DIZHU,pub));
        for (int i=0;i<3;i++) assertEquals(i==0?19:17,CardDisplay.count(pub,i));
        UnoRound uno=(UnoRound)round(rules(UNO,3),0);
        uno.vulnerable=1;
        pub=packet(uno,-1);
        assertArrayEquals(CardRound.array(uno.board),CardDisplay.core(UNO,pub));
        assertEquals(uno.color,pub.color);
        assertEquals(1,pub.vulnerable);
        int before=CardDisplay.count(pub,0);
        uno.take(0,2);
        assertEquals(before+2,CardDisplay.count(packet(uno,-1),0));
    }

    @Test void visiblePointsAndSplit() {
        CardRules bj=rules(BLACKJACK,3);
        DealerRound r=(DealerRound)round(bj,0);
        r.hands.get(0).addAll(Arrays.asList(12,8));
        int[] bank=CardDisplay.core(BLACKJACK,packet(r,-1));
        assertArrayEquals(new int[]{12,-1},bank);
        assertEquals(22,new CardDisplay.Score(bj,bank,false).halfPoints);
        assertEquals("soft",new CardDisplay.Score(bj,bank,false).status);
        r.exposed[0]=true;
        bank=CardDisplay.core(BLACKJACK,packet(r,-1));
        assertEquals(42,new CardDisplay.Score(bj,bank,false).halfPoints);
        assertEquals("natural",new CardDisplay.Score(bj,bank,false).status);
        assertEquals("soft",new CardDisplay.Score(bj,bank,true).status);
        r.first.get(1).addAll(Arrays.asList(1,2));
        r.hands.get(1).addAll(Arrays.asList(4,5));
        assertEquals(2,packet(r,1).splitOffset);
        assertArrayEquals(new int[]{-1,-1,-1,-1},packet(r,-1).hands[1]);
        bj.cycle(CardRules.SPECTATORS);
        assertArrayEquals(new int[]{1,2,4,5},r.recipient(-1).hands[1]);
        CardRules eleven=rules(ELEVEN_POINTS,3);
        r=(DealerRound)round(eleven,0);
        r.hands.get(0).add(9);
        assertArrayEquals(new int[]{-1},CardDisplay.core(ELEVEN_POINTS,packet(r,-1)));
        r.exposed[0]=true;
        assertEquals(1,new CardDisplay.Score(eleven,CardDisplay.core(ELEVEN_POINTS,packet(r,-1)),false).halfPoints);
        assertEquals("dragon",new CardDisplay.Score(eleven,new int[]{9,10,11,12,0},false).status);
        assertEquals("bust",new CardDisplay.Score(eleven,new int[]{8,0},false).status);
    }

    @ParameterizedTest @EnumSource(CardRules.Game.class)
    void seatNormals(CardRules.Game game) {
        for (int n=game.min;n<=game.max;n++) if (game.accepts(n)) for (int i=0;i<n;i++) {
            double a=game.layout(n).angle(i,n);
            double sx=Math.sin(a),sz=-Math.cos(a);
            double inward=Math.sin(CardDisplay.FAN_PITCH);
            assertTrue((-sx*inward)*sx+(-sz*inward)*sz<-.95);
            assertEquals(-1,CardDisplay.fanSide(-1,9,true));
            assertEquals(9,CardDisplay.fanSide(-1,9,false));
            assertEquals(9,CardDisplay.fanSide(9,-1,true));
            assertEquals(-1,CardDisplay.fanSide(9,-1,false));
            double bottom=a-CardDisplay.SEAT_YAW;
            assertEquals(1,-Math.sin(bottom)*sx+Math.cos(bottom)*sz,1e-6);
        }
    }

    @Test void logoutClearsBothCurrentAndFuturePrivateHands() {
        CardRound r = round(rules(DOU_DIZHU,3),0);
        CardSnapshot.Cache cache = new CardSnapshot.Cache();
        cache.receive(4,4,packet(r,1));
        cache.receive(4,5,packet(r,1));
        assertNotNull(cache.hand(null));
        cache.clear();
        assertNull(cache.hand(null));
        cache.update(5,0,packet(r,-1));
        assertNull(cache.hand(null));
        cache.receive(1,1,packet(r,2));
        assertNotNull(cache.hand(null));
    }
}
