package io.github.hiroaaaa.ballsports.card;

import io.github.hiroaaaa.ballsports.core.util.TablePartOffset;
import net.minecraft.util.math.BlockPos;
import java.util.*;
import net.minecraft.nbt.NbtCompound;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import static io.github.hiroaaaa.ballsports.card.CardRules.Game.*;
import static org.junit.jupiter.api.Assertions.*;
import static io.github.hiroaaaa.ballsports.card.CardRules.Rule.*;
import static io.github.hiroaaaa.ballsports.card.CardRound.Action.*;

class CardRoundTest {
    @Test void centerAndEveryRimOffsetShareMiningProtection() {
        BlockPos center = new BlockPos(16, 64, -16);
        CardVault vault = new CardVault();
        assertTrue(vault.deposit(UUID.randomUUID(), 2, 4));
        assertTrue(vault.start(1));
        Map<BlockPos, CardVault> tables = java.util.Collections.singletonMap(center, vault);
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
            BlockPos pos = center.add(x, 0, z);
            BlockPos anchor = pos.equals(center) ? pos : TablePartOffset.center(pos,
                    x == -2 ? 4 : x + 1, z == -2 ? 4 : z + 1);
            assertTrue(tables.get(anchor).blocksMining(false));
            assertFalse(tables.get(anchor).blocksMining(true));
        }
        assertTrue(vault.refund().isEmpty());
    }

    @Test void unoDrawAndPlayFlights() {
        for (boolean maid : new boolean[]{false,true}) for (int price : new int[]{0,2,4}) {
            CardRules rules=rules(UNO,3);
            UnoRound g=(UnoRound)round(rules,4);
            int seat=g.turn;
            g.price=price;
            g.color=0;
            g.board.set(0,1);
            Collections.fill(g.hands.get(seat),15);
            if (price==0) g.deck.set(g.deck.size()-1,15);
            if (maid) {
                CardAi.Move move=new CardAi(rules,g.view(seat),new Random(0)).decide();
                assertEquals(DRAW,move.action);
                assertTrue(move.apply(g,seat));
            } else assertTrue(g.act(seat,DRAW,0));
            CardLayout layout=rules.layout();
            CardLayout.CenterTableLayout center=CardLayout.layoutCenter(UNO,layout,layout.angle(seat,3),true,1,0);
            CardLayout.CardSlot deck=center.unoEndpoint(true,g.deck.size());
            assertEquals(center.deckX,deck.x);
            assertEquals(center.deckZ,deck.z);
            assertSame(center.boardSlots.get(0),center.unoEndpoint(false,g.deck.size()));
            assertEquals(seat,g.drawSeat);
            assertEquals(Math.max(1,price),g.drawCount);
            assertEquals(0,CardDisplay.handWeight(true,0));
            assertEquals(1,CardDisplay.handWeight(true,9));
            seat=g.turn;
            g.hands.get(seat).set(0,3);
            assertTrue(g.act(seat,PLAY,0,0));
            assertEquals(0,g.drawCount);
            assertEquals(seat,g.view(-1).lastSeat);
            assertEquals(1,CardDisplay.handWeight(false,0));
            assertEquals(0,CardDisplay.handWeight(false,9));
        }
    }

    static CardRules rules(CardRules.Game game,int n,CardRules.Rule... changes) {
        CardRules r=new CardRules();
        while (r.game()!=game) r.cycle(0);
        while (r.seats()!=n) r.cycle(2);
        for (CardRules.Rule key:changes) {
            int index=Arrays.asList(game.options()).indexOf(key);
            assertTrue(index>=0);
            r.cycle(index<3?index+3:index+17);
        }
        return r;
    }
    static CardRound round(CardRules r,int seed) {
        int[] stacks=new int[r.seats()];
        for (int i=0;i<stacks.length;i++) stacks[i]=12+(seed+i*7)%43;
        return CardRound.create(r,new Random(seed),seed,stacks);
    }
    @ParameterizedTest @EnumSource(value=CardRules.Game.class,mode=EnumSource.Mode.EXCLUDE,names={"AEROPLANE","MONOPOLY","STARLIGHT","SPIRIT_FOLIOS"})
    void randomMatches(CardRules.Game game) {
        Random rng=new Random(817);
        for (int seed=0;seed<120;seed++) {
            int n=game.min+seed%(game.max-game.min+1);
            if (!game.accepts(n)) n=6;
            CardRules r=rules(game,n);
            for (CardRules.Rule key:game.options()) if (rng.nextBoolean()) {
                int index=Arrays.asList(game.options()).indexOf(key);
                r.cycle(index<3?index+3:index+17);
            }
            CardRound g=round(r,seed);
            CardVault escrow=new CardVault();
            int unit=1<<(seed%4);
            for (int i=0;i<n;i++) assertTrue(escrow.deposit(new UUID(seed,i),unit,n));
            assertTrue(escrow.start(n));
            g.funding=(s,t)->escrow.amount(escrow.owner(s))>=unit*t || escrow.increase(escrow.owner(s),unit*t);
            for (int i=0;i<n;i++) assertTrue(g.funding.secure(i,g.reserve[i]));
            while (!g.done()) {
                int s=g.turn,steps=g.steps;
                assertTrue(steps<3000,game+" seed "+seed);
                List<CardRound.Action> moves=new ArrayList<>(g.legal(s));
                assertFalse(moves.isEmpty());
                CardRound.Action a=moves.get(rng.nextInt(moves.size()));
                int value=g.min()+rng.nextInt(1+Math.max(0,g.max()-g.min()));
                if (a==COMPARE) value=rng.nextInt(n);
                if (a==PLAY && game==UNO) {
                    List<Integer> ids=new ArrayList<>();
                    for (int j=0;j<g.hands.get(s).size();j++) if (((UnoRound)g).playable(g.hands.get(s).get(j))) ids.add(j);
                    g.act(s,a,rng.nextInt(4),ids.get(rng.nextInt(ids.size())));
                } else if (a==PLAY) g.act(s,a,0,g.hint(s));
                else if (game!=UNO || a!=DRAW || !moves.contains(PLAY)) g.act(s,a,value);
                if (steps==g.steps) g.timeout();
                assertEquals(steps+1,g.steps);
            }
            assertEquals(0,Arrays.stream(g.net).sum());
            Map<UUID,Integer> payouts=new LinkedHashMap<>();
            for (int i=0;i<n;i++) payouts.put(escrow.owner(i),escrow.amount(escrow.owner(i))+unit*g.net[i]);
            assertEquals(payouts,escrow.settle(payouts));
            assertTrue(escrow.refund().isEmpty());
        }
    }

    @ParameterizedTest @EnumSource(value=CardRules.Game.class,mode=EnumSource.Mode.EXCLUDE,names={"AEROPLANE","MONOPOLY","STARLIGHT","SPIRIT_FOLIOS"})
    void personalizedAndChunkViews(CardRules.Game game) {
        CardRound g=round(rules(game,game.min),0);
        while (g.phase==CardRound.Phase.WAGER) g.timeout();
        NbtCompound chunk=new NbtCompound();
        CardSnapshot.publish(chunk,g);
        CardRound.View pub=CardSnapshot.decode(chunk.getIntArray("tableView"));
        assertEquals(0,pub.mask);
        assertEquals(-1,pub.points);
        for (int i=0;i<g.n;i++) {
            CardRound.View v=CardSnapshot.decode(CardSnapshot.encode(g.view(i)));
            for (int j=0;j<g.n;j++) {
                if (i!=j) assertArrayEquals(pub.hands[j],v.hands[j]);
                int hidden=game==BLACKJACK ? 1 : 0;
                if (game!=BLACKJACK || j==0) assertEquals(-1,pub.hands[j][hidden]);
                if (i==j && !(game==BLACKJACK && j==0)) assertArrayEquals(CardRound.array(g.hands.get(i)),v.hands[j]);
            }
        }
        assertFalse(g.act(1,PLAY,0,0,0));
        assertFalse(g.act(0,PLAY,0,-1));
    }
    @Test void landlordTablesAndMultipliers() {
        for (int n:new int[]{3,4,6}) {
            CardRound g=round(rules(DOU_DIZHU,n,PARTNERS,OPEN),0);
            assertEquals(n==3?17:25,g.hands.get(0).size());
            assertEquals(n==3?3:n==4?8:12,g.deck.size());
            assertTrue(g.act(0,BID,3));
            assertEquals(n==3?20:n==4?33:31,g.hands.get(0).size());
            if (n==6) assertEquals(31,g.hands.get(3).size());
            assertTrue(g.act(0,REVEAL,0));
            assertEquals(6,g.price);
            g.hands.set(0,new ArrayList<>(Arrays.asList(1,14,27,40)));
            assertFalse(g.act(0,PLAY,0,0,0));
            assertTrue(g.act(0,PLAY,0,0,1,2,3));
            assertEquals(24,g.price);
            assertTrue(g.done());
        }
        assertTrue(LandlordRound.spring(new int[]{1,0,0},new int[]{1,2,1},0));
        assertFalse(LandlordRound.spring(new int[]{1,0,0},new int[]{2,2,1},0));
    }
    @Test void landlordCombinations() {
        String[] kinds={"SINGLE","PAIR","TRIPLE","WITH_ONE","WITH_TWO","RUN","PAIRS","PLANE",
                "SINGLES","DOUBLES","FOUR_TWO","FOUR_PAIRS","BOMB","ROCKET"};
        Integer[][] examples={{1},{1,1},{1,1,1},{1,1,1,2},{1,1,1,2,2},{1,2,3,4,5},{1,1,2,2,3,3},
                {1,1,1,2,2,2},{1,1,1,2,2,2,3,4},{1,1,1,2,2,2,3,3,4,4},{1,1,1,1,2,3},
                {1,1,1,1,2,2,3,3},{1,1,1,1,1,1,1,1},{52,53}};
        for (int i=0;i<examples.length;i++) {
            LandlordPlay play=LandlordPlay.read(Arrays.asList(examples[i]));
            assertEquals(kinds[i],play.kind.name());
            assertFalse(play.beats(play));
            List<Integer> better=new ArrayList<>();
            for (int c:examples[i]) better.add(c<52?c+1:c);
            if (i==13) { better.add(52); better.add(53); }
            List<Integer> suggestion=new ArrayList<>();
            for (int id:LandlordPlay.suggest(better,play)) suggestion.add(better.get(id));
            assertTrue(LandlordPlay.read(suggestion).beats(play));
        }
        assertNull(LandlordPlay.read(Arrays.asList(9,10,11,12,0)));
        assertTrue(LandlordPlay.read(Collections.nCopies(9,1)).beats(LandlordPlay.read(Collections.nCopies(8,2))));
        assertTrue(LandlordPlay.read(Arrays.asList(52,52,53,53,52,53)).beats(LandlordPlay.read(Arrays.asList(52,53,52,53))));
    }
    @Test void elevenScoresAndDealer() {
        DealerRound g=(DealerRound)round(rules(ELEVEN_POINTS,3,DOUBLE,DEALER_TIES),0);
        assertEquals(5,DealerRound.eleven(Arrays.asList(12,9,10,11)));
        assertEquals(-1,g.score(Arrays.asList(8,0),false));
        assertEquals(23,g.score(Arrays.asList(9,10,11,12,0),false));
        assertTrue(g.dealerHits(Arrays.asList(5,11)));
        assertFalse(g.dealerHits(Arrays.asList(6)));
        g.timeout(); g.timeout();
        g.hands.set(0,Arrays.asList(6));
        g.hands.set(1,Arrays.asList(6));
        g.hands.set(2,new ArrayList<>(Arrays.asList(8)));
        g.deck.add(0);
        g.timeout();
        assertTrue(g.act(2,DOUBLE_DOWN,0));
        assertArrayEquals(new int[]{3,-1,-2},g.net);
    }
    private DealerRound blackjack(Integer... cards) {
        DealerRound g=(DealerRound)round(rules(BLACKJACK,3,DOUBLE,INSURANCE),0);
        for (int i=cards.length-1;i>=0;i--) g.deck.add(cards[i]);
        assertFalse(g.act(1,BET,3));
        g.timeout(); g.timeout();
        return g;
    }
    @Test void naturalPushInsuranceAndSplit() {
        DealerRound g=blackjack(8,12,8,7,11,7);
        assertEquals(2,g.turn);
        g.timeout();
        assertArrayEquals(new int[]{-3,3,0},g.net);
        g=blackjack(12,8,12,9,5,8);
        assertEquals(-1,g.view(0).hands[0][1]);
        assertTrue(g.act(1,INSURE,0));
        g.timeout();
        assertArrayEquals(new int[]{0,0,0},g.net);
        g=blackjack(8,6,8,7,19,7,3,8,9);
        assertTrue(g.act(1,SPLIT,0));
        assertFalse(g.act(1,SPLIT,0));
        assertTrue(g.act(1,DOUBLE_DOWN,0));
        assertEquals(2,g.flags[1]);
        g.timeout(); g.timeout();
        assertEquals(-6,g.net[1]);
    }
    @Test void softSeventeenAndFundingDenial() {
        DealerRound g=blackjack(8,6,8,7,19,7);
        List<Integer> soft=Arrays.asList(12,4);
        assertFalse(g.dealerHits(soft));
        g.rules.cycle(3);
        assertTrue(g.dealerHits(soft));
        assertFalse(g.dealerHits(Arrays.asList(8,5)));
        g.funding=(s,t)->false;
        assertFalse(g.act(1,SPLIT,0));
        assertFalse(g.act(1,DOUBLE_DOWN,0));
        assertEquals(2,g.paid[1]);
        assertEquals(2,g.hands.get(1).size());
    }
    @Test void unoReverseStackCatchRecycle() {
        UnoRound g=(UnoRound)round(rules(UNO,2,STACK),0);
        g.turn=g.price=g.color=0;
        g.hands.set(0,new ArrayList<>(Arrays.asList(11,12,9)));
        assertTrue(g.act(0,PLAY,0,0));
        assertEquals(0,g.turn);
        assertTrue(g.act(0,PLAY,0,0));
        assertTrue(g.act(1,CATCH,0));
        assertEquals(3,g.hands.get(0).size());
        g.hands.get(1).add(53);
        assertTrue(g.act(1,PLAY,3,7));
        assertEquals(6,g.price);
        g.rules.cycle(3);
        assertFalse(g.playable(12));
        g.deck.clear();
        assertTrue(g.act(0,DRAW,0));
        assertEquals(53,g.board.get(0).intValue());
        assertTrue(g.discard.isEmpty());
        assertEquals(6,g.hands.get(0).size());
        assertEquals(166,round(rules(UNO,7),1).deck.size());
        assertEquals(201,round(rules(UNO,2,TWO_DECKS),2).deck.size());
    }
    @Test void fiveOfSevenAndKickers() {
        Integer[][] hands={{12,14,29,44,7},{0,13,29,44,7},{0,13,29,42,7},{0,13,26,44,7},
                {12,13,27,41,3},{0,2,5,7,10},{0,13,26,44,5},{0,13,26,39,5},{0,1,2,3,4},{8,9,10,11,12}};
        for (int i=0;i<hands.length;i++) {
            List<Integer> h=Arrays.asList(hands[i]);
            assertEquals(i,PokerHands.rank(h)>>20);
            assertTrue(PokerHands.best(Arrays.asList(23,24),h)>=PokerHands.rank(h));
        }
        assertTrue(PokerHands.rank(Arrays.asList(0,13,29,44,8))>PokerHands.rank(Arrays.asList(hands[1])));
        assertTrue(PokerHands.rank(Arrays.asList(0,14,28,42,4))>PokerHands.rank(Arrays.asList(hands[4])));
    }
    @Test void sidePotsOddChipsAndFolds() {
        assertArrayEquals(new int[]{20,15,20,0},PokerHands.pots(new int[]{5,10,20,20},
                new boolean[]{false,false,false,true},new int[]{9,8,7,10},0));
        assertArrayEquals(new int[]{7,8,0},PokerHands.pots(new int[]{5,5,5},
                new boolean[3],new int[]{9,9,8},0));
        PokerRound g=(PokerRound)round(rules(TEXAS_HOLDEM,4),0);
        assertEquals(3,g.turn);
        assertFalse(g.act(3,RAISE,3));
        assertTrue(g.act(3,ALL_IN,0));
        while (!g.done()) assertTrue(g.act(g.turn,CALL,0));
        assertEquals(5,g.board.size());
        assertEquals(0,Arrays.stream(g.net).sum());
    }
    @Test void darkStakeAndElimination() {
        ThreeRound g=(ThreeRound)round(rules(ZHA_JIN_HUA,3,DARK,BEAT_TRIPS),0);
        assertEquals(-1,g.view(1).hands[1][0]);
        assertEquals(1,g.cost(1,1));
        g.hands.set(1,Arrays.asList(0,14,3));
        g.hands.set(2,Arrays.asList(12,25,38));
        assertTrue(g.act(1,LOOK,0));
        assertEquals(2,g.cost(1,1));
        assertTrue(g.compare(1,2)>0);
        assertTrue(g.act(1,COMPARE,2));
        assertTrue(g.out[2]);
        assertEquals(5,g.paid[1]);
        assertEquals(0,g.turn);
        assertEquals(2,PokerHands.rank(Arrays.asList(10,11,25))>>20);
        assertEquals(2,PokerHands.rank(Arrays.asList(12,13,1))>>20);
        g.rules.cycle(5);
        assertTrue(g.compare(1,2)<0);
    }
    @Test void lobbySwitchOrRemovalReturnsEachDepositOnce() {
        CardVault vault=new CardVault();
        UUID id=UUID.randomUUID();
        assertTrue(vault.deposit(id,3,2));
        assertFalse(vault.blocksMining(false));
        assertTrue(new CardRules().canChangeGame(vault.playing()));
        assertEquals(Collections.singletonMap(id,3),vault.interrupt(new CardBindings(),0,new UUID[]{id}));
        assertTrue(vault.refund().isEmpty());
        assertTrue(vault.start(0));
        assertFalse(vault.blocksMining(false));
    }

    @ParameterizedTest @EnumSource(value=CardRules.Game.class,names={"TEXAS_HOLDEM","ZHA_JIN_HUA"})
    void raisedPotCannotBeRefunded(CardRules.Game game) {
        CardRound g=round(rules(game,4),7);
        CardVault vault=new CardVault();
        UUID[] owners=new UUID[4];
        for (int i=0;i<4;i++) assertTrue(vault.deposit(owners[i]=UUID.randomUUID(),1,4));
        assertTrue(vault.start(4));
        g.funding=(i,total)->vault.increase(owners[i],CardVault.exposure(total,1));
        assertTrue(g.act(g.turn,RAISE,g.min()));
        assertTrue(g.act(g.turn,CALL,0));
        if (game==TEXAS_HOLDEM) assertTrue(g.act(g.turn,ALL_IN,0));
        else assertTrue(g.act(g.turn,COMPARE,(g.turn+1)%4));
        assertTrue(vault.snapshot().values().stream().mapToInt(Integer::intValue).sum()>4);
        assertTrue(vault.blocksMining(false));
        assertFalse(vault.blocksMining(true));
        assertFalse(g.rules.canChangeGame(vault.playing()));
        assertEquals(0,vault.refundOne(owners[0]));
        assertTrue(vault.interrupt(new CardBindings(),10,owners).isEmpty());
        assertFalse(vault.locked());
    }

    @Test void unequalTopUpsRemainCommittedAfterReload() {
        CardVault vault=new CardVault();
        UUID a=UUID.randomUUID(),b=UUID.randomUUID();
        assertTrue(vault.deposit(a,1,2));
        assertTrue(vault.deposit(b,1,2));
        assertTrue(vault.start(2));
        assertTrue(vault.increase(b,700));
        assertFalse(vault.increase(b,5));
        NbtCompound tag=new NbtCompound();
        vault.write(tag);
        CardVault restored=new CardVault();
        restored.read(tag);
        assertEquals(vault.snapshot(),restored.snapshot());
        assertTrue(restored.committed());
        assertTrue(restored.refund().isEmpty());
    }
    @ParameterizedTest @EnumSource(value=CardRules.Game.class,mode=EnumSource.Mode.EXCLUDE,names={"AEROPLANE","MONOPOLY","STARLIGHT","SPIRIT_FOLIOS"})
    void timeoutsFinishAndConserveDeposits(CardRules.Game game) {
        CardRound g=round(rules(game,game.max),37);
        CardVault v=new CardVault();
        for (int i=0;i<g.n;i++) assertTrue(v.deposit(new UUID(0,i),8,g.n));
        assertTrue(v.start(g.n));
        for (int i=0;i<g.n;i++) assertTrue(v.increase(v.owner(i),Math.max(1,g.reserve[i])*8));
        g.funding=(s,total)->v.amount(v.owner(s))>=8*total || v.increase(v.owner(s),8*total);
        while (!g.done()) {
            int before=g.steps;
            assertTrue(before<2000);
            g.timeout();
            assertEquals(before+1,g.steps);
        }
        Map<UUID,Integer> claims=new HashMap<>();
        for (int i=0;i<g.n;i++) claims.put(v.owner(i),v.amount(v.owner(i))+8*g.net[i]);
        assertEquals(claims,v.settle(claims));
        assertTrue(v.refund().isEmpty());
    }
    @Test void foldedAndUnseenCardsStayPrivate() {
        CardRound poker=round(rules(TEXAS_HOLDEM,3),0);
        int s=poker.turn;
        poker.act(s,FOLD,0);
        while (!poker.done()) poker.act(poker.turn,poker.legal(poker.turn).contains(CHECK)?CHECK:CALL,0);
        NbtCompound nbt=new NbtCompound();
        CardSnapshot.publish(nbt,poker);
        assertArrayEquals(new int[]{-1,-1},CardSnapshot.decode(nbt.getIntArray("tableView")).hands[s]);
        CardRound dark=round(rules(ZHA_JIN_HUA,3,DARK),0);
        dark.act(1,LOOK,0);
        assertArrayEquals(new int[]{-1,-1,-1},CardSnapshot.decode(CardSnapshot.encode(dark.view(2))).hands[1]);
        assertArrayEquals(CardRound.array(dark.hands.get(1)),dark.view(1).hands[1]);
    }
}
