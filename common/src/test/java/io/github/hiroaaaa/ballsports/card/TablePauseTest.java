package io.github.hiroaaaa.ballsports.card;

import io.github.hiroaaaa.ballsports.aeroplane.AirGame;
import io.github.hiroaaaa.ballsports.core.util.ForceEndConfirmState;
import io.github.hiroaaaa.ballsports.core.util.TablePause;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.*;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.*;
import io.github.hiroaaaa.ballsports.mahjong.network.S2CMahjongTableSyncPacket;
import io.github.hiroaaaa.ballsports.xiangqi.core.*;
import io.netty.buffer.Unpooled;
import java.util.Random;
import java.util.UUID;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.*;

class TablePauseTest {
    private final UUID[] occupants = {UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), null};
    private final String[] names = {"Alice", "Bob", "Maid", ""};
    private final TablePause pause = new TablePause();
    private final Random random = new Random(13);

    private long attendance(int mounted, long time) {
        int missing = TablePause.missing(occupants, 4, i -> i < 2, i -> (mounted & (1 << i)) != 0);
        return pause.update(missing, time, names);
    }

    @Test void multipleDeparturesNeverRestartClockOrWaitForBots() {
        assertEquals(-1, attendance(3, 0));
        assertEquals(0, attendance(2, 8));
        assertEquals("Alice", pause.waiting());
        assertEquals(0, attendance(0, 30));
        assertEquals("Alice, Bob", pause.waiting());
        assertEquals(0, attendance(1, 900));
        assertEquals("Bob", pause.waiting());
        assertEquals(8, pause.time(4000));
        assertEquals(4000, attendance(3, 4008));
        assertFalse(pause.paused());
        assertEquals(-1, attendance(3, 4009));
    }

    private void confirmStop() {
        attendance(0, 10000);
        ForceEndConfirmState confirm = new ForceEndConfirmState();
        assertFalse(confirm.press(1000));
        assertTrue(pause.paused());
        assertTrue(confirm.press(1500));
        pause.reset();
        assertFalse(pause.paused());
        assertEquals("", pause.waiting());
        assertEquals(11000, pause.time(11000));
    }

    @ParameterizedTest
    @EnumSource(value = CardRules.Game.class, mode = EnumSource.Mode.EXCLUDE,
            names = {"AEROPLANE", "MONOPOLY", "STARLIGHT", "SPIRIT_FOLIOS"})
    void privateHandsAndStakeSurviveLongAbsence(CardRules.Game game) {
        CardRound round = CardRoundTest.round(CardRoundTest.rules(game, game.min), 3);
        CardVault vault = new CardVault();
        for (int i = 0; i < 2; i++) assertTrue(vault.deposit(occupants[i], 5, game.min));
        assertTrue(vault.start(2));
        int[] before = CardSnapshot.encode(round.recipient(0));
        long deadline = 600;
        attendance(1, 560);
        assertTrue(pause.paused());
        assertEquals(40, deadline - pause.time(5050));
        assertArrayEquals(before, CardSnapshot.encode(round.recipient(0)));
        deadline += attendance(3, 5060);
        assertEquals(40, deadline - pause.time(5060));
        assertTrue(vault.playing());
        assertArrayEquals(before, CardSnapshot.encode(round.recipient(0)));
        confirmStop();
        assertEquals(2, vault.refund().size());
        assertFalse(vault.locked());
        assertTrue(vault.refund().isEmpty());
    }

    @Test void timedBoardsFinishDiceOnlyAfterRemainingTicks() {
        AirGame air = new AirGame();
        air.start(3, 0);
        air.roll(6, 2);
        Monopoly estate = new Monopoly();
        estate.start(3, 0);
        assertTrue(estate.act(Monopoly.THROW, random, 2));
        attendance(1, 25);
        assertFalse(air.advance(pause.time(6025)));
        assertFalse(estate.advance(random, pause.time(6025)));
        long delay = attendance(3, 6025);
        estate.since += delay;
        air.since += delay;
        assertFalse(air.advance(6025));
        assertFalse(estate.advance(random, 6025));
        assertTrue(air.advance(6026));
        assertTrue(estate.advance(random, 6026));
        confirmStop();
        air.clear();
        estate.clear();
        assertEquals(0, air.mask);
        assertFalse(estate.active());
    }

    @Test void partySkipsAiAndAgeUntilBothReturn() {
        StarlightParty party = new StarlightParty();
        party.start(7, random);
        attendance(0, 0);
        int[] snapshot = party.snapshot();
        for (int t = 1; t < 600; t++) {
            attendance(1, t);
            if (!pause.paused()) party.tick(random, 4, 1);
        }
        assertArrayEquals(snapshot, party.snapshot());
        assertEquals(600, attendance(3, 600));
        party.tick(random, 4, 1);
        assertEquals(1, party.age);
        confirmStop();
        party.clear();
        assertFalse(party.active());
    }

    @Test void mahjongSeatNamesAndPrivateStateRoundTripInEveryMode() {
        for (MahjongRule rule : new MahjongRule[]{new SichuanRule(), new HongKongRule(3, 8),
                new McrRule(), new RiichiRule(), new RiichiRule(true)}) {
            MahjongGame game = new MahjongGame(rule);
            game.startRound(529L);
            int[] hand = game.getHand(0).getClosedWithDrawnCopy();
            int wall = game.getRemainingWallTiles();
            attendance(1, 14);
            PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer());
            try {
                S2CMahjongTableSyncPacket packet = S2CMahjongTableSyncPacket.createForSeat(BlockPos.ORIGIN,
                        game, 0, 3, "NORMAL", new boolean[]{true,true,true,false},
                        new boolean[]{true,true,false,false}, names, false);
                packet.getView().waiting = pause.waiting();
                packet.write(buf);
                assertEquals("Bob", S2CMahjongTableSyncPacket.read(buf).getView().waiting);
                assertEquals(0, buf.readableBytes());
            } finally {
                buf.release();
            }
            assertEquals(6000, attendance(3, 6014));
            assertEquals(wall, game.getRemainingWallTiles());
            assertArrayEquals(hand, game.getHand(0).getClosedWithDrawnCopy());
            confirmStop();
        }
    }

    @Test void xiangqiTurnClockAndMoveHistorySurvivePause() {
        XiangqiBoard board = new XiangqiBoard();
        board.resetStandard();
        assertNotNull(board.applyMove(1, 2, 1, 6, false, new XiangqiRules()));
        long deadline = 100;
        attendance(1, 99);
        assertEquals(1, deadline - pause.time(9999));
        deadline += attendance(3, 9999);
        assertEquals(1, deadline - pause.time(9999));
        assertEquals(XiangqiSide.BLACK, board.turn());
        assertTrue(board.canUndo(1));
        confirmStop();
        board.resetStandard();
        assertEquals(XiangqiSide.RED, board.turn());
        assertFalse(board.canUndo(1));
    }
}
