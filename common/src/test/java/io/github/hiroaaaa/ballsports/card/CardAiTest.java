package io.github.hiroaaaa.ballsports.card;

import java.util.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import static org.junit.jupiter.api.Assertions.*;
import static io.github.hiroaaaa.ballsports.card.CardRules.Game.*;
import static io.github.hiroaaaa.ballsports.card.CardRules.Rule.*;
import static io.github.hiroaaaa.ballsports.card.CardRoundTest.*;

class CardAiTest {
    @Test void basicStrategyAndBlindPlay() {
        CardRules r=rules(BLACKJACK,3,DOUBLE);
        CardRound.View v=new CardRound.View();
        v.turn=1;
        v.hands=new int[][]{{4,-1},{6,19},{-1,-1}};
        v.mask=1<<CardRound.Action.SPLIT.ordinal() | 1<<CardRound.Action.DOUBLE_DOWN.ordinal();
        assertEquals(CardRound.Action.SPLIT,new CardAi(r,v,4,new Random(7)).decide().action);
        v.mask=1<<CardRound.Action.DOUBLE_DOWN.ordinal();
        v.hands[1]=new int[]{12,5};
        assertEquals(CardRound.Action.DOUBLE_DOWN,new CardAi(r,v,4,new Random(7)).decide().action);
        v.hands[0][0]=8;
        assertEquals(CardRound.Action.HIT,new CardAi(r,v,4,new Random(7)).decide().action);
        v.hands[1]=new int[]{7,7};
        assertEquals(CardRound.Action.STAND,new CardAi(r,v,4,new Random(7)).decide().action);
        CardRound duel=round(rules(ZHA_JIN_HUA,6,DARK),15);
        for (int tier=0;tier<5;tier++) {
            int seat=duel.actor();
            assertArrayEquals(new int[]{-1,-1,-1},duel.view(seat).hands[seat]);
            CardAi.Move before=new CardAi(duel.rules,duel.view(seat),tier,new Random(9)).decide();
            duel.hands.set(seat,Arrays.asList(1,14,27));
            assertEquals(before.action,new CardAi(duel.rules,duel.view(seat),tier,new Random(9)).decide().action);
        }
    }

    @Test void farmerPassesAndUnoCalls() {
        CardRules rules=rules(DOU_DIZHU,3);
        CardRound.View v=new CardRound.View();
        v.turn=1;
        v.leader=0;
        v.flags=new int[]{0,0,1};
        v.hands=new int[][]{{-1,-1},{0,3,5},{-1}};
        v.hint=new int[]{0};
        v.board=new int[]{12};
        for (int tier=2;tier<5;tier++)
            assertEquals(CardRound.Action.PASS,new CardAi(rules,v,tier,new Random(6)).decide().action);
        UnoRound uno=(UnoRound)round(rules(UNO,2),13);
        int seat=uno.actor();
        uno.hands.set(seat,new ArrayList<>(Arrays.asList(52,1)));
        uno.price=0;
        CardAi.Move call=new CardAi(uno.rules,uno.view(seat),4,new Random(7)).decide();
        assertEquals(CardRound.Action.SHOUT,call.action);
        assertTrue(call.apply(uno,seat));
        assertTrue(new CardAi(uno.rules,uno.view(seat),4,new Random(7)).decide().apply(uno,seat));
        assertEquals(-1,uno.vulnerable);
        uno.vulnerable=seat;
        assertTrue(uno.act(1-seat,CardRound.Action.CATCH,0));
        assertEquals(3,uno.hands.get(seat).size());
    }

    @Test void persistentSeatsAcrossReloadMorphAndRebind() {
        CardBindings state=new CardBindings();
        UUID owner=UUID.randomUUID();
        BlockPos pos=new BlockPos(-10,76,500),other=pos.add(8,0,0);
        UUID[] seats=new UUID[8],saved=new UUID[8];
        for (int i=0;i<8;i++) {
            saved[i]=UUID.randomUUID();
            assertTrue(state.bind(pos,i,saved[i],owner));
            assertTrue(state.bind(pos,i,saved[i],owner));
        }
        assertFalse(state.bind(pos,1,saved[0],owner));
        state=CardBindings.read(state.writeNbt(new NbtCompound(),null),null);
        assertTrue(state.refresh(pos,seats,8));
        assertArrayEquals(saved,seats);
        assertTrue(state.refresh(pos,seats,6));
        assertArrayEquals(Arrays.copyOf(saved,6),Arrays.copyOf(seats,6));
        assertNull(seats[6]);
        assertNull(seats[7]);
        seats[1]=null;
        seats[2]=saved[3];
        assertTrue(state.refresh(pos,seats,6));
        assertEquals(saved[1],seats[1]);
        assertEquals(saved[2],seats[2]);
        assertTrue(state.bind(other,2,saved[1],owner));
        state.remove(pos,saved[1]);
        state.refresh(pos,seats,6);
        assertNull(seats[1]);
        assertTrue(state.mayRelease(saved[1],owner));
        state.refresh(other,seats,8);
        assertEquals(saved[1],seats[2]);
        state.refresh(other,seats,0);
        assertFalse(state.mayRelease(saved[1],owner));
    }

    @Test void roundsAndTemporaryMovementNeverOwnSeats() {
        CardBindings state=new CardBindings();
        UUID maid=UUID.randomUUID();
        UUID[] mirror=new UUID[8];
        state.bind(BlockPos.ORIGIN,0,maid,UUID.randomUUID());
        CardLayout.Approach brain=new CardLayout.Approach();
        for (int tick=0;tick<239;tick++) assertFalse(brain.needsRecovery(3));
        brain.reset();
        for (int tick=0;tick<239;tick++) assertFalse(brain.needsRecovery(3));
        assertTrue(brain.needsRecovery(3));
        boolean win=false,loss=false;
        for (int seed=0;seed<32;seed++) {
            CardRound game=round(rules(UNO,2),seed);
            while (!game.done()) {
                brain.reset();
                Arrays.fill(mirror,null);
                state.refresh(BlockPos.ORIGIN,mirror,2);
                assertEquals(maid,mirror[0]);
                game.timeout();
            }
            win|=game.net[0]>0;
            loss|=game.net[0]<0;
        }
        assertTrue(win && loss);
        for (int tick=0;tick<100000;tick++) assertFalse(state.refresh(BlockPos.ORIGIN,mirror,2));
        state.remove(BlockPos.ORIGIN,maid);
        state.refresh(BlockPos.ORIGIN,mirror,2);
        assertNull(mirror[0]);
    }

    @ParameterizedTest @EnumSource(value=CardRules.Game.class,mode=EnumSource.Mode.EXCLUDE,names={"AEROPLANE","MONOPOLY","STARLIGHT","SPIRIT_FOLIOS"})
    void fullTables(CardRules.Game game) {
        Random random=new Random(9834);
        for (int seed=0;seed<100;seed++) {
            int n=game==DOU_DIZHU?new int[]{3,4,6}[seed%3]:game==UNO?2+seed%7:6;
            CardRules r=rules(game,n);
            for (CardRules.Rule option:game.options()) if (option.toggle() && random.nextBoolean()) {
                int i=Arrays.asList(game.options()).indexOf(option);
                r.cycle(i<3?3+i:17+i);
            }
            CardRound round=round(r,seed);
            int tier=seed%5;
            while (!round.done()) {
                int actor=round.actor();
                assertTrue(round.steps<2000,game+" "+seed);
                int delay=r.speed().delay(random);
                assertTrue(delay>=42 && delay<=62);
                CardAi.Move move=new CardAi(r,round.view(actor),tier,random).decide();
                assertTrue(move.apply(round,actor),game+" "+seed+" "+move.action);
            }
            assertEquals(0,Arrays.stream(round.net).sum());
            for (int humans=0;humans<=n;humans++) {
                UUID[] owners=new UUID[n];
                CardVault vault=new CardVault();
                int total=0;
                for (int i=0;i<humans;i++) {
                    owners[i]=new UUID(0,i);
                    assertTrue(vault.deposit(owners[i],2,n));
                }
                assertTrue(vault.start(humans));
                for (int i=0;i<humans;i++) {
                    int deposit=2*Math.max(1,Math.max(round.reserve[i],round.paid[i]));
                    assertTrue(vault.increase(owners[i],deposit));
                    total+=deposit;
                }
                Map<UUID,Integer> paid=vault.settle(vault.awards(owners,round.net,2));
                assertEquals(total,paid.values().stream().mapToInt(Integer::intValue).sum());
                assertEquals(humans,paid.size());
                if (humans==n) for (int i=0;i<n;i++)
                    assertEquals(2*(Math.max(1,Math.max(round.reserve[i],round.paid[i]))+round.net[i]),paid.get(owners[i]));
            }
        }
    }

    @ParameterizedTest @EnumSource(value=CardRules.Game.class,mode=EnumSource.Mode.EXCLUDE,names={"AEROPLANE","MONOPOLY","STARLIGHT","SPIRIT_FOLIOS"})
    void hiddenCardsDoNotChangeMoves(CardRules.Game game) {
        CardRules r=rules(game,game.min);
        CardRound round=round(r,21);
        if (game==ELEVEN_POINTS || game==BLACKJACK)
            while (round.phase==CardRound.Phase.WAGER) round.timeout();
        assertFalse(round.done());
        int s=round.actor();
        for (int tier=0;tier<5;tier++) {
            CardAi.Move before=new CardAi(r,round.view(s),tier,new Random(5)).decide();
            for (int i=0;i<round.n;i++) {
                int[] visible=round.view(s).hands[i];
                for (int j=0;j<visible.length;j++) if (visible[j]==CardRound.BACK)
                    round.hands.get(i).set(j,(round.hands.get(i).get(j)+1)%52);
            }
            Collections.reverse(round.deck);
            CardAi.Move after=new CardAi(r,round.view(s),tier,new Random(5)).decide();
            assertEquals(before.action,after.action);
            assertEquals(before.amount,after.amount);
            assertArrayEquals(before.indices,after.indices);
        }
    }
}
