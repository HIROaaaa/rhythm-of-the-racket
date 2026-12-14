package io.github.hiroaaaa.ballsports.card;

import java.util.*;
import org.junit.jupiter.api.Test;
import static io.github.hiroaaaa.ballsports.card.CardRound.Action.*;
import static io.github.hiroaaaa.ballsports.card.CardRoundTest.round;
import static io.github.hiroaaaa.ballsports.card.CardRoundTest.rules;
import static io.github.hiroaaaa.ballsports.card.CardRules.Game.*;
import static io.github.hiroaaaa.ballsports.card.CardRules.Rule.*;
import static org.junit.jupiter.api.Assertions.*;

class CardVfxTest {

    private static List<CardVfx.Event> step(CardRound round, int seat, CardRound.Action action, int value, int... indices) {
        CardVfx.Context ctx = CardVfx.Context.capture(round, seat, value);
        assertTrue(round.act(seat, action, value, indices),
                "Action rejected: " + action + " seat=" + seat + " val=" + value);
        return CardVfx.resolveStep(round, ctx);
    }

    private static boolean hasPreset(List<CardVfx.Event> events, CardVfx.Preset preset) {
        for (CardVfx.Event ev : events) {
            if (ev.preset == preset) {
                return true;
            }
        }
        return false;
    }

    private static CardVfx.Event findPreset(List<CardVfx.Event> events, CardVfx.Preset preset) {
        for (CardVfx.Event ev : events) {
            if (ev.preset == preset) {
                return ev;
            }
        }
        return null;
    }

    @Test
    void mapsAllSixModesToExpectedPresetsAndEnforcesParticleCaps() {
        for (CardVfx.Preset p : CardVfx.Preset.values()) {
            assertTrue(p.durationTicks > 0, "Preset must have positive duration: " + p);
            assertTrue(p.particleBudget > 0 && p.particleBudget <= CardVfx.MAX_PARTICLES_PER_EVENT,
                    "Preset particle budget out of bounds: " + p);
        }

        // 1. Dou Dizhu: Bid, Straight, Plane, Bomb, Rocket, Spring, Win
        LandlordRound ddz = (LandlordRound) round(rules(DOU_DIZHU, 3), 0);
        assertTrue(hasPreset(step(ddz, 0, BID, 1), CardVfx.Preset.DDZ_BID));
        assertTrue(step(ddz, 1, PASS, 0).isEmpty());
        assertTrue(hasPreset(step(ddz, 2, BID, 3), CardVfx.Preset.DDZ_BID));
        ddz.hands.set(2, new ArrayList<>(Arrays.asList(
                1, 2, 3, 4, 5,          // 3-4-5-6-7 straight (ranks 0..4, indices 0..4)
                11, 24, 37, 50,
                52, 53
        )));
        assertTrue(hasPreset(step(ddz, 2, PLAY, 0, 0, 1, 2, 3, 4), CardVfx.Preset.DDZ_STRAIGHT));
        ddz.hands.set(2, new ArrayList<>(Arrays.asList(1, 14, 27, 2, 15, 28, 11, 24, 37, 50, 52, 53, 10)));
        assertTrue(step(ddz, 0, PASS, 0).isEmpty());
        assertTrue(step(ddz, 1, PASS, 0).isEmpty());
        assertTrue(hasPreset(step(ddz, 2, PLAY, 0, 0, 1, 2, 3, 4, 5), CardVfx.Preset.DDZ_PLANE));
        assertTrue(ddz.act(0, PASS, 0));
        assertTrue(ddz.act(1, PASS, 0));
        assertTrue(hasPreset(step(ddz, 2, PLAY, 0, 0, 1, 2, 3), CardVfx.Preset.DDZ_BOMB)); // bomb is now indices 0..3
        assertTrue(ddz.act(0, PASS, 0));
        assertTrue(ddz.act(1, PASS, 0));
        List<CardVfx.Event> rocketWin = step(ddz, 2, PLAY, 0, 0, 1); // 52, 53 rocket
        assertTrue(hasPreset(rocketWin, CardVfx.Preset.DDZ_ROCKET));
        // Spring check
        LandlordRound ddzSpring = (LandlordRound) round(rules(DOU_DIZHU, 3), 0);
        ddzSpring.act(0, BID, 3);
        ddzSpring.hands.set(0, new ArrayList<>(Arrays.asList(52, 53)));
        List<CardVfx.Event> springEvs = step(ddzSpring, 0, PLAY, 0, 0, 1);
        assertTrue(hasPreset(springEvs, CardVfx.Preset.DDZ_ROCKET));
        assertTrue(hasPreset(springEvs, CardVfx.Preset.DDZ_SPRING));

        // 2. Eleven Points: Five Dragon, Bust, Win
        DealerRound ep = (DealerRound) round(rules(ELEVEN_POINTS, 3), 0);
        ep.act(1, BET, 1);
        ep.act(2, BET, 1);
        ep.hands.set(1, new ArrayList<>(Arrays.asList(12, 25, 38, 51))); // four Aces = 4 half-pts
        ep.deck.add(0); // 2 -> 8 half-pts, 5 cards -> Five Dragon
        assertTrue(hasPreset(step(ep, 1, HIT, 0), CardVfx.Preset.EP_FIVE_DRAGON));

        DealerRound epBust = (DealerRound) round(rules(ELEVEN_POINTS, 3), 0);
        epBust.act(1, BET, 1);
        epBust.act(2, BET, 1);
        epBust.hands.set(1, new ArrayList<>(Arrays.asList(8, 21))); // 10+10=20 half-pts
        epBust.deck.add(8); // +20 = 40 > 22 -> bust
        assertTrue(hasPreset(step(epBust, 1, HIT, 0), CardVfx.Preset.EP_BUST));

        DealerRound epWin = (DealerRound) round(rules(ELEVEN_POINTS, 3), 0);
        epWin.act(1, BET, 1);
        epWin.act(2, BET, 1);
        epWin.hands.set(0, new ArrayList<>(Arrays.asList(5))); // 7 half-pts
        epWin.hands.set(1, new ArrayList<>(Arrays.asList(8))); // 10 half-pts
        epWin.hands.set(2, new ArrayList<>(Arrays.asList(8))); // 10 half-pts
        epWin.deck.clear();
        for (int i = 0; i < 6; i++) epWin.deck.add(2); // 4 -> dealer hits to 7+4+4=15 -> 19 or bust!
        epWin.act(1, STAND, 0);
        assertTrue(hasPreset(step(epWin, 2, STAND, 0), CardVfx.Preset.EP_WIN));

        // 3. Blackjack: Natural 21, Double/Split, Bust, Win
        DealerRound bj = (DealerRound) round(rules(BLACKJACK, 3, DOUBLE, INSURANCE), 0);
        bj.act(1, BET, 2);
        bj.deck.set(bj.deck.size() - 1, 2);
        bj.deck.set(bj.deck.size() - 2, 12); // seat 1 Ace
        bj.deck.set(bj.deck.size() - 3, 1);
        bj.deck.set(bj.deck.size() - 4, 3);
        bj.deck.set(bj.deck.size() - 5, 8);  // seat 1 10 -> natural 21
        bj.deck.set(bj.deck.size() - 6, 4);
        assertTrue(hasPreset(step(bj, 2, BET, 2), CardVfx.Preset.BJ_BLACKJACK));

        DealerRound bjOps = (DealerRound) round(rules(BLACKJACK, 3, DOUBLE), 0);
        bjOps.act(1, BET, 2);
        bjOps.act(2, BET, 2);
        bjOps.hands.set(1, new ArrayList<>(Arrays.asList(3, 16)));
        bjOps.deck.addAll(Arrays.asList(1, 1, 1, 1));
        assertTrue(hasPreset(step(bjOps, 1, SPLIT, 0), CardVfx.Preset.BJ_DOUBLE_SPLIT));

        DealerRound bjDouble = (DealerRound) round(rules(BLACKJACK, 3, DOUBLE), 0);
        bjDouble.act(1, BET, 2);
        bjDouble.act(2, BET, 2);
        bjDouble.hands.set(1, new ArrayList<>(Arrays.asList(2, 3)));
        bjDouble.deck.add(7);
        assertTrue(hasPreset(step(bjDouble, 1, DOUBLE_DOWN, 0), CardVfx.Preset.BJ_DOUBLE_SPLIT));

        DealerRound bjBust = (DealerRound) round(rules(BLACKJACK, 3, DOUBLE), 0);
        bjBust.act(1, BET, 2);
        bjBust.act(2, BET, 2);
        bjBust.hands.set(1, new ArrayList<>(Arrays.asList(8, 21)));
        bjBust.deck.add(8);
        assertTrue(hasPreset(step(bjBust, 1, HIT, 0), CardVfx.Preset.BJ_BUST));

        // 4. UNO: +2, +4, Wild, Skip/Reverse, Call, Catch
        UnoRound uno = (UnoRound) round(rules(UNO, 3), 0);
        uno.color = 0; // red
        uno.board.set(0, 1);
        uno.hands.set(0, new ArrayList<>(Arrays.asList(10, 11, 12, 52, 53, 2, 3)));
        CardVfx.Event skipEv = findPreset(step(uno, 0, PLAY, 0, 0), CardVfx.Preset.UNO_SKIP_REVERSE);
        assertNotNull(skipEv);
        assertEquals(CardVfx.UNO_RGB[0], skipEv.resolveRgb());
        uno.turn = 0;
        CardVfx.Event revEv = findPreset(step(uno, 0, PLAY, 0, 0), CardVfx.Preset.UNO_SKIP_REVERSE);
        assertNotNull(revEv);
        assertEquals(-1, revEv.direction);
        uno.turn = 0;
        CardVfx.Event draw2Ev = findPreset(step(uno, 0, PLAY, 0, 0), CardVfx.Preset.UNO_DRAW2);
        assertNotNull(draw2Ev);
        assertEquals(CardVfx.UNO_RGB[0], draw2Ev.resolveRgb());
        uno.price = 0;
        uno.turn = 0;
        CardVfx.Event wildEv = findPreset(step(uno, 0, PLAY, 3, 0), CardVfx.Preset.UNO_WILD); // blue=3
        assertNotNull(wildEv);
        assertEquals(CardVfx.UNO_RGB[3], wildEv.resolveRgb());
        uno.turn = 0;
        uno.hands.set(0, new ArrayList<>(Arrays.asList(53, 2)));
        assertTrue(hasPreset(step(uno, 0, SHOUT, 0), CardVfx.Preset.UNO_CALL));
        CardVfx.Event draw4Ev = findPreset(step(uno, 0, PLAY, 2, 0), CardVfx.Preset.UNO_DRAW4); // green=2
        assertNotNull(draw4Ev);
        assertEquals(CardVfx.UNO_RGB[2], draw4Ev.resolveRgb());
        uno.vulnerable = 0;
        CardVfx.Event catchEv = findPreset(step(uno, 1, CATCH, 0), CardVfx.Preset.UNO_CATCH);
        assertNotNull(catchEv);
        assertEquals(1, catchEv.actorSeat);
        assertEquals(0, catchEv.targetSeat);

        // 5. Texas Hold'em: All-in, Showdown big hand
        PokerRound tx = (PokerRound) round(rules(TEXAS_HOLDEM, 3, BLIND), 0);
        tx.turn = 1;
        assertTrue(hasPreset(step(tx, 1, ALL_IN, 0), CardVfx.Preset.POKER_ALL_IN));

        PokerRound txBig = (PokerRound) round(rules(TEXAS_HOLDEM, 2, BLIND), 0);
        txBig.phase = CardRound.Phase.RIVER;
        txBig.board.clear();
        txBig.board.addAll(Arrays.asList(0, 1, 2, 3, 18)); // 2,3,4,5 hearts + 7 diamonds
        txBig.hands.set(0, new ArrayList<>(Arrays.asList(4, 20))); // 6 hearts -> straight flush!
        txBig.hands.set(1, new ArrayList<>(Arrays.asList(13, 26)));
        txBig.price = 0;
        Arrays.fill(txBig.street, 0);
        Arrays.fill(txBig.actedAt, 0);
        txBig.actedAt[1] = -1;
        txBig.turn = 1;
        assertTrue(hasPreset(step(txBig, 1, CHECK, 0), CardVfx.Preset.BIG_HAND_SHOWDOWN));

        // 6. Zha Jin Hua: Compare, Leopard
        ThreeRound zjh = (ThreeRound) round(rules(ZHA_JIN_HUA, 3, DARK), 0);
        zjh.hands.set(zjh.actor(), new ArrayList<>(Arrays.asList(0, 1, 2)));
        int opp = (zjh.actor() + 1) % 3;
        zjh.hands.set(opp, new ArrayList<>(Arrays.asList(3, 4, 5)));
        CardVfx.Event cmpEv = findPreset(step(zjh, zjh.actor(), COMPARE, opp), CardVfx.Preset.ZJH_COMPARE);
        assertNotNull(cmpEv);
        assertEquals(opp, cmpEv.targetSeat);

        ThreeRound zjhLeo = (ThreeRound) round(rules(ZHA_JIN_HUA, 2, DARK), 0);
        int s0 = zjhLeo.actor();
        int s1 = (s0 + 1) % 2;
        zjhLeo.hands.set(s0, new ArrayList<>(Arrays.asList(12, 25, 38))); // AAA leopard
        zjhLeo.hands.set(s1, new ArrayList<>(Arrays.asList(0, 1, 5)));
        List<CardVfx.Event> leoEvs = step(zjhLeo, s0, COMPARE, s1);
        assertTrue(hasPreset(leoEvs, CardVfx.Preset.ZJH_COMPARE));
        assertTrue(hasPreset(leoEvs, CardVfx.Preset.BIG_HAND_SHOWDOWN));
    }

    @Test
    void seatAnchorsStayInsideAllFourTableLayouts() {
        for (CardLayout layout : CardLayout.values()) {
            int seats = layout == CardLayout.PARTY ? 8 : 4;
            for (int i = 0; i < seats; i++) {
                double[] off = CardVfx.seatAnchorOffsetXZ(layout, seats, i, Math.PI * 0.5, 0.78D);
                double dist = Math.hypot(off[0], off[1]);
                double maxR = layout.radius(layout.angle(i, seats));
                assertTrue(dist > 0.2D && dist < maxR,
                        "Anchor outside felt for " + layout + " seat " + i + ": dist=" + dist + " maxR=" + maxR);
            }
        }
    }
}
