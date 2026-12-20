package io.github.hiroaaaa.ballsports.core;

import io.github.hiroaaaa.ballsports.card.CardRules;
import io.github.hiroaaaa.ballsports.card.CardSeatMenu;
import io.github.hiroaaaa.ballsports.card.CardSeats;
import io.github.hiroaaaa.ballsports.card.CardSettingsMenu;
import io.github.hiroaaaa.ballsports.mahjong.core.ai.AIDifficulty;
import io.github.hiroaaaa.ballsports.mahjong.core.ai.HeuristicAI;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.GamePhase;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongGame;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongSeatAccess;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.SichuanRule;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerAction;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.MahjongWageringSession;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringMode;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongClientView;
import io.github.hiroaaaa.ballsports.xiangqi.ai.XiangqiAi;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiBoard;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiMoveEvent;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiRules;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiVoiceRouter;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiSeats;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiVault;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class AllMaidTabletopStartTest {

    @Test
    void mahjongAllFourMaidsStartAdvanceAndSpectatorViewAreSafe() {
        boolean[] occupied = new boolean[]{true, true, true, true};
        boolean[] allAi = new boolean[]{false, false, false, false};
        String[] names = new String[]{"Maid-E", "Maid-S", "Maid-W", "Maid-N"};

        assertTrue(MahjongSeatAccess.isAllFourMaids(occupied, allAi));
        assertTrue(MahjongSeatAccess.canStart(occupied, allAi, false, GamePhase.INIT));
        assertFalse(MahjongSeatAccess.isAllFourMaids(new boolean[]{true, true, true, false}, allAi));
        // Empty seats may now start directly with virtual AI fill.
        assertTrue(MahjongSeatAccess.canStart(new boolean[]{true, true, true, false}, allAi, false, GamePhase.INIT));
        assertTrue(MahjongSeatAccess.canStart(new boolean[]{false, false, false, false}, allAi, false, GamePhase.INIT));

        MahjongWageringSession wager = new MahjongWageringSession();
        wager.beginMatch(allAi, MahjongWageringSession.DEFAULT_TARGET_HANDS);
        assertFalse(wager.isMatchActive());
        assertEquals(WageringMode.NONE, wager.getMode());

        MahjongGame game = new MahjongGame(new SichuanRule());
        game.startRound(new Random(42L), 0, 27, 0);
        HeuristicAI ai = new HeuristicAI();
        int steps = 0;
        while (!game.isRoundOver() && steps < 350) {
            GamePhase phase = game.getPhase();
            if (phase == GamePhase.EXCHANGE || phase == GamePhase.LACK_SELECTION) {
                for (int s = 0; s < 4; s++) {
                    if (!game.getLegalActionsForSeat(s).isEmpty()) {
                        assertTrue(game.applyAction(ai.decideAction(game, s, AIDifficulty.NORMAL)).isAccepted());
                        steps++;
                    }
                }
            } else if (phase == GamePhase.WAIT_ACTION) {
                for (int s = 0; s < 4; s++) {
                    if (game.isWaitingForAction(s)) {
                        assertTrue(game.applyAction(ai.decideAction(game, s, AIDifficulty.NORMAL)).isAccepted());
                        steps++;
                        break;
                    }
                }
            } else {
                int cur = game.getCurrentSeat();
                PlayerAction act = ai.decideAction(game, cur, AIDifficulty.NORMAL);
                assertTrue(game.applyAction(act).isAccepted());
                steps++;
            }

            MahjongClientView specView = MahjongClientView.fromGame(
                    BlockPos.ORIGIN, game, -1, 3, AIDifficulty.NORMAL.name(),
                    occupied, allAi, names);
            assertEquals(-1, specView.getViewerSeat());
            assertTrue(specView.isAllFourMaids());
            assertTrue(specView.getLegalActions().isEmpty());
        }
        assertTrue(game.isRoundOver(), "4-AI Mahjong hand should finish within 350 steps");

        // Force reset back to INIT keeps table safe
        MahjongGame reset = new MahjongGame(new SichuanRule());
        assertEquals(GamePhase.INIT, reset.getPhase());
        assertTrue(MahjongSeatAccess.canStart(occupied, allAi, false, reset.getPhase()));
    }

    @Test
    void xiangqiAllMaidMatchStartMovesVoicesAndZeroEscrowWorkCleanly() {
        UUID[] owners = new UUID[2];
        UUID[] maids = new UUID[]{UUID.randomUUID(), UUID.randomUUID()};
        UUID spectator = UUID.randomUUID();
        XiangqiSeats seats = new XiangqiSeats();

        assertTrue(XiangqiSeats.canStartAllMaids(owners, maids));
        assertTrue(seats.canStart(spectator, -1, false, owners, maids, 0));

        XiangqiBoard board = new XiangqiBoard();
        board.resetStandard();
        XiangqiRules rules = new XiangqiRules();
        Random rng = new Random(77L);

        XiangqiVoiceRouter.Selection startVoice = XiangqiVoiceRouter.route(
                XiangqiMoveEvent.simple(XiangqiMoveEvent.Type.START, board.turn(), null, "start"), true, true);
        assertNotNull(startVoice);

        for (int ply = 0; ply < 10 && board.isOngoing(); ply++) {
            XiangqiAi.SearchResult move = XiangqiAi.search(board, rules.maidDifficulty(), rng);
            assertNotNull(move);
            XiangqiMoveEvent ev = board.applyMove(move.fromCol, move.fromRow, move.toCol, move.toRow, move.goodMove, rules);
            assertNotNull(ev);
            XiangqiVoiceRouter.route(ev, true, true);
        }

        XiangqiVault vault = new XiangqiVault();
        assertTrue(vault.start(0));
        Map<UUID, Integer> finishClaims = vault.finish(owners, null);
        assertTrue(finishClaims.isEmpty());
        assertFalse(vault.locked());

        XiangqiVault abortVault = new XiangqiVault();
        assertTrue(abortVault.start(0));
        assertTrue(abortVault.refund().isEmpty());
        assertFalse(abortVault.locked());
    }

    @Test
    void permissionIsolationBlocksBystandersWheneverAHumanIsSeated() {
        UUID host = UUID.randomUUID();
        UUID guest = UUID.randomUUID();
        UUID bystander = UUID.randomUUID();

        // 1. CardSeats + CardSeatMenu (CardRules defaults to UNO, 4 seats)
        CardRules uno = new CardRules();
        UUID[] cOwners = new UUID[8];
        UUID[] cMaids = new UUID[]{UUID.randomUUID(), UUID.randomUUID(), null, null, null, null, null, null};
        CardSeats cSeats = new CardSeats();

        // 0 humans -> nearby spectator controls cleanly
        assertTrue(cSeats.canSpectatorControl(bystander, -1, cOwners, 4));
        assertTrue(cSeats.canStart(bystander, -1, false, uno, cOwners, cMaids, 0));
        assertTrue(cSeats.canStop(bystander, -1, true, cOwners, 4, false));
        assertEquals(CardSeats.OpResult.MOVED, cSeats.validate(bystander, -1, false, 4, 0, 2, cOwners, cMaids));
        assertEquals(CardSeats.OpResult.SWAPPED, cSeats.validate(bystander, -1, false, 4, 0, 1, cOwners, cMaids));
        assertEquals(CardSeats.RemoveResult.REMOVED, cSeats.validateRemove(bystander, -1, false, 4, 1, cOwners, cMaids));

        CardSeatMenu menu = new CardSeatMenu();
        menu.toggle(true);
        CardSettingsMenu.Rect panel = menu.panelRect(10, 10, 400, 300, 4, true);
        CardSettingsMenu.Rect r0 = menu.rowRect(panel, 4, 0);
        assertEquals(CardSeatMenu.Outcome.SELECT_SOURCE,
                menu.handleClick(r0.x + 4, r0.y + 4, 0, panel, null, 4, -1, true, false, new boolean[]{true, true, false, false}).outcome);
        assertTrue(menu.canRemove(4, -1, true, false, new boolean[]{true, true, false, false}));

        // >= 1 human seated -> bystander strictly denied; seated guest cannot start/kick; host succeeds
        cOwners[2] = host;
        cOwners[3] = guest;
        cSeats.recordJoin(host);
        cSeats.recordJoin(guest);
        cSeats.reconcile(cOwners, 4, 0);
        assertFalse(cSeats.canSpectatorControl(bystander, -1, cOwners, 4));
        assertFalse(cSeats.canStart(bystander, -1, false, uno, cOwners, cMaids, (1 << 2) | (1 << 3)));
        assertFalse(cSeats.canStop(bystander, -1, true, cOwners, 4, false));
        assertFalse(cSeats.canStart(guest, 3, false, uno, cOwners, cMaids, (1 << 2) | (1 << 3)));
        assertTrue(cSeats.canStart(host, 2, false, uno, cOwners, cMaids, (1 << 2) | (1 << 3)));
        assertEquals(CardSeats.OpResult.REJECT_NOT_SEATED, cSeats.validate(bystander, -1, false, 4, 0, 1, cOwners, cMaids));
        assertEquals(CardSeats.RemoveResult.REJECT_NOT_SEATED, cSeats.validateRemove(bystander, -1, false, 4, 0, cOwners, cMaids));

        // 2. MahjongSeatAccess
        boolean[] mOcc = new boolean[]{true, true, true, true};
        boolean[] mAllAi = new boolean[]{false, false, false, false};
        assertTrue(MahjongSeatAccess.canControlTable(bystander, -1, null, false, true, mOcc, mAllAi));
        assertFalse(MahjongSeatAccess.canControlTable(bystander, -1, null, false, false, mOcc, mAllAi));

        boolean[] mOneHuman = new boolean[]{true, false, false, false};
        assertFalse(MahjongSeatAccess.canControlTable(bystander, -1, host, false, true, mOcc, mOneHuman));
        assertTrue(MahjongSeatAccess.canControlTable(bystander, -1, host, true, false, mOcc, mOneHuman));
        assertFalse(MahjongSeatAccess.canControlTable(guest, 1, host, false, true, mOcc, mOneHuman));
        assertTrue(MahjongSeatAccess.canControlTable(host, 0, host, false, true, mOcc, mOneHuman));

        // 3. XiangqiSeats
        UUID[] xOwners = new UUID[2];
        UUID[] xMaids = new UUID[]{UUID.randomUUID(), UUID.randomUUID()};
        XiangqiSeats xSeats = new XiangqiSeats();
        assertTrue(xSeats.canSpectatorControl(bystander, -1, xOwners));
        assertEquals(XiangqiSeats.OpResult.SWAPPED, xSeats.validateSwap(bystander, -1, false, 0, 1, xOwners, xMaids));
        assertEquals(XiangqiSeats.RemoveResult.REMOVED, xSeats.validateRemove(bystander, -1, false, 0, xOwners, xMaids));
        assertTrue(xSeats.canStop(bystander, -1, true, xOwners, false));

        xOwners[0] = host;
        xMaids[0] = null;
        xSeats.recordJoin(0, host);
        xSeats.reconcile(xOwners, 0);
        assertFalse(xSeats.canSpectatorControl(bystander, -1, xOwners));
        assertFalse(xSeats.canStart(bystander, -1, false, xOwners, xMaids, 1));
        assertFalse(xSeats.canStop(bystander, -1, true, xOwners, false));
        assertTrue(xSeats.canStart(host, 0, false, xOwners, xMaids, 1));
        assertEquals(XiangqiSeats.RemoveResult.REJECT_NOT_HOST, xSeats.validateRemove(bystander, -1, false, 1, xOwners, xMaids));
    }
}
