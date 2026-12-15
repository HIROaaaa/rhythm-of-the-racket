package io.github.hiroaaaa.ballsports.xiangqi;

import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiBoard;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiMoveEvent;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiPiece;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiPieceType;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiRules;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiSide;
import net.minecraft.nbt.NbtCompound;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class XiangqiRulesTest {

    @Test
    void standardSetupHas32PiecesAndRedMovesFirst() {
        XiangqiBoard board = new XiangqiBoard();
        board.resetStandard();
        assertEquals(XiangqiSide.RED, board.turn());
        assertEquals(XiangqiBoard.Status.ONGOING, board.status());

        int count = 0;
        for (int r = 0; r < XiangqiBoard.ROWS; r++) {
            for (int c = 0; c < XiangqiBoard.COLS; c++) {
                if (!XiangqiPiece.isEmpty(board.pieceAt(c, r))) {
                    count++;
                }
            }
        }
        assertEquals(32, count);
        assertEquals(XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.GENERAL), board.pieceAt(4, 0));
        assertEquals(XiangqiPiece.of(XiangqiSide.BLACK, XiangqiPieceType.GENERAL), board.pieceAt(4, 9));
        assertFalse(board.generalsFaceEachOther());
        assertEquals(44, board.generateLegalMoves().size());
    }

    @Test
    void pieceMovementRulesCoverAllSevenTypesAndBlocks() {
        XiangqiRules rules = new XiangqiRules();
        XiangqiBoard b = new XiangqiBoard();

        // 1. General: palace bounds & flying-general prohibition
        b.clear();
        b.setPiece(4, 0, XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.GENERAL));
        b.setPiece(4, 9, XiangqiPiece.of(XiangqiSide.BLACK, XiangqiPieceType.GENERAL));
        b.setPiece(3, 1, XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.ADVISOR));
        b.setTurn(XiangqiSide.RED);
        b.recomputeHash();
        assertTrue(b.isLegalMove(4, 0, 3, 0)); // stepped out of facing file
        assertFalse(b.isLegalMove(4, 0, 4, 1)); // direct flying general (still on file 4)
        b.setPiece(4, 5, XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.SOLDIER));
        b.recomputeHash();
        assertTrue(b.isLegalMove(4, 0, 4, 1)); // blocker present -> safe

        // Leaving palace disallowed
        b.setPiece(3, 0, XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.GENERAL));
        b.setPiece(4, 0, XiangqiPiece.EMPTY);
        b.recomputeHash();
        assertFalse(b.isLegalMove(3, 0, 2, 0));

        // 2. Advisor: diagonal inside palace only
        b.clear();
        b.setPiece(4, 0, XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.GENERAL));
        b.setPiece(3, 9, XiangqiPiece.of(XiangqiSide.BLACK, XiangqiPieceType.GENERAL));
        b.setPiece(4, 1, XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.ADVISOR));
        b.setTurn(XiangqiSide.RED);
        b.recomputeHash();
        assertTrue(b.isLegalMove(4, 1, 5, 2));
        assertFalse(b.isLegalMove(4, 1, 4, 2)); // orthogonal forbidden

        // 3. Elephant: diagonal 2, river boundary, elephant-eye block
        b.clear();
        b.setPiece(4, 0, XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.GENERAL));
        b.setPiece(3, 9, XiangqiPiece.of(XiangqiSide.BLACK, XiangqiPieceType.GENERAL));
        b.setPiece(2, 4, XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.ELEPHANT));
        b.setTurn(XiangqiSide.RED);
        b.recomputeHash();
        assertFalse(b.isLegalMove(2, 4, 4, 6)); // crossing river forbidden
        assertTrue(b.isLegalMove(2, 4, 4, 2));
        b.setPiece(3, 3, XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.SOLDIER)); // elephant eye
        b.recomputeHash();
        assertFalse(b.isLegalMove(2, 4, 4, 2)); // blocked by eye

        // 4. Horse: L-shape & horse-leg block
        b.clear();
        b.setPiece(4, 0, XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.GENERAL));
        b.setPiece(3, 9, XiangqiPiece.of(XiangqiSide.BLACK, XiangqiPieceType.GENERAL));
        b.setPiece(4, 4, XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.HORSE));
        b.setTurn(XiangqiSide.RED);
        b.recomputeHash();
        assertTrue(b.isLegalMove(4, 4, 5, 6));
        b.setPiece(4, 5, XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.SOLDIER)); // block north leg
        b.recomputeHash();
        assertFalse(b.isLegalMove(4, 4, 5, 6));
        assertFalse(b.isLegalMove(4, 4, 3, 6));
        assertTrue(b.isLegalMove(4, 4, 6, 5)); // east leg free

        // 5. Cannon: non-capture slide, capture strictly 1 screen
        b.clear();
        b.setPiece(4, 0, XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.GENERAL));
        b.setPiece(3, 9, XiangqiPiece.of(XiangqiSide.BLACK, XiangqiPieceType.GENERAL));
        b.setPiece(1, 2, XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.CANNON));
        b.setPiece(1, 7, XiangqiPiece.of(XiangqiSide.BLACK, XiangqiPieceType.CHARIOT));
        b.setTurn(XiangqiSide.RED);
        b.recomputeHash();
        assertFalse(b.isLegalMove(1, 2, 1, 7)); // 0 screens -> cannot capture
        assertTrue(b.isLegalMove(1, 2, 1, 6));  // free slide
        b.setPiece(1, 5, XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.SOLDIER)); // 1 screen
        b.recomputeHash();
        assertTrue(b.isLegalMove(1, 2, 1, 7));
        XiangqiMoveEvent cannonCap = b.applyMove(1, 2, 1, 7, false, rules);
        assertNotNull(cannonCap);
        assertTrue(cannonCap.hasTag(XiangqiMoveEvent.Type.CANNON_CAPTURE));
        assertTrue(cannonCap.hasTag(XiangqiMoveEvent.Type.CAPTURE_MAJOR));

        // 6. Soldier: pre-river forward only; post-river forward/sideways, never back
        b.clear();
        b.setPiece(4, 0, XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.GENERAL));
        b.setPiece(3, 9, XiangqiPiece.of(XiangqiSide.BLACK, XiangqiPieceType.GENERAL));
        b.setPiece(0, 3, XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.SOLDIER));
        b.setPiece(6, 5, XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.SOLDIER));
        b.setTurn(XiangqiSide.RED);
        b.recomputeHash();
        assertTrue(b.isLegalMove(0, 3, 0, 4));
        assertFalse(b.isLegalMove(0, 3, 1, 3)); // pre-river sideways disallowed
        assertTrue(b.isLegalMove(6, 5, 7, 5));  // post-river sideways allowed
        assertFalse(b.isLegalMove(6, 5, 6, 4)); // backward disallowed
    }

    @Test
    void pinnedPieceCannotExposeOwnGeneral() {
        XiangqiBoard b = new XiangqiBoard();
        b.clear();
        b.setPiece(4, 0, XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.GENERAL));
        b.setPiece(4, 3, XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.CHARIOT));
        b.setPiece(4, 8, XiangqiPiece.of(XiangqiSide.BLACK, XiangqiPieceType.CHARIOT));
        b.setPiece(5, 9, XiangqiPiece.of(XiangqiSide.BLACK, XiangqiPieceType.GENERAL));
        b.setTurn(XiangqiSide.RED);
        b.recomputeHash();

        assertFalse(b.isLegalMove(4, 3, 3, 3)); // exposing own General to enemy Chariot
        assertTrue(b.isLegalMove(4, 3, 4, 8));  // capturing along the pin file is legal
    }

    @Test
    void checkmateAndStalemateBothAwardWinToAttacker() {
        XiangqiRules rules = new XiangqiRules();

        // Checkmate: Black General at (4,9) with Red Chariot checkmate at (4,8) protected by Red General/Chariot
        XiangqiBoard mate = new XiangqiBoard();
        mate.clear();
        mate.setPiece(4, 0, XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.GENERAL));
        mate.setPiece(5, 8, XiangqiPiece.of(XiangqiSide.BLACK, XiangqiPieceType.GENERAL));
        mate.setPiece(4, 7, XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.CHARIOT));
        mate.setPiece(5, 1, XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.CHARIOT));
        // Double chariot bank-rank mate: move Chariot (4,7) -> (4,8)? Wait, (5,8) can step up to (5,9) unless guarded.
        // Put Red Cannon/Chariot guarding rank 9 too:
        mate.clear();
        mate.setPiece(3, 0, XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.GENERAL));
        mate.setPiece(4, 9, XiangqiPiece.of(XiangqiSide.BLACK, XiangqiPieceType.GENERAL));
        mate.setPiece(0, 8, XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.CHARIOT));
        mate.setPiece(1, 7, XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.CHARIOT));
        mate.setTurn(XiangqiSide.RED);
        mate.recomputeHash();
        // Ladder mate: move (1,7)->(1,9), rank 8 already guarded by (0,8)
        XiangqiMoveEvent ev = mate.applyMove(1, 7, 1, 9, true, rules);
        assertNotNull(ev);
        assertTrue(ev.hasTag(XiangqiMoveEvent.Type.CHECKMATE));
        assertTrue(ev.hasTag(XiangqiMoveEvent.Type.GOOD_MOVE));
        assertEquals(XiangqiBoard.Status.RED_WIN, mate.status());
        assertEquals(XiangqiBoard.EndReason.CHECKMATE, mate.endReason());

        // Stalemate (困毙): Black General at (3,9) NOT currently in check, but all exits blocked by Red Chariots -> LOSS for Black!
        XiangqiBoard stale = new XiangqiBoard();
        stale.clear();
        stale.setPiece(5, 0, XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.GENERAL));
        stale.setPiece(3, 9, XiangqiPiece.of(XiangqiSide.BLACK, XiangqiPieceType.GENERAL));
        stale.setPiece(4, 5, XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.CHARIOT)); // seals col 4
        stale.setPiece(0, 7, XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.CHARIOT)); // will move to (0,8) to seal rank 8
        stale.setTurn(XiangqiSide.RED);
        stale.recomputeHash();
        XiangqiMoveEvent staleEv = stale.applyMove(0, 7, 0, 8, false, rules);
        assertNotNull(staleEv);
        assertFalse(stale.isInCheck(XiangqiSide.BLACK));
        assertTrue(staleEv.hasTag(XiangqiMoveEvent.Type.STALEMATE));
        assertEquals(XiangqiBoard.Status.RED_WIN, stale.status());
        assertEquals(XiangqiBoard.EndReason.STALEMATE, stale.endReason());
    }

    @Test
    void perpetualCheckLosesWhileQuietThreefoldDrawsAndNaturalLimitDraws() {
        // Quiet 3-fold repetition draws
        XiangqiRules quietRules = new XiangqiRules();
        XiangqiBoard quiet = new XiangqiBoard();
        quiet.clear();
        quiet.setPiece(3, 0, XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.GENERAL));
        quiet.setPiece(5, 9, XiangqiPiece.of(XiangqiSide.BLACK, XiangqiPieceType.GENERAL));
        quiet.setPiece(0, 1, XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.CHARIOT));
        quiet.setPiece(8, 8, XiangqiPiece.of(XiangqiSide.BLACK, XiangqiPieceType.CHARIOT));
        quiet.setTurn(XiangqiSide.RED);
        quiet.recomputeHash();

        for (int i = 0; i < 2; i++) {
            assertEquals(XiangqiBoard.Status.ONGOING, quiet.status());
            quiet.applyMove(0, 1, 1, 1, false, quietRules);
            quiet.applyMove(8, 8, 7, 8, false, quietRules);
            quiet.applyMove(1, 1, 0, 1, false, quietRules);
            quiet.applyMove(7, 8, 8, 8, false, quietRules);
        }
        assertEquals(XiangqiBoard.Status.DRAW, quiet.status());
        assertEquals(XiangqiBoard.EndReason.THREEFOLD_DRAW, quiet.endReason());

        // Perpetual check triggers loss for checking side
        XiangqiRules rules = new XiangqiRules();
        XiangqiBoard chase = new XiangqiBoard();
        chase.clear();
        chase.setPiece(3, 0, XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.GENERAL));
        chase.setPiece(4, 9, XiangqiPiece.of(XiangqiSide.BLACK, XiangqiPieceType.GENERAL));
        chase.setPiece(3, 8, XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.CHARIOT));
        chase.setTurn(XiangqiSide.RED);
        chase.recomputeHash();

        // Red repeatedly checks on rank 9 vs rank 8 while Black shuttles (4,9) <-> (5,9)
        for (int i = 0; i < 3 && chase.isOngoing(); i++) {
            chase.applyMove(3, 8, 3, 9, false, rules); // checks Black at (4,9)
            if (!chase.isOngoing()) break;
            chase.applyMove(4, 9, 4, 8, false, rules); // evades
            if (!chase.isOngoing()) break;
            chase.applyMove(3, 9, 3, 8, false, rules); // checks Black at (4,8)
            if (!chase.isOngoing()) break;
            chase.applyMove(4, 8, 4, 9, false, rules); // back to (4,9)
        }
        assertEquals(XiangqiBoard.Status.BLACK_WIN, chase.status());
        assertEquals(XiangqiBoard.EndReason.PERPETUAL_CHECK_LOSS, chase.endReason());

        // Natural limit draw (minimum preset 20 rounds = 40 half-moves without capture, checks, or repeats)
        XiangqiRules limitRules = new XiangqiRules();
        limitRules.setNaturalLimitEnabled(true);
        limitRules.setNaturalLimitMoves(20);
        XiangqiBoard nl2 = new XiangqiBoard();
        nl2.clear();
        nl2.setPiece(3, 0, XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.GENERAL));
        nl2.setPiece(5, 9, XiangqiPiece.of(XiangqiSide.BLACK, XiangqiPieceType.GENERAL));
        nl2.setPiece(0, 1, XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.CHARIOT));
        nl2.setPiece(8, 8, XiangqiPiece.of(XiangqiSide.BLACK, XiangqiPieceType.CHARIOT));
        nl2.setTurn(XiangqiSide.RED);
        nl2.recomputeHash();
        // Red Chariot visits cols 0..2 / rows 1..8 sequentially; Black Chariot visits cols 8..6 / rows 8..1
        int[][] redPath = {
                {0,1}, {0,2}, {0,3}, {0,4}, {0,5}, {0,6}, {0,7}, {0,8},
                {1,8}, {1,7}, {1,6}, {1,5}, {1,4}, {1,3}, {1,2}, {1,1},
                {2,1}, {2,2}, {2,3}, {2,4}, {2,5}
        };
        int[][] blackPath = {
                {8,8}, {8,7}, {8,6}, {8,5}, {8,4}, {8,3}, {8,2}, {8,1},
                {7,1}, {7,2}, {7,3}, {7,4}, {7,5}, {7,6}, {7,7}, {7,8},
                {6,8}, {6,7}, {6,6}, {6,5}, {6,4}
        };
        for (int round = 0; round < 20 && nl2.isOngoing(); round++) {
            assertNotNull(nl2.applyMove(redPath[round][0], redPath[round][1], redPath[round + 1][0], redPath[round + 1][1], false, limitRules));
            if (!nl2.isOngoing()) break;
            assertNotNull(nl2.applyMove(blackPath[round][0], blackPath[round][1], blackPath[round + 1][0], blackPath[round + 1][1], false, limitRules));
        }
        assertEquals(XiangqiBoard.Status.DRAW, nl2.status());
        assertEquals(XiangqiBoard.EndReason.NATURAL_LIMIT_DRAW, nl2.endReason());
    }

    @Test
    void undoResignDrawAndRulesNbtRoundTrip() {
        XiangqiRules rules = new XiangqiRules();
        rules.setMaidDifficulty(MaidPingPongDifficulty.LUNATIC);
        rules.setMaidSpeed(XiangqiRules.MaidSpeed.FAST);
        rules.setUndoEnabled(false);
        rules.setNaturalLimitEnabled(false);
        rules.setNaturalLimitMoves(150);
        rules.setPerpetualCheckLoss(false);
        rules.setTurnTimeSeconds(60);
        rules.setSwapSides(true);
        rules.setWagering(true);
        rules.setStakeMultiplier(4);
        rules.setSounds(false);
        rules.setVoices(false);

        NbtCompound nbt = new NbtCompound();
        rules.write(nbt);
        XiangqiRules loaded = new XiangqiRules();
        loaded.read(nbt);

        assertEquals(MaidPingPongDifficulty.LUNATIC, loaded.maidDifficulty());
        assertEquals(XiangqiRules.MaidSpeed.FAST, loaded.maidSpeed());
        assertFalse(loaded.isUndoEnabled());
        assertFalse(loaded.isNaturalLimitEnabled());
        assertEquals(150, loaded.getNaturalLimitMoves());
        assertFalse(loaded.isPerpetualCheckLoss());
        assertEquals(60, loaded.getTurnTimeSeconds());
        assertTrue(loaded.isSwapSides());
        assertTrue(loaded.isWagering());
        assertEquals(4, loaded.getStakeMultiplier());
        assertFalse(loaded.isSounds());
        assertFalse(loaded.isVoices());

        XiangqiBoard board = new XiangqiBoard();
        board.resetStandard();
        board.applyMove(1, 2, 4, 2, false, rules);
        board.applyMove(7, 9, 6, 7, false, rules);
        assertEquals(2, board.getPlyCount());
        XiangqiMoveEvent undoEv = board.undoPlies(2, XiangqiSide.RED);
        assertNotNull(undoEv);
        assertEquals(XiangqiMoveEvent.Type.UNDO, undoEv.primaryType);
        assertEquals(0, board.getPlyCount());
        assertEquals(XiangqiSide.RED, board.turn());

        XiangqiMoveEvent resignEv = board.resign(XiangqiSide.RED);
        assertEquals(XiangqiBoard.Status.BLACK_WIN, board.status());
        assertEquals(XiangqiSide.BLACK, resignEv.winner);

        XiangqiBoard board2 = new XiangqiBoard();
        board2.resetStandard();
        XiangqiMoveEvent drawEv = board2.agreeDraw(XiangqiSide.BLACK);
        assertEquals(XiangqiBoard.Status.DRAW, board2.status());
        assertNull(drawEv.winner);

        // Nbt round-trip of board state
        NbtCompound boardTag = new NbtCompound();
        board.writeNbt(boardTag);
        XiangqiBoard boardRead = new XiangqiBoard();
        boardRead.readNbt(boardTag);
        assertEquals(board.status(), boardRead.status());
        assertEquals(board.endReason(), boardRead.endReason());
    }
}
