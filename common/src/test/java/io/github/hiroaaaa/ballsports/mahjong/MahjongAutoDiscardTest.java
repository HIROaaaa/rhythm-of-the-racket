package io.github.hiroaaaa.ballsports.mahjong;

import io.github.hiroaaaa.ballsports.mahjong.core.ai.AIDifficulty;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.GamePhase;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongGame;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRule;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRuleSettings;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.HongKongRule;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.McrRule;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.RiichiRule;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.SichuanRule;
import io.github.hiroaaaa.ballsports.mahjong.core.model.ActionType;
import io.github.hiroaaaa.ballsports.mahjong.core.model.Meld;
import io.github.hiroaaaa.ballsports.mahjong.core.model.MeldType;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerAction;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerHand;
import io.github.hiroaaaa.ballsports.mahjong.core.model.TileSuit;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 全模式（四川 / 立直 / 国标 / 香港）听牌/立直后自动出牌单元测试：
 * 覆盖开启前置校验、摸切维持听牌、自摸优先于开杠、WAIT_ACTION 遇胡自动荣和/否则过牌、
 * 非可换听模式下他家胡牌立即终止、四川血战可换听模式继续及新局清零。
 */
class MahjongAutoDiscardTest {

    private static void forceDrawnTile(PlayerHand hand, int tileId) {
        hand.setDrawnTile(-1);
        hand.setDrawnTile(tileId);
    }

    private static void setupTenpaiForMode(MahjongGame game, MahjongRule rule, int seat) {
        PlayerHand h = game.getHand(seat);
        h.clear();
        if ("sichuan".equals(rule.getRuleId())) {
            // 定缺条子，手里 111m 345m 678m 999m 2p -> 单钓 2p (19)，摸打 1m(0) 仅能碰/杠而不能胡
            for (int t : new int[]{0, 0, 0, 2, 3, 4, 5, 6, 7, 8, 8, 8, 19}) {
                h.addClosedTile(t);
            }
        } else if ("guobiao".equals(rule.getRuleId())) {
            // 混一色 + 役牌等足 8 番：PENG 中(31), 111m(0,0,0), 234m(1,2,3), 789m(6,7,8), 5p(22)?
            // Better: 混一色万+中(31): PENG 31(31x3), 123m, 456m, 789m, 22m -> waits 2m? No, 13 tiles total = 3 meld + 10 closed:
            // PENG 31, closed: 111m(0x3), 345m(2,3,4), 78m(6,7), 99m(8,8) -> waits 6m(5) or 9m(8), 混一色+碰碰? No sequence breaks 碰碰.
            // Pure 清一色(24 fan >= 8 fan): 111m(0,0,0), 234m(1,2,3), 567m(4,5,6), 88m(7,7), 99m(8,8) -> waits 8m(7), 9m(8)
            for (int t : new int[]{0, 0, 0, 1, 2, 3, 4, 5, 6, 7, 7, 8, 8}) {
                h.addClosedTile(t);
            }
        } else if ("hk".equals(rule.getRuleId())) {
            // 香港清章 3 番起和：清一色万子 7 番，听 8m(7), 9m(8)
            for (int t : new int[]{0, 0, 0, 1, 2, 3, 4, 5, 6, 7, 7, 8, 8}) {
                h.addClosedTile(t);
            }
        } else {
            // 日麻：123m 456m 789m 23p 55s -> 听 14p (断幺 or 门前清自摸/平和/立直)
            for (int t : new int[]{0, 1, 2, 3, 4, 5, 6, 7, 8, 19, 20, 13, 13}) {
                h.addClosedTile(t);
            }
        }
    }

    private static void completeSichuanSetup(MahjongGame game) {
        if (game.getPhase() == GamePhase.EXCHANGE) {
            for (int s = 0; s < 4; s++) {
                assertTrue(game.applyAction(game.getLegalActionsForSeat(s).get(0)).isAccepted());
            }
        }
        if (game.getPhase() == GamePhase.LACK_SELECTION) {
            for (int s = 0; s < 4; s++) {
                assertTrue(game.applyAction(PlayerAction.selectLack(s, TileSuit.TIAO)).isAccepted());
            }
        }
    }

    @Test
    void testAllFourModesTsumogiriAutoTsumoAndAutoRonPassClaims() {
        MahjongRule[] rules = new MahjongRule[]{
            new SichuanRule(),
            new RiichiRule(),
            new McrRule(),
            new HongKongRule(3, 8)
        };

        for (MahjongRule rule : rules) {
            MahjongRuleSettings cfg = new MahjongRuleSettings(
                MahjongRuleSettings.DealerRule.WINNER_DEALER, true, 3, false, AIDifficulty.NORMAL);
            MahjongGame game = new MahjongGame(rule, cfg);
            game.startRound(new Random(2027L), 0, 27, 0);
            completeSichuanSetup(game);

            // 非听牌手牌拒绝开启自动出牌
            assertTrue(game.applyAction(PlayerAction.draw(0)).isAccepted());
            PlayerHand h0 = game.getHand(0);
            h0.clear();
            for (int t : new int[]{0, 2, 4, 6, 8, 18, 20, 22, 24, 26, 27, 28, 29}) {
                h0.addClosedTile(t);
            }
            h0.setDrawnTile(30);
            assertFalse(game.isAutoDiscardEligible(0), "Non-tenpai hand must not allow auto-discard in " + rule.getRuleId());
            assertFalse(game.setAutoDiscard(0, true).isAccepted());

            // 构造听牌并开启自动出牌
            setupTenpaiForMode(game, rule, 0);
            if (rule.supportsRiichi()) {
                game.setRiichiForTest(0, true);
            }
            assertTrue(game.isAutoDiscardEligible(0), "Tenpai hand must allow auto-discard in " + rule.getRuleId());
            assertTrue(game.setAutoDiscard(0, true).isAccepted());
            assertTrue(game.isAutoDiscard(0));

            // 1) 摸到非胡牌张（且即使手里恰好构成可暗杠四张，非胡时也摸切而不暗杠；优先检查摸切）
            int nonWinDraw = "sichuan".equals(rule.getRuleId()) ? 18 : 26; // 1p 或 9p，均非本副听牌张
            forceDrawnTile(h0, nonWinDraw);
            PlayerAction actTsumogiri = game.decideAutoDiscardAction(0);
            assertNotNull(actTsumogiri);
            assertEquals(ActionType.DISCARD, actTsumogiri.getType(), "Non-winning draw must tsumogiri in " + rule.getRuleId());
            assertEquals(nonWinDraw, actTsumogiri.getTile());
            assertTrue(game.applyAction(actTsumogiri).isAccepted());
            assertTrue(game.isTenpai(0), "Tsumogiri must preserve tenpai in " + rule.getRuleId());

            // 清掉 WAIT_ACTION 推到 seat 1 出牌
            while (game.getPhase() == GamePhase.WAIT_ACTION) {
                for (int s = 0; s < 4; s++) {
                    if (game.isWaitingForAction(s)) {
                        game.applyAction(PlayerAction.pass(s));
                    }
                }
            }
            assertEquals(GamePhase.DRAW, game.getPhase());
            assertEquals(1, game.getCurrentSeat());
            assertTrue(game.applyAction(PlayerAction.draw(1)).isAccepted());

            // 2) 若下家打出可碰但不可和的牌（比如 1m=0），自动出牌玩家在 WAIT_ACTION 中应自动 PASS
            PlayerHand h1 = game.getHand(1);
            h1.clear();
            for (int k = 0; k < 13; k++) {
                h1.addClosedTile(18 + (k % 9));
            }
            forceDrawnTile(h1, 0); // seat 0 holds three 1m(0) -> could MIN_GANG/PENG; in riichi, has no claim
            assertTrue(game.applyAction(PlayerAction.discard(1, 0)).isAccepted());
            if (game.getPhase() == GamePhase.WAIT_ACTION && game.isWaitingForAction(0)) {
                PlayerAction waitAct = game.decideAutoDiscardAction(0);
                assertNotNull(waitAct);
                assertEquals(ActionType.PASS, waitAct.getType(),
                    "Auto-discard player must auto-PASS non-winning claims to preserve tenpai in " + rule.getRuleId());
                assertTrue(game.applyAction(waitAct).isAccepted());
            }
            while (game.getPhase() == GamePhase.WAIT_ACTION) {
                for (int s = 0; s < 4; s++) {
                    if (game.isWaitingForAction(s)) {
                        game.applyAction(PlayerAction.pass(s));
                    }
                }
            }

            // 3) 若手里已有三张1m(0)，摸到第4张1m(0)虽可暗杠但非和牌，严禁盲目暗杠而应摸切；
            while (!(game.getPhase() == GamePhase.DRAW && game.getCurrentSeat() == 0)) {
                if (game.getPhase() == GamePhase.DRAW) {
                    game.applyAction(PlayerAction.draw(game.getCurrentSeat()));
                } else if (game.getPhase() == GamePhase.DISCARD) {
                    int cs = game.getCurrentSeat();
                    PlayerAction safeDiscard = null;
                    for (PlayerAction a : game.getLegalActionsForSeat(cs)) {
                        if (a.getType() == ActionType.DISCARD) {
                            safeDiscard = a;
                            break;
                        }
                    }
                    assertNotNull(safeDiscard);
                    assertTrue(game.applyAction(safeDiscard).isAccepted());
                } else if (game.getPhase() == GamePhase.WAIT_ACTION) {
                    for (int s = 0; s < 4; s++) {
                        if (game.isWaitingForAction(s)) game.applyAction(PlayerAction.pass(s));
                    }
                }
            }
            assertTrue(game.applyAction(PlayerAction.draw(0)).isAccepted());
            if (!rule.supportsRiichi()) {
                forceDrawnTile(h0, 0); // 4th 1m -> legal contains AN_GANG(0) + DISCARD(0) (not winning in our test shape unless 1m waits)
                PlayerAction kongCheck = game.decideAutoDiscardAction(0);
                assertNotNull(kongCheck);
                if (kongCheck.getType() != ActionType.HU) {
                    assertEquals(ActionType.DISCARD, kongCheck.getType(),
                        "Non-winning 4th tile must tsumogiri rather than blindly Kong in " + rule.getRuleId());
                    assertEquals(0, kongCheck.getTile());
                }
            }
            int winTile = ("sichuan".equals(rule.getRuleId())) ? 19 : (rule.supportsRiichi() ? 18 : 7); // 2p / 1p / 8m
            forceDrawnTile(h0, winTile);
            PlayerAction huAct = game.decideAutoDiscardAction(0);
            assertNotNull(huAct);
            assertEquals(ActionType.HU, huAct.getType(), "Auto-discard must auto-Tsumo on winning draw in " + rule.getRuleId());
            assertTrue(game.applyAction(huAct).isAccepted());
            assertFalse(game.isAutoDiscard(0), "Winning seat auto-discard must reset after winning in " + rule.getRuleId());
        }
    }

    @Test
    void testAutoRonOnOpponentDiscard() {
        MahjongGame game = new MahjongGame(new RiichiRule());
        game.startRound(new Random(3030L), 0, 27, 0);
        assertTrue(game.applyAction(PlayerAction.draw(0)).isAccepted());

        // Seat 2 in East 1 (seatWind = WEST=29) with PENG WEST + closed 789m 44p 77p + CHI 123s?
        PlayerHand h2 = game.getHand(2);
        h2.clear();
        h2.addMeld(new Meld(MeldType.PENG, Arrays.asList(1, 1, 1), 0, 1));
        h2.addMeld(new Meld(MeldType.PENG, Arrays.asList(29, 29, 29), 0, 29));
        for (int t : new int[]{6, 7, 8, 21, 21, 24, 24}) {
            h2.addClosedTile(t);
        }
        assertTrue(game.setAutoDiscard(2, true).isAccepted());

        forceDrawnTile(game.getHand(0), 24); // 7p
        assertTrue(game.applyAction(PlayerAction.discard(0, 24)).isAccepted());
        assertEquals(GamePhase.WAIT_ACTION, game.getPhase());
        assertTrue(game.isWaitingForAction(2));

        PlayerAction ron = game.decideAutoDiscardAction(2);
        assertNotNull(ron);
        assertEquals(ActionType.HU, ron.getType(), "Must auto-Ron when opponent discards winning tile even if PENG is also available");
        assertTrue(game.applyAction(ron).isAccepted());
        for (int s = 0; s < 4; s++) {
            if (game.isWaitingForAction(s)) game.applyAction(PlayerAction.pass(s));
        }
        assertEquals(GamePhase.AGARI, game.getPhase());
        for (int s = 0; s < 4; s++) {
            assertFalse(game.isAutoDiscard(s));
        }
    }

    @Test
    void testTerminationOnOtherPlayerWinAndBloodBattleRule() {
        // Case A: 四川血战但关闭「可换听模式」（allowTenpaiChange == false） -> 任意他家和牌立即关闭其余席位自动出牌
        MahjongRuleSettings lockedSichuan = new MahjongRuleSettings(
            MahjongRuleSettings.DealerRule.WINNER_DEALER, false, 3, false, AIDifficulty.NORMAL);
        MahjongGame gLocked = new MahjongGame(new SichuanRule(), lockedSichuan);
        gLocked.startRound(new Random(4040L), 0, 27, 0);
        completeSichuanSetup(gLocked);
        assertTrue(gLocked.applyAction(PlayerAction.draw(0)).isAccepted());

        setupTenpaiForMode(gLocked, gLocked.getRule(), 1);
        assertTrue(gLocked.setAutoDiscard(1, true).isAccepted());
        assertTrue(gLocked.isAutoDiscard(1));

        setupTenpaiForMode(gLocked, gLocked.getRule(), 0);
        gLocked.getHand(0).setDrawnTile(19); // 2p -> Tsumo!
        assertTrue(gLocked.applyAction(PlayerAction.hu(0)).isAccepted());
        assertEquals(GamePhase.DRAW, gLocked.getPhase());
        assertFalse(gLocked.isAutoDiscard(1),
            "With allowTenpaiChange=false, ANY other player win must immediately disable auto-discard");

        // Case B: 四川血战开启「可换听模式」（allowTenpaiChange == true） -> 血战继续期间本家保持自动出牌直到本家胡或本局终了
        MahjongRuleSettings openSichuan = new MahjongRuleSettings(
            MahjongRuleSettings.DealerRule.WINNER_DEALER, true, 3, false, AIDifficulty.NORMAL);
        MahjongGame gOpen = new MahjongGame(new SichuanRule(), openSichuan);
        gOpen.startRound(new Random(5050L), 0, 27, 0);
        completeSichuanSetup(gOpen);
        assertTrue(gOpen.applyAction(PlayerAction.draw(0)).isAccepted());

        setupTenpaiForMode(gOpen, gOpen.getRule(), 1);
        assertTrue(gOpen.setAutoDiscard(1, true).isAccepted());
        assertTrue(gOpen.isAutoDiscard(1));

        setupTenpaiForMode(gOpen, gOpen.getRule(), 0);
        gOpen.getHand(0).setDrawnTile(19); // seat 0 Tsumo
        assertTrue(gOpen.applyAction(PlayerAction.hu(0)).isAccepted());
        assertEquals(GamePhase.DRAW, gOpen.getPhase());
        assertTrue(gOpen.isAutoDiscard(1),
            "With Sichuan blood-battle + allowTenpaiChange=true, active tenpai seat keeps auto-discard while battle continues");

        // 下一位也胡了，只剩 < 2 家时本局结束，也清空（或下一位1自己胡时清空）
        assertTrue(gOpen.applyAction(PlayerAction.draw(1)).isAccepted());
        forceDrawnTile(gOpen.getHand(1), 19);
        assertEquals(ActionType.HU, gOpen.decideAutoDiscardAction(1).getType());
        assertTrue(gOpen.applyAction(PlayerAction.hu(1)).isAccepted());
        assertFalse(gOpen.isAutoDiscard(1));

        // 下一局开始必须彻底无残留
        gOpen.startRound(new Random(5051L), 1, 27, 0);
        for (int s = 0; s < 4; s++) {
            assertFalse(gOpen.isAutoDiscard(s));
        }
    }

    @Test
    void testSpiritRiichiAutoDiscardAndSafetyInterrupts() {
        MahjongGame game = new MahjongGame(new RiichiRule(true));
        game.skills().select(0, io.github.hiroaaaa.ballsports.mahjong.core.skill.MahjongSkill.SPIRIT_SAFEGUARD);
        game.skills().select(1, io.github.hiroaaaa.ballsports.mahjong.core.skill.MahjongSkill.CLEAR_MIRROR);
        game.skills().select(2, io.github.hiroaaaa.ballsports.mahjong.core.skill.MahjongSkill.CLEAR_MIRROR);
        game.skills().select(3, io.github.hiroaaaa.ballsports.mahjong.core.skill.MahjongSkill.CLEAR_MIRROR);
        game.startRound(new Random(6060L), 0, 27, 0);
        assertTrue(game.applyAction(PlayerAction.draw(0)).isAccepted());

        // 1) Declaring Riichi in Spirit Riichi automatically enables auto-tsumokiri once accepted.
        PlayerHand h0 = game.getHand(0);
        h0.clear();
        for (int t : new int[]{0, 1, 2, 3, 4, 5, 6, 7, 8, 19, 20, 13, 13}) {
            h0.addClosedTile(t);
        }
        forceDrawnTile(h0, 26); // discard 9p(26) -> waits on 1p(18) / 4p(21)
        assertTrue(game.applyAction(PlayerAction.riichi(0, 26)).isAccepted());
        while (game.getPhase() == GamePhase.WAIT_ACTION) {
            for (int s = 0; s < 4; s++) if (game.isWaitingForAction(s)) game.applyAction(PlayerAction.pass(s));
        }
        assertTrue(game.isRiichi(0));
        assertTrue(game.isAutoDiscard(0), "Spirit Riichi declaration must automatically enable auto-discard");

        // Advance to seat 0 draw -> non-winning tile auto-tsumogiris preserving tenpai.
        while (!(game.getPhase() == GamePhase.DRAW && game.getCurrentSeat() == 0)) {
            if (game.getPhase() == GamePhase.DRAW) game.applyAction(PlayerAction.draw(game.getCurrentSeat()));
            else if (game.getPhase() == GamePhase.DISCARD) {
                int cs = game.getCurrentSeat();
                for (PlayerAction a : game.getLegalActionsForSeat(cs)) {
                    if (a.getType() == ActionType.DISCARD) {
                        assertTrue(game.applyAction(a).isAccepted());
                        break;
                    }
                }
            } else if (game.getPhase() == GamePhase.WAIT_ACTION) {
                for (int s = 0; s < 4; s++) if (game.isWaitingForAction(s)) game.applyAction(PlayerAction.pass(s));
            }
        }
        assertTrue(game.applyAction(PlayerAction.draw(0)).isAccepted());
        int safeDraw = 25; // 8p (not a win tile)
        forceDrawnTile(h0, safeDraw);
        PlayerAction autoCut = game.decideAutoDiscardAction(0);
        assertNotNull(autoCut);
        assertEquals(ActionType.DISCARD, autoCut.getType());
        assertEquals(safeDraw, autoCut.getTile());

        // 2) Tsumo draw MUST immediately pause (return null) instead of auto-playing HU.
        forceDrawnTile(h0, 18); // 1p -> Tsumo
        assertEquals(null, game.decideAutoDiscardAction(0), "Spirit Riichi auto-discard must pause on Tsumo");

        // 3) Concealed Kong (AN_GANG) opportunity MUST pause (return null).
        h0.clear();
        for (int t : new int[]{0, 0, 0, 3, 4, 5, 6, 7, 8, 19, 20, 13, 13}) {
            h0.addClosedTile(t);
        }
        forceDrawnTile(h0, 0); // 4th 1m -> AN_GANG legal
        assertEquals(null, game.decideAutoDiscardAction(0), "Spirit Riichi auto-discard must pause on AN_GANG");

        // 4) Opponent winning discard (Ron) MUST pause (return null) in WAIT_ACTION.
        assertTrue(game.applyAction(PlayerAction.discard(0, 0)).isAccepted());
        while (game.getPhase() == GamePhase.WAIT_ACTION) {
            for (int s = 0; s < 4; s++) if (game.isWaitingForAction(s)) game.applyAction(PlayerAction.pass(s));
        }
        assertTrue(game.applyAction(PlayerAction.draw(1)).isAccepted());
        h0.clear();
        for (int t : new int[]{0, 1, 2, 3, 4, 5, 6, 7, 8, 19, 20, 13, 13}) {
            h0.addClosedTile(t);
        }
        forceDrawnTile(game.getHand(1), 18); // 1p
        assertTrue(game.applyAction(PlayerAction.discard(1, 18)).isAccepted());
        if (game.getPhase() == GamePhase.WAIT_ACTION && game.isWaitingForAction(0)) {
            assertEquals(null, game.decideAutoDiscardAction(0), "Spirit Riichi auto-discard must pause on Ron");
        }

        // 5) Spirit Safeguard deal-in danger warning MUST immediately pause (return null).
        MahjongGame gWarn = new MahjongGame(new RiichiRule(true));
        gWarn.skills().select(0, io.github.hiroaaaa.ballsports.mahjong.core.skill.MahjongSkill.SPIRIT_SAFEGUARD);
        for (int s = 1; s < 4; s++) gWarn.skills().select(s, io.github.hiroaaaa.ballsports.mahjong.core.skill.MahjongSkill.CLEAR_MIRROR);
        gWarn.startRound(new Random(7070L), 0, 27, 0);
        assertTrue(gWarn.applyAction(PlayerAction.draw(0)).isAccepted());
        gWarn.getHand(1).clear();
        for (int t : new int[]{1, 2, 3, 4, 5, 6, 10, 11, 12, 13, 14, 15, 18}) {
            gWarn.getHand(1).addClosedTile(t);
        }
        gWarn.setRiichiForTest(1, true);
        // Damaten seat 0 holding dangerous 1p(18) with tenpai shape & auto-discard enabled:
        gWarn.getHand(0).clear();
        for (int t : new int[]{0, 1, 2, 3, 4, 5, 6, 7, 8, 19, 20, 13, 13}) {
            gWarn.getHand(0).addClosedTile(t);
        }
        gWarn.getHand(0).setDrawnTile(18);
        assertTrue(gWarn.setAutoDiscard(0, true).isAccepted());
        gWarn.skills().onDiscardPhaseStart(0, 1);
        assertTrue((gWarn.skills().dangerMask(0) & (1L << 18)) != 0L);
        assertEquals(null, gWarn.decideAutoDiscardAction(0),
                "Spirit Riichi auto-discard must immediately pause on Spirit Safeguard deal-in warning");

        // 6) Activating a skill immediately clears auto-discard and keeps score+pot conserved.
        gWarn.skills().onAfterDiscard(0, 18); // clear warning for clean activation check
        assertTrue(gWarn.setAutoDiscard(0, true).isAccepted());
        assertTrue(gWarn.tryActivateSkill(0, -1, -1, -1));
        assertFalse(gWarn.isAutoDiscard(0));
        assertEquals(4 * gWarn.getRule().getInitialScore(),
                Arrays.stream(gWarn.getScoresCopy()).sum() + gWarn.getPot());
    }
}
