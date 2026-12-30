package io.github.hiroaaaa.ballsports.card;

import io.github.hiroaaaa.ballsports.aeroplane.AirGame;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;
import io.github.hiroaaaa.ballsports.mahjong.core.ai.AIDifficulty;
import io.github.hiroaaaa.ballsports.mahjong.core.ai.HeuristicAI;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.GamePhase;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongGame;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongMode;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRule;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongSeatAccess;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.HongKongRule;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.McrRule;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.RiichiRule;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.SichuanRule;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerAction;
import io.github.hiroaaaa.ballsports.xiangqi.ai.XiangqiAi;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiBoard;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiRules;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiSeats;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Arrays;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class EmptySeatVirtualAiTest {

    @ParameterizedTest
    @EnumSource(value = CardRules.Game.class, mode = EnumSource.Mode.EXCLUDE, names = {"AEROPLANE", "MONOPOLY", "STARLIGHT", "SPIRIT_FOLIOS"})
    void cardGamesStartWithZeroAndOneOccupantAndCompleteViaVirtualAi(CardRules.Game game) {
        CardRules rules = new CardRules();
        rules.selectGame(game);
        int seats = rules.seats();
        UUID[] emptyOwners = new UUID[8];
        UUID[] emptyMaids = new UUID[8];

        // All-empty table (0 humans, 0 maids): fills every seat with virtual AI.
        int allEmptyFill = CardSeats.planVirtualAiFill(game, seats, emptyOwners, emptyMaids);
        assertEquals((1 << seats) - 1, allEmptyFill);
        assertTrue(CardSeats.canStartWithVirtualAi(rules, emptyOwners, emptyMaids, 0));

        // Play all-virtual-AI card round to completion.
        int[] stacks = new int[seats];
        Arrays.fill(stacks, 64);
        Random rng = new Random(101L + game.ordinal());
        CardRound round = CardRound.create(rules, rng, 0, stacks, allEmptyFill);
        int steps = 0;
        while (!round.done() && steps < 600) {
            int actor = round.actor();
            assertTrue(actor >= 0 && actor < seats);
            CardAi.Move move = new CardAi(rules, round.view(actor), 2, rng).decide();
            assertTrue(move.apply(round, actor), "AI move rejected for " + game + " step " + steps);
            steps++;
        }
        assertTrue(round.done(), game + " should finish with all-virtual AI");

        // Single human + empty seats: Blackjack skips empty seats; others fill them.
        UUID[] oneOwner = new UUID[8];
        oneOwner[0] = UUID.randomUUID();
        int oneFill = CardSeats.planVirtualAiFill(game, seats, oneOwner, emptyMaids);
        if (game == CardRules.Game.BLACKJACK) {
            assertEquals(1 << 1, oneFill); // Real dealer at 0, single virtual AI player at 1.
        } else {
            assertEquals(((1 << seats) - 1) & ~1, oneFill);
        }
        assertTrue(CardSeats.canStartWithVirtualAi(rules, oneOwner, emptyMaids, 1));
    }

    @Test
    void blackjackSkipsEmptySeatsWhenOccupiedAndFillsWhenEmpty() {
        CardRules rules = new CardRules();
        rules.selectGame(CardRules.Game.BLACKJACK);
        rules.resize(5);
        Random rng = new Random(77L);
        int[] stacks = new int[]{64, 64, 64, 64, 64};

        // 1 real player at seat 2 -> virtual AI dealer at seat 0; seats 1,3,4 skipped.
        UUID[] owners = new UUID[8];
        UUID[] maids = new UUID[8];
        owners[2] = UUID.randomUUID();
        int fill = CardSeats.planVirtualAiFill(CardRules.Game.BLACKJACK, 5, owners, maids);
        assertEquals(1, fill);
        int activeMask = fill | (1 << 2);
        CardRound r = CardRound.create(rules, rng, 0, stacks, activeMask);
        int steps = 0;
        while (!r.done() && steps < 40) {
            int actor = r.actor();
            assertTrue(actor == 0 || actor == 2, "Empty seat acted in Blackjack: " + actor);
            CardAi.Move m = new CardAi(rules, r.view(actor), 2, rng).decide();
            assertTrue(m.apply(r, actor));
            steps++;
        }
        assertTrue(r.done());
        assertTrue(r.hands.get(1).isEmpty());
        assertTrue(r.hands.get(3).isEmpty());
        assertTrue(r.hands.get(4).isEmpty());
        assertEquals(0, r.net[1]);
        assertEquals(0, r.net[3]);
        assertEquals(0, r.net[4]);

        // 2 real occupants at seats 0 and 3 -> 0 virtual AI needed; seats 1,2,4 skipped.
        owners[0] = UUID.randomUUID();
        owners[3] = UUID.randomUUID();
        owners[2] = null;
        assertEquals(0, CardSeats.planVirtualAiFill(CardRules.Game.BLACKJACK, 5, owners, maids));
    }

    @Test
    void boardGamesRunWithAllVirtualAiToSettlementAndClear() {
        UUID[] empty = new UUID[8];
        Random rng = new Random(42L);

        // Starlight Party: 4 virtual AIs finish full 5-round game.
        int spFill = CardSeats.planVirtualAiFill(CardRules.Game.STARLIGHT, 4, empty, empty);
        assertEquals(0b1111, spFill);
        StarlightParty party = new StarlightParty();
        party.limit = 5;
        party.start(spFill, rng);
        int ticks = 0;
        while (party.active() && ticks < 20000) {
            party.tick(rng, spFill, 2, true);
            ticks++;
        }
        assertFalse(party.active());
        assertEquals(StarlightParty.WON, party.phase);
        party.clear();
        assertEquals(0, party.mask);

        // Monopoly: 4 virtual AIs progress and stop cleanly.
        int monoFill = CardSeats.planVirtualAiFill(CardRules.Game.MONOPOLY, 4, empty, empty);
        assertEquals(0b1111, monoFill);
        Monopoly mono = new Monopoly();
        mono.limit = 10;
        mono.start(monoFill, 0L);
        long now = 0L;
        while (mono.active() && now < 25000L) {
            if (!mono.advance(rng, now, true) && mono.duration() == 0) {
                mono.act(mono.choose(2, rng), rng, now);
            }
            now += 5L;
        }
        mono.clear();
        assertFalse(mono.active());
        assertEquals(0, mono.mask);

        // Aeroplane Chess: 4 virtual AIs progress and finish/clear cleanly.
        int airFill = CardSeats.planVirtualAiFill(CardRules.Game.AEROPLANE, 4, empty, empty);
        assertEquals(0b1111, airFill);
        AirGame air = new AirGame();
        air.start(airFill, 0L);
        long t = 0L;
        while (air.phase != AirGame.WON && t < 30000L) {
            if (!air.advance(t, 1)) {
                if (air.phase == AirGame.ROLL) air.roll(1 + rng.nextInt(6), t);
                else if (air.phase == AirGame.PICK) air.move(air.choose(MaidPingPongDifficulty.NORMAL, rng), t);
            }
            t++;
        }
        air.clear();
        assertEquals(0, air.mask);

        // Spirit Folios: 4 virtual AIs finish full 2v2 match, retain replay triple, and clear cleanly.
        int folioFill = CardSeats.planVirtualAiFill(CardRules.Game.SPIRIT_FOLIOS, 4, empty, empty);
        assertEquals(0b1111, folioFill);
        FolioTableSession folios = new FolioTableSession();
        folios.start(42L, 0L, true);
        long ft = 0L;
        while (folios.active() && ft < 20000L) {
            folios.tick(ft, ft * 50L, folioFill, 0, true, null, 10000, false);
            ft++;
        }
        assertFalse(folios.active());
        assertNotNull(folios.lastReplay());
        assertNotEquals(io.github.hiroaaaa.ballsports.folios.GameMode.Result.PLAYING, folios.lastReplay().result);
        folios.clearLive();
        assertFalse(folios.hasSummary());
    }

    @ParameterizedTest
    @EnumSource(MahjongMode.class)
    void allMahjongModesIncludingSpiritRiichiStartWithEmptySeatsAndFinish(MahjongMode mode) {
        boolean[] none = new boolean[]{false, false, false, false};
        assertTrue(MahjongSeatAccess.canStart(none, none, false, GamePhase.INIT));

        MahjongRule rule;
        switch (mode) {
            case SICHUAN: rule = new SichuanRule(); break;
            case GUOBIAO: rule = new McrRule(); break;
            case HK: rule = new HongKongRule(); break;
            case SPIRIT_RIICHI: rule = new RiichiRule(true); break;
            default: rule = new RiichiRule(false); break;
        }
        MahjongGame game = new MahjongGame(rule);
        Random rng = new Random(13L + mode.ordinal());
        if (mode == MahjongMode.SPIRIT_RIICHI) {
            final boolean[] started = new boolean[]{false};
            game.beginSkillSelect(none, () -> {
                game.startRound(rng, 0, 27, 0);
                started[0] = true;
            });
            for (int t = 0; t < 200 && game.getPhase() == GamePhase.SKILL_SELECT; t++) {
                game.skills().tickSelection(rng);
            }
            assertTrue(started[0], "Spirit Riichi skill select with 0 humans should auto-complete");
        } else {
            game.startRound(rng, 0, 27, 0);
        }

        HeuristicAI ai = new HeuristicAI();
        int steps = 0;
        while (!game.isRoundOver() && steps < 400) {
            GamePhase p = game.getPhase();
            if (p == GamePhase.EXCHANGE || p == GamePhase.LACK_SELECTION) {
                for (int s = 0; s < 4; s++) {
                    if (!game.getLegalActionsForSeat(s).isEmpty()) {
                        assertTrue(game.applyAction(ai.decideAction(game, s, AIDifficulty.NORMAL)).isAccepted());
                        steps++;
                    }
                }
            } else if (p == GamePhase.WAIT_ACTION) {
                for (int s = 0; s < 4; s++) {
                    if (game.isWaitingForAction(s)) {
                        assertTrue(game.applyAction(ai.decideAction(game, s, AIDifficulty.NORMAL)).isAccepted());
                        steps++;
                        break;
                    }
                }
            } else {
                int s = game.getCurrentSeat();
                PlayerAction act = ai.decideAction(game, s, AIDifficulty.NORMAL);
                assertTrue(game.applyAction(act).isAccepted());
                steps++;
            }
        }
        assertTrue(game.isRoundOver(), mode + " should finish with 4 virtual AIs");
    }

    @Test
    void xiangqiStartsWithZeroOrOneOccupantViaVirtualAi() {
        UUID[] empty = new UUID[2];
        assertEquals(0b11, XiangqiSeats.planVirtualAiFill(empty, empty));
        assertTrue(XiangqiSeats.canStartWithVirtualAi(empty, 0));

        UUID[] one = new UUID[]{UUID.randomUUID(), null};
        assertEquals(0b10, XiangqiSeats.planVirtualAiFill(one, empty));
        assertFalse(XiangqiSeats.canStartWithVirtualAi(one, 0));
        assertTrue(XiangqiSeats.canStartWithVirtualAi(one, 1));

        XiangqiBoard board = new XiangqiBoard();
        board.resetStandard();
        XiangqiRules rules = new XiangqiRules();
        Random rng = new Random(99L);
        for (int i = 0; i < 6 && board.isOngoing(); i++) {
            XiangqiAi.SearchResult move = XiangqiAi.search(board, rules.maidDifficulty(), rng);
            assertNotNull(move);
            assertNotNull(board.applyMove(move.fromCol, move.fromRow, move.toCol, move.toRow, move.goodMove, rules));
        }
    }
}
