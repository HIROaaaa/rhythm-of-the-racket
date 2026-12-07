package io.github.hiroaaaa.ballsports.mahjong;

import io.github.hiroaaaa.ballsports.mahjong.core.ai.AIDifficulty;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.GamePhase;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.GameResult;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongGame;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRuleSettings;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.HongKongRule;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.RiichiRule;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.SichuanRule;
import io.github.hiroaaaa.ballsports.mahjong.core.model.ActionType;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerAction;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerHand;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 纯 Java 自定义麻将桌规则设置测试（MahjongRuleSettings）：
 * 1. 定庄规则：掷骰定庄 (DICE_ROLL) vs 上局和牌者/头跳连庄 (WINNER_DEALER)；
 * 2. 四川血战换三张开关：关闭时直接进入定缺阶段；
 * 3. 听牌换听开关：关闭时允许摸切与同听换张，但禁止改听或拆听；日麻立直始终强制锁牌。
 */
class MahjongRuleSettingsTest {

    @Test
    void testDealerRuleDiceRollAlwaysFollowsDiceSum() {
        MahjongRuleSettings settings = MahjongRuleSettings.defaults()
            .withDealerRule(MahjongRuleSettings.DealerRule.DICE_ROLL);

        GameResult winBySeat2 = new GameResult(
            GamePhase.AGARI,
            "ron",
            Collections.singletonList(new GameResult.WinRecord(2, 0, false, 0, 2, 30, 2000, Collections.<String>emptyList())),
            new int[]{-2000, 0, 2000, 0},
            new int[]{23000, 25000, 27000, 25000},
            Collections.<String>emptyList()
        );

        assertEquals(1, settings.resolveNextDealerSeat(true, 0, 6, null));
        // diceSum = 5 -> (5 - 1) & 3 = 0，不受上局 2 号位胡牌影响
        assertEquals(0, settings.resolveNextDealerSeat(false, 2, 5, winBySeat2));
        assertEquals(0, settings.resolveNextHonba(false, 2, 0, 1, winBySeat2));
    }

    @Test
    void testDealerRuleWinnerDealerAndMultiRonAndRyukyokuHonba() {
        MahjongRuleSettings settings = MahjongRuleSettings.defaults()
            .withDealerRule(MahjongRuleSettings.DealerRule.WINNER_DEALER);

        // 首局无上局结果，按骰点之和定庄（diceSum = 7 -> seat 2）
        assertEquals(2, settings.resolveNextDealerSeat(true, 0, 7, null));
        assertEquals(0, settings.resolveNextHonba(true, 0, 2, 0, null));

        // 一炮多响时：head-bump 逆时针头跳第一位（WinRecord index 0 = 座位 3）成为下一局庄家
        GameResult multiRon = new GameResult(
            GamePhase.AGARI,
            "double_ron",
            Arrays.asList(
                new GameResult.WinRecord(3, 1, false, 4, 2, 30, 2000, Collections.<String>emptyList()),
                new GameResult.WinRecord(0, 1, false, 4, 1, 30, 1000, Collections.<String>emptyList())
            ),
            new int[]{1000, -3000, 0, 2000},
            new int[]{26000, 22000, 25000, 27000},
            Collections.<String>emptyList()
        );
        assertEquals(3, settings.resolveNextDealerSeat(false, 2, 12, multiRon));
        assertEquals(0, settings.resolveNextHonba(false, 2, 3, 2, multiRon));

        // 若原庄家（座位 3）自己自摸或胡牌连庄，则保留庄位且本场 +1
        GameResult dealerWon = new GameResult(
            GamePhase.AGARI,
            "tsumo",
            Collections.singletonList(new GameResult.WinRecord(3, -1, true, 0, 3, 30, 4000, Collections.<String>emptyList())),
            new int[]{-2000, -2000, -2000, 6000},
            new int[]{23000, 23000, 23000, 31000},
            Collections.<String>emptyList()
        );
        assertEquals(3, settings.resolveNextDealerSeat(false, 3, 2, dealerWon));
        assertEquals(3, settings.resolveNextHonba(false, 3, 3, 2, dealerWon));

        // 荒庄流局保留当前庄家且本场 +1
        GameResult ryukyoku = new GameResult(
            GamePhase.RYUKYOKU,
            "draw",
            Collections.<GameResult.WinRecord>emptyList(),
            new int[]{0, 0, 0, 0},
            new int[]{25000, 25000, 25000, 25000},
            Collections.<String>emptyList()
        );
        assertEquals(3, settings.resolveNextDealerSeat(false, 3, 9, ryukyoku));
        assertEquals(4, settings.resolveNextHonba(false, 3, 3, 3, ryukyoku));
    }

    @Test
    void testSichuanExchangeTilesSwitchControlsInitialPhase() {
        MahjongGame withExchange = new MahjongGame(
            new SichuanRule(),
            MahjongRuleSettings.defaults().withSichuanExchangeTiles(true)
        );
        withExchange.startRound(new Random(101L), 0, 27, 0);
        assertEquals(GamePhase.EXCHANGE, withExchange.getPhase());

        MahjongGame noExchange = new MahjongGame(
            new SichuanRule(),
            MahjongRuleSettings.defaults().withSichuanExchangeTiles(false)
        );
        noExchange.startRound(new Random(101L), 0, 27, 0);
        assertEquals(GamePhase.LACK_SELECTION, noExchange.getPhase());
    }

    @Test
    void testAllowTenpaiChangeFreeVsLockedInHongKongRule() {
        // 用香港清章 0 番起和构造 13 张单钓混一色听牌：
        // 1m 1m 1m, 2m 3m 4m, 5m 6m 7m, 9m 9m 9m, 27(东) —— 听 27(东)
        // 若摸入非相关单张 28(南)：
        // - 摸切 28(南) 保持听 27(东)（任何设置均允许）
        // - 打出 27(东) 改听或拆听（若打 27 则变成 28 单钓，听牌从 [27] 变为 [28]）
        // - 打出 1m(0) 会拆掉刻子使听牌改变/失听
        MahjongGame game = new MahjongGame(
            new HongKongRule(),
            MahjongRuleSettings.defaults().withHkMinFan(0).withAllowTenpaiChange(true)
        );
        game.startRound(new Random(77L), 0, 27, 0);
        game.applyAction(PlayerAction.draw(0));

        PlayerHand h0 = game.getHand(0);
        h0.clear();
        int[] base13 = {0, 0, 0, 1, 2, 3, 4, 5, 6, 8, 8, 8, 27};
        for (int t : base13) {
            h0.addClosedTile(t);
        }
        h0.setDrawnTile(28); // 南风

        // 允许换听时：摸切 28、改单钓打出 27、或打出 0 均允许
        assertTrue(game.canDiscardTile(0, 28));
        assertTrue(game.canDiscardTile(0, 27));
        assertTrue(game.canDiscardTile(0, 0));

        // 切换为「禁止换听」但尚未报听锁定前：玩家仍可跳过报听自由手打改听或拆听
        game.setRuleSettings(game.getRuleSettings().withAllowTenpaiChange(false));
        assertFalse(game.isTenpaiLocked(0));
        assertTrue(game.canDiscardTile(0, 28));
        assertTrue(game.canDiscardTile(0, 27));
        assertTrue(game.canDiscardTile(0, 0));

        // 玩家确认报听打出 27(东) 锁定听牌（此时手中为 111234567999m + 28(南)，听 [28]）
        assertTrue(game.applyLockedTenpaiDiscard(0, 27).isAccepted());
        assertTrue(game.isTenpaiLocked(0));
        // 回退至座位 0 下次摸牌 29(西) 的出牌状态校验锁定行为
        for (int s = 1; s <= 3; s++) {
            if (game.getPhase() == GamePhase.WAIT_ACTION) {
                game.applyAction(PlayerAction.pass(s));
            }
        }
        // 给座位 0 人工推进到下一个自己出牌摸入 29(西) 的弃牌回合
        while (!(game.getPhase() == GamePhase.DISCARD && game.getCurrentSeat() == 0) && !game.isRoundOver()) {
            int cs = game.getCurrentSeat();
            if (game.getPhase() == GamePhase.WAIT_ACTION) {
                for (int s = 0; s < 4; s++) {
                    if (!game.getLegalActionsForSeat(s).isEmpty()) {
                        game.applyAction(PlayerAction.pass(s));
                    }
                }
            } else if (game.getPhase() == GamePhase.DRAW) {
                game.applyAction(PlayerAction.draw(cs));
            } else if (game.getPhase() == GamePhase.DISCARD) {
                int drawn = game.getHand(cs).getDrawnTile();
                game.applyAction(PlayerAction.discard(cs, drawn >= 0 ? drawn : 27));
            }
        }
        assertEquals(GamePhase.DISCARD, game.getPhase());
        assertEquals(0, game.getCurrentSeat());
        int prevDrawn = h0.getDrawnTile();
        if (prevDrawn >= 0) {
            h0.setDrawnTile(-1);
        }
        h0.setDrawnTile(29); // 西风

        // 已经锁听后：摸切 29 保持原听牌 [28]，必须允许；打出 28 换听或 0 拆听，必须禁止
        assertTrue(game.canDiscardTile(0, 29));
        assertFalse(game.canDiscardTile(0, 28));
        assertFalse(game.canDiscardTile(0, 0));

        boolean legalHas29 = false;
        boolean legalHas28 = false;
        for (PlayerAction a : game.getLegalActionsForSeat(0)) {
            if (a.getType() == ActionType.DISCARD && a.getTile() == 29) {
                legalHas29 = true;
            }
            if (a.getType() == ActionType.DISCARD && a.getTile() == 28) {
                legalHas28 = true;
            }
        }
        assertTrue(legalHas29);
        assertFalse(legalHas28);

        // 若规则切回「允许换听」，非立直座位立即恢复可自由换听
        game.setRuleSettings(game.getRuleSettings().withAllowTenpaiChange(true));
        assertTrue(game.canDiscardTile(0, 28));
    }

    @Test
    void testMuteMaidVoiceAndSpectatorHideDefaultsAndCopy() {
        MahjongRuleSettings def = MahjongRuleSettings.defaults();
        assertTrue(def.isMuteMaidVoice(), "Default muteMaidVoice must be true (maid original voice off by default)");
        assertFalse(def.isHideHandsFromSpectators(), "Default hideHandsFromSpectators must be false");

        MahjongRuleSettings unmuted = def.withMuteMaidVoice(false);
        assertFalse(unmuted.isMuteMaidVoice());
        assertTrue(def.isMuteMaidVoice());
        assertFalse(def.equals(unmuted));
        assertEquals(unmuted, unmuted.withAiDifficulty(AIDifficulty.NORMAL));
        assertEquals(unmuted.hashCode(), unmuted.withHkMinFan(3).hashCode());

        MahjongRuleSettings hiddenSpec = def.withHideHandsFromSpectators(true);
        assertTrue(hiddenSpec.isHideHandsFromSpectators());
        assertFalse(def.isHideHandsFromSpectators());
        assertFalse(def.equals(hiddenSpec));
    }

    @Test
    void testRiichiAlwaysLocksHandEvenWhenTenpaiChangeIsEnabled() {
        MahjongGame game = new MahjongGame(
            new RiichiRule(),
            MahjongRuleSettings.defaults().withAllowTenpaiChange(true).withAiDifficulty(AIDifficulty.HARD)
        );
        game.startRound(new Random(99L), 0, 27, 0);
        game.applyAction(PlayerAction.draw(0));

        PlayerHand h0 = game.getHand(0);
        h0.clear();
        int[] base13 = {0, 0, 0, 1, 2, 3, 4, 5, 6, 8, 8, 8, 27};
        for (int t : base13) {
            h0.addClosedTile(t);
        }
        h0.setDrawnTile(28);
        game.setRiichiForTest(0, true);

        // 日麻立直宣言后，即便 allowTenpaiChange=true 也只能摸切 28
        assertTrue(game.canDiscardTile(0, 28));
        assertFalse(game.canDiscardTile(0, 27));
        assertFalse(game.canDiscardTile(0, 0));
    }

    @Test
    void testAiActionSpeedPercentScalingAndClamp() {
        MahjongRuleSettings def = MahjongRuleSettings.defaults();
        assertEquals(100, def.getAiActionSpeedPercent());
        assertEquals(25, MahjongRuleSettings.clampAiActionSpeedPercent(5));
        assertEquals(400, MahjongRuleSettings.clampAiActionSpeedPercent(900));

        assertEquals(10, MahjongRuleSettings.scaleAiDelayTicks(10, 100));
        assertEquals(40, MahjongRuleSettings.scaleAiDelayTicks(10, 25));
        assertEquals(3, MahjongRuleSettings.scaleAiDelayTicks(10, 400));
        assertEquals(2, MahjongRuleSettings.scaleAiDelayTicks(4, 400));
        assertEquals(16, MahjongRuleSettings.scaleAiDelayTicks(4, 25));

        MahjongRuleSettings fast = def.withAiActionSpeedPercent(300);
        assertEquals(300, fast.getAiActionSpeedPercent());
        assertFalse(def.equals(fast));
    }
}
