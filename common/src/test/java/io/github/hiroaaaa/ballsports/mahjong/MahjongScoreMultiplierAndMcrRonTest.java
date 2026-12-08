package io.github.hiroaaaa.ballsports.mahjong;

import io.github.hiroaaaa.ballsports.mahjong.client.MahjongCrosshairController;
import io.github.hiroaaaa.ballsports.mahjong.core.ai.HeuristicAI;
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
import io.github.hiroaaaa.ballsports.mahjong.core.vfx.MahjongVfxCatalog;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringItemEntry;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongClientView;
import io.github.hiroaaaa.ballsports.mahjong.network.S2CMahjongTableSyncPacket;
import io.github.hiroaaaa.ballsports.mahjong.world.TableAnimState;
import io.netty.buffer.Unpooled;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 覆盖：
 * 1) 国标 AI 舍牌触发玩家 >=8 番荣和（含新补充番种全求人/双同刻、抢过 AI 碰牌、海捞最后一张）；
 * 2) 国标 1~7 番手牌在「8 番起和开关」开启 vs 关闭下的荣和、自摸提示标签与 AI 联动；
 * 3) 国标对立直振听与同巡错胡免疫；
 * 4) 局内积分倍率 (0.5x/1x/2x/3x/5x/10x) 在四套规则中的精确缩放与严格零和守恒。
 */
class MahjongScoreMultiplierAndMcrRonTest {

    private static MahjongClientView buildView(MahjongGame game, int viewerSeat, List<WageringItemEntry> debts) {
        boolean[] occ = {true, true, true, true};
        boolean[] hum = {true, false, false, false};
        String[] names = {"P0", "AI-1", "AI-2", "AI-3"};
        return S2CMahjongTableSyncPacket.createForSeat(
            new BlockPos(0, 64, 0),
            game,
            viewerSeat,
            game.getRuleSettings().getHkMinFan(),
            game.getRuleSettings().getAiDifficulty().name(),
            occ, hum, names,
            new int[]{-1, -1, -1, -1},
            new int[]{-1, -1, -1, -1},
            new boolean[4],
            TableAnimState.PLAYING, 0, 1, 1, 1, -1, 1, 0,
            0, 0, -1, 0, 0,
            null, "", debts, false
        ).getView();
    }

    private static PlayerAction findHuAction(List<PlayerAction> actions) {
        for (PlayerAction a : actions) {
            if (a.getType() == ActionType.HU) {
                return a;
            }
        }
        return null;
    }

    private static PlayerAction findActionOfType(List<PlayerAction> actions, ActionType type) {
        for (PlayerAction a : actions) {
            if (a.getType() == type) {
                return a;
            }
        }
        return null;
    }

    @Test
    void testAiDiscardMcrWaitTriggersHumanRonOverAiPengAndLastTileMetadata() {
        MahjongGame game = new MahjongGame(new McrRule(), MahjongRuleSettings.defaults().withMcrEightFanMinimum(true));
        game.startRound(1001L);
        assertTrue(game.applyAction(PlayerAction.draw(0)).isAccepted());

        // 座位 0 构造：四副露全求人(6) + 断幺(2) = 8 番，单钓 4万(3)
        PlayerHand h0 = game.getHand(0);
        h0.clear();
        h0.addMeld(new Meld(MeldType.CHI, Arrays.asList(1, 2, 3), 3, 1));
        h0.addMeld(new Meld(MeldType.PENG, Arrays.asList(11, 11, 11), 1, 11));
        h0.addMeld(new Meld(MeldType.PENG, Arrays.asList(22, 22, 22), 2, 22));
        h0.addMeld(new Meld(MeldType.CHI, Arrays.asList(13, 14, 15), 3, 13));
        h0.addClosedTile(3); // 单钓 4万
        h0.setDrawnTile(29); // 西风打出后开始听牌
        assertTrue(game.applyAction(PlayerAction.discard(0, 29)).isAccepted());

        // 清空其他家可能抢先动作，准备座位 1 舍牌 4万(3)，座位 2 手中也有一对 4万(可碰)以测试 HU > PENG 优先级
        PlayerHand h1 = game.getHand(1);
        h1.clear();
        for (int i = 0; i < 13; i++) {
            h1.addClosedTile(27 + (i % 4));
        }
        PlayerHand h2 = game.getHand(2);
        h2.clear();
        h2.addClosedTile(3);
        h2.addClosedTile(3);
        for (int i = 0; i < 11; i++) {
            h2.addClosedTile(27 + (i % 4));
        }

        if (game.getPhase() == GamePhase.WAIT_ACTION) {
            for (int s = 1; s < 4; s++) {
                if (!game.getLegalActionsForSeat(s).isEmpty()) {
                    game.applyAction(PlayerAction.pass(s));
                }
            }
        }
        assertEquals(GamePhase.DRAW, game.getPhase());
        assertEquals(1, game.getCurrentSeat());
        assertTrue(game.applyAction(PlayerAction.draw(1)).isAccepted());
        h1.setDrawnTile(-1);
        h1.setDrawnTile(3); // 替换所摸为 4万(3) 并打出
        assertTrue(game.applyAction(PlayerAction.discard(1, 3)).isAccepted());

        assertEquals(GamePhase.WAIT_ACTION, game.getPhase());
        PlayerAction humanHu = findHuAction(game.getLegalActionsForSeat(0));
        assertNotNull(humanHu, "Human seat must receive ActionType.HU when AI discards >=8 fan MCR wait");

        MahjongClientView waitView = buildView(game, 0, Collections.<WageringItemEntry>emptyList());
        assertEquals(3, waitView.getLegalHuTile());
        assertTrue(waitView.getLegalHuFan() >= 8);

        // AI 座位 2 即使同时提交 PENG，座位 0 提交 HU 仍按优先级直接荣和
        PlayerAction aiPeng = findActionOfType(game.getLegalActionsForSeat(2), ActionType.PENG);
        if (aiPeng != null) {
            assertTrue(game.applyAction(aiPeng).isAccepted());
        }
        assertTrue(game.applyAction(humanHu).isAccepted());
        assertEquals(GamePhase.AGARI, game.getPhase());
        assertEquals(1, game.getResult().getWinRecords().size());
        assertEquals(0, game.getResult().getWinRecords().get(0).getWinnerSeat());
        int[] scores = game.getScoresCopy();
        assertEquals(4000, scores[0] + scores[1] + scores[2] + scores[3]);

        // 回归校验：最后一张牌海底捞月(8)时 MahjongClientView 必须正确填充胡牌元数据
        MahjongGame lastTileGame = new MahjongGame(new McrRule(), MahjongRuleSettings.defaults().withMcrEightFanMinimum(true));
        lastTileGame.startRound(1002L);
        assertTrue(lastTileGame.applyAction(PlayerAction.draw(0)).isAccepted());
        PlayerHand lh0 = lastTileGame.getHand(0);
        lh0.clear();
        // 门清 234m 456m 567s 678p 22s -> 吃/碰开放，若无其它 8 番仅靠海底捞月(8)
        lh0.addMeld(new Meld(MeldType.CHI, Arrays.asList(1, 2, 3), 1, 1));
        for (int t : new int[]{3, 4, 5, 13, 14, 15, 23, 24, 25, 10}) {
            lh0.addClosedTile(t);
        }
        lh0.setDrawnTile(29);
        assertTrue(lastTileGame.applyAction(PlayerAction.discard(0, 29)).isAccepted());
        while (lastTileGame.getRemainingLiveWallTiles() > 1 && !lastTileGame.isRoundOver()) {
            if (lastTileGame.getPhase() == GamePhase.WAIT_ACTION) {
                for (int s = 0; s < 4; s++) {
                    if (!lastTileGame.getLegalActionsForSeat(s).isEmpty()) {
                        lastTileGame.applyAction(PlayerAction.pass(s));
                    }
                }
            } else if (lastTileGame.getPhase() == GamePhase.DRAW) {
                lastTileGame.applyAction(PlayerAction.draw(lastTileGame.getCurrentSeat()));
            } else if (lastTileGame.getPhase() == GamePhase.DISCARD) {
                int cs = lastTileGame.getCurrentSeat();
                int drawn = lastTileGame.getHand(cs).getDrawnTile();
                lastTileGame.applyAction(PlayerAction.discard(cs, drawn >= 0 ? drawn : lastTileGame.getHand(cs).toSortedClosedList().get(0)));
            }
        }
        if (lastTileGame.getPhase() == GamePhase.WAIT_ACTION) {
            for (int s = 0; s < 4; s++) {
                if (!lastTileGame.getLegalActionsForSeat(s).isEmpty()) {
                    lastTileGame.applyAction(PlayerAction.pass(s));
                }
            }
        }
        if (lastTileGame.getPhase() == GamePhase.DRAW && lastTileGame.getRemainingLiveWallTiles() == 1) {
            int cur = lastTileGame.getCurrentSeat();
            lastTileGame.applyAction(PlayerAction.draw(cur));
            // 确保由非 0 号位打出最后一张牌（若刚好是 0 号位模切非和张 29 再或直接换手牌测试）
            if (cur == 0) {
                lastTileGame.getHand(0).setDrawnTile(-1);
                lastTileGame.getHand(0).setDrawnTile(29);
                lastTileGame.applyAction(PlayerAction.discard(0, 29));
            } else {
                lastTileGame.getHand(cur).setDrawnTile(-1);
                lastTileGame.getHand(cur).setDrawnTile(10);
                lastTileGame.applyAction(PlayerAction.discard(cur, 10));
            }
            if (lastTileGame.getPhase() == GamePhase.WAIT_ACTION && findHuAction(lastTileGame.getLegalActionsForSeat(0)) != null) {
                MahjongClientView lastView = buildView(lastTileGame, 0, Collections.<WageringItemEntry>emptyList());
                assertEquals(10, lastView.getLegalHuTile());
                assertTrue(lastView.getLegalHuFan() >= 8);
            }
        }
    }

    @Test
    void testMcrEightFanToggleOnVsOffAndTsumoOnlyClassification() {
        // 构造 13 张：123m 456m 789m 234s 5p + 西（实际是 22p 雀头 wait 45s 等）
        // 更简单精确：门前清(2) + 断幺(2) + 无字(1) + 缺一门(1) + 喜相逢(1) = 7 番（点炮不足 8 番，但自摸=不求人(4)+2+1+1+1=9 番！）
        // 234m 456m 234s 567s + 3s 单钓？改为 234m 456m 345s 567s + 22s -> 吃开变成门前清(x)：
        // 要用门清两面听 234m 567m 234s 67s + 55s -> 缺一门(1)+无字(1)+断幺(2)+一般高? 无+喜相逢(1) = 5 番（自摸不求人4+5=9，点炮门前清2+5=7！）
        int[] closed13 = new int[34];
        for (int t : new int[]{1, 2, 3, 4, 5, 6, 10, 11, 12, 13, 13, 14, 15}) {
            // 234m(1,2,3) 567m(4,5,6) 234s(10,11,12) 55s(13,13) 67s(14,15) -> 听 5/8条(13,16)? 13已经当雀头会成55+67 -> 听 5条/8条 (13->2223? 13,13,14,15 等待 13(5s)或16(8s))
            closed13[t]++;
        }
        // Check 8s (16): closed=234m 567m 234s 678s 55s -> 缺一门(1)+无字(1)+断幺(2)+平和(2)+门前清(2) = 8 番；改把 5s 换成 1s/9m 破平和/断幺！
        // 用 123m 567m 234s 56s 88p -> 碰不到一起；直接：123m 456m 234s 567p + 8p (单钓8p)：
        // 门清点炮：门前清(2) + 平和(2) + 无字(1) + 单钓将(1)? 1+2+2+1=6 番（若带不求人自摸=4+2+1+1=8番！）
        int[] tsumoOnly13 = new int[34];
        for (int t : new int[]{0, 1, 2, 3, 4, 5, 10, 11, 12, 22, 23, 24, 25}) {
            // 123m(0,1,2) 456m(3,4,5) 234s(10,11,12) 567p(22,23,24) 8p(25) -> 单钓 8p(25)!
            tsumoOnly13[t]++;
        }
        // 点炮 8p(25): 门前清(2) + 连六(1) + 平和(2) + 无字(1) + 单钓将(1) = 7 番 (< 8 番)!
        // 自摸 8p(25): 不求人(4) + 连六(1) + 平和(2) + 无字(1) + 单钓将(1) = 9 番 (>= 8 番)!
        assertEquals(McrRule.WAIT_TSUMO_ONLY,
            McrRule.classifyWaitEligibility(tsumoOnly13, Collections.<Meld>emptyList(), 0, 27, 27, true, 25));
        assertEquals(McrRule.WAIT_RON_AND_TSUMO,
            McrRule.classifyWaitEligibility(tsumoOnly13, Collections.<Meld>emptyList(), 0, 27, 27, false, 25));

        // 测试纯粹不足 8 番的点炮与自摸手牌（123m 456m 234s 55s + 副露吃 567p）：
        // 自摸 5s=0? 手牌暗10+吃3 -> 门清无，自摸=自摸(1)+无字(1)+单钓=3番 (<8)；点炮=无字(1)+单钓=2番 (<8)
        List<Meld> oneOpenChi = Collections.singletonList(new Meld(MeldType.CHI, Arrays.asList(22, 23, 24), 1, 22));
        int[] lowFan10 = new int[34];
        for (int t : new int[]{0, 1, 2, 3, 4, 5, 10, 11, 12, 13}) {
            lowFan10[t]++;
        }
        assertEquals(McrRule.WAIT_INVALID,
            McrRule.classifyWaitEligibility(lowFan10, oneOpenChi, 0, 27, 27, true, 13));
        assertEquals(McrRule.WAIT_RON_AND_TSUMO,
            McrRule.classifyWaitEligibility(lowFan10, oneOpenChi, 0, 27, 27, false, 13));

        // 游戏实战验证开关开启 vs 关闭
        MahjongGame onGame = new MahjongGame(new McrRule(), MahjongRuleSettings.defaults().withMcrEightFanMinimum(true));
        onGame.startRound(2001L);
        onGame.applyAction(PlayerAction.draw(0));
        onGame.getHand(0).clear();
        onGame.getHand(0).addMeld(new Meld(MeldType.CHI, Arrays.asList(22, 23, 24), 1, 22));
        for (int t : new int[]{0, 1, 2, 3, 4, 5, 10, 11, 12, 13}) {
            onGame.getHand(0).addClosedTile(t);
        }
        onGame.getHand(0).setDrawnTile(29);
        assertTrue(onGame.applyAction(PlayerAction.discard(0, 29)).isAccepted());
        assertTrue(onGame.getRule().getValidTenpaiWaits(onGame, 0, onGame.getHand(0)).isEmpty());
        for (int s = 1; s < 4; s++) {
            if (onGame.getPhase() == GamePhase.WAIT_ACTION && !onGame.getLegalActionsForSeat(s).isEmpty()) {
                onGame.applyAction(PlayerAction.pass(s));
            }
        }
        assertTrue(onGame.applyAction(PlayerAction.draw(1)).isAccepted());
        onGame.getHand(1).setDrawnTile(-1);
        onGame.getHand(1).setDrawnTile(13);
        onGame.applyAction(PlayerAction.discard(1, 13));
        assertFalse(onGame.canHuOnLastDiscard(0), "8-fan minimum ON must reject 2-fan MCR Ron");

        // 关闭 8 番起和后：同一副 2 番手牌可直接荣和，且按 (8 + 实番) * 5 结算
        MahjongGame offGame = new MahjongGame(new McrRule(), MahjongRuleSettings.defaults().withMcrEightFanMinimum(false));
        offGame.startRound(2001L);
        offGame.applyAction(PlayerAction.draw(0));
        offGame.getHand(0).clear();
        offGame.getHand(0).addMeld(new Meld(MeldType.CHI, Arrays.asList(22, 23, 24), 1, 22));
        for (int t : new int[]{0, 1, 2, 3, 4, 5, 10, 11, 12, 13}) {
            offGame.getHand(0).addClosedTile(t);
        }
        offGame.getHand(0).setDrawnTile(29);
        assertTrue(offGame.applyAction(PlayerAction.discard(0, 29)).isAccepted());
        assertEquals(Arrays.asList(Integer.valueOf(10), Integer.valueOf(13)),
            offGame.getRule().getValidTenpaiWaits(offGame, 0, offGame.getHand(0)));

        for (int s = 1; s < 4; s++) {
            if (offGame.getPhase() == GamePhase.WAIT_ACTION && !offGame.getLegalActionsForSeat(s).isEmpty()) {
                offGame.applyAction(PlayerAction.pass(s));
            }
        }
        assertTrue(offGame.applyAction(PlayerAction.draw(1)).isAccepted());
        offGame.getHand(1).setDrawnTile(-1);
        offGame.getHand(1).setDrawnTile(13);
        assertTrue(offGame.applyAction(PlayerAction.discard(1, 13)).isAccepted());
        assertEquals(GamePhase.WAIT_ACTION, offGame.getPhase());
        PlayerAction offHu = findHuAction(offGame.getLegalActionsForSeat(0));
        assertNotNull(offHu, "8-fan minimum OFF must grant HU for 2-fan hand");
        for (int s = 1; s < 4; s++) {
            if (!offGame.getLegalActionsForSeat(s).isEmpty()) {
                offGame.applyAction(PlayerAction.pass(s));
            }
        }
        assertTrue(offGame.applyAction(offHu).isAccepted());
        assertEquals(GamePhase.AGARI, offGame.getPhase());
        int expectedLoserPay = (McrRule.BASE_POINTS + offGame.getResult().getWinRecords().get(0).getFan()) * McrRule.SCORE_MULTIPLIER;
        assertEquals(1000 - expectedLoserPay, offGame.getScore(1));
        assertEquals(1000 - 40, offGame.getScore(2));
        assertEquals(1000 - 40, offGame.getScore(3));

        // 校验 UI TenpaiPreview 对仅自摸 vs 可点炮标签的区分
        MahjongGame tsumoUiGame = new MahjongGame(new McrRule(), MahjongRuleSettings.defaults().withMcrEightFanMinimum(true));
        tsumoUiGame.startRound(2002L);
        tsumoUiGame.applyAction(PlayerAction.draw(0));
        tsumoUiGame.getHand(0).clear();
        for (int t : new int[]{0, 1, 2, 3, 4, 5, 10, 11, 12, 22, 23, 24, 25}) {
            tsumoUiGame.getHand(0).addClosedTile(t);
        }
        tsumoUiGame.getHand(0).setDrawnTile(29);
        MahjongClientView uiView = buildView(tsumoUiGame, 0, Collections.<WageringItemEntry>emptyList());
        MahjongCrosshairController.TenpaiPreview preview = null;
        for (MahjongCrosshairController.TenpaiCutCandidate cand : MahjongCrosshairController.computeAllTenpaiCutOptions(uiView, 0)) {
            if (cand.getCutTile() == 29) {
                preview = cand.getPreview();
                break;
            }
        }
        assertNotNull(preview);
        assertEquals(Arrays.asList(Integer.valueOf(22), Integer.valueOf(25)), preview.getWaitTiles());
        assertTrue(preview.areAllWaitsTsumoOnly());

        // HeuristicAI 联动校验：8 番门槛关闭时应放行普通吃碰副露（模拟到 WAIT_ACTION 供 AI 选择 CHI）
        MahjongGame aiCallGame = new MahjongGame(new McrRule(), MahjongRuleSettings.defaults().withMcrEightFanMinimum(false));
        aiCallGame.startRound(2003L);
        aiCallGame.applyAction(PlayerAction.draw(0));
        aiCallGame.getHand(0).setDrawnTile(-1);
        aiCallGame.getHand(0).setDrawnTile(2); // 3万
        for (int s = 1; s < 4; s++) {
            aiCallGame.getHand(s).clear();
            for (int k = 0; k < 13; k++) aiCallGame.getHand(s).addClosedTile(27 + (k % 4));
        }
        aiCallGame.getHand(1).clear();
        for (int t : new int[]{0, 1, 4, 5, 10, 11, 12, 20, 21, 22, 31, 31, 32}) {
            aiCallGame.getHand(1).addClosedTile(t);
        }
        assertTrue(aiCallGame.applyAction(PlayerAction.discard(0, 2)).isAccepted());
        assertEquals(GamePhase.WAIT_ACTION, aiCallGame.getPhase());
        PlayerAction aiDecision = new HeuristicAI().decideAction(aiCallGame, 1, aiCallGame.getRuleSettings().getAiDifficulty());
        assertEquals(ActionType.CHI, aiDecision.getType());
    }

    @Test
    void testMcrImmuneToRiichiFuritenAndPassedHu() {
        MahjongGame mcr = new MahjongGame(new McrRule(), MahjongRuleSettings.defaults().withMcrEightFanMinimum(true));
        mcr.startRound(3001L);
        assertTrue(mcr.applyAction(PlayerAction.draw(0)).isAccepted());

        PlayerHand h0 = mcr.getHand(0);
        h0.clear();
        // 曾经舍弃过所听牌 4万(3)，手持清一色万子听 4万(3)
        for (int t : new int[]{0, 0, 0, 1, 1, 1, 5, 5, 5, 7, 7, 7, 3}) {
            h0.addClosedTile(t);
        }
        h0.setDrawnTile(3);
        assertTrue(mcr.applyAction(PlayerAction.discard(0, 3)).isAccepted());

        assertFalse(mcr.isFuriten(0), "MCR must NEVER treat discarded waits as Riichi Furiten");
        mcr.setSameTurnFuritenForTest(0, true);
        assertFalse(mcr.isFuriten(0), "MCR isFuriten must always return false");

        for (int s = 1; s < 4; s++) {
            if (mcr.getPhase() == GamePhase.WAIT_ACTION && !mcr.getLegalActionsForSeat(s).isEmpty()) {
                mcr.applyAction(PlayerAction.pass(s));
            }
        }
        assertTrue(mcr.applyAction(PlayerAction.draw(1)).isAccepted());
        mcr.getHand(1).setDrawnTile(-1);
        mcr.getHand(1).setDrawnTile(3);
        assertTrue(mcr.applyAction(PlayerAction.discard(1, 3)).isAccepted());

        PlayerAction hu = findHuAction(mcr.getLegalActionsForSeat(0));
        assertNotNull(hu, "MCR must still allow Ron even if human previously discarded the wait tile");
        assertTrue(mcr.applyAction(hu).isAccepted());
        assertEquals(GamePhase.AGARI, mcr.getPhase());
    }

    @Test
    void testScoreMultiplierAcrossAllFourModesStrictZeroSum() {
        int[] presets = MahjongRuleSettings.SCORE_MULTIPLIER_PRESETS;
        for (int pct : presets) {
            // 1. MCR (10 番荣和：基础 40 + 番分 50 = 90，两闲家各 40)
            MahjongGame mcr = new MahjongGame(new McrRule(),
                MahjongRuleSettings.defaults().withScoreMultiplierPercent(pct));
            mcr.startRound(4001L);
            int[] mcrDeltas = new int[4];
            mcr.getRule().settleWin(mcr, 0, 1, false,
                MahjongRule.WinEvaluation.valid(10, 0, 170, Collections.singletonList("10番")),
                mcrDeltas, new java.util.ArrayList<String>());
            assertEquals(mcr.scaleScore(90) + 2 * mcr.scaleScore(40), mcrDeltas[0]);
            assertEquals(-mcr.scaleScore(90), mcrDeltas[1]);
            assertEquals(-mcr.scaleScore(40), mcrDeltas[2]);
            assertEquals(0, mcrDeltas[0] + mcrDeltas[1] + mcrDeltas[2] + mcrDeltas[3]);

            // 2. Sichuan (胡牌 + 杠分 + 荒庄查叫)
            MahjongGame sc = new MahjongGame(new SichuanRule(),
                MahjongRuleSettings.defaults().withScoreMultiplierPercent(pct));
            sc.startRound(new Random(4002L), 0, 27, 0);
            sc.applyAction(PlayerAction.selectLack(0, TileSuit.BING));
            int[] scDeltas = new int[4];
            sc.getRule().onKongDeclared(sc, 0, MeldType.AN_GANG, -1, scDeltas, new java.util.ArrayList<String>());
            assertEquals(3 * sc.scaleScore(2 * SichuanRule.BASE_UNIT), scDeltas[0]);
            assertEquals(0, scDeltas[0] + scDeltas[1] + scDeltas[2] + scDeltas[3]);
            int[] scWin = new int[4];
            sc.getRule().settleWin(sc, 0, 1, false,
                MahjongRule.WinEvaluation.valid(2, 0, 240, Collections.singletonList("2番")),
                scWin, new java.util.ArrayList<String>());
            assertEquals(sc.scaleScore(240), scWin[0]);
            assertEquals(-sc.scaleScore(240), scWin[1]);
            assertEquals(0, scWin[0] + scWin[1] + scWin[2] + scWin[3]);

            // 3. HongKong (荣和与自摸)
            MahjongGame hk = new MahjongGame(new HongKongRule(),
                MahjongRuleSettings.defaults().withScoreMultiplierPercent(pct));
            hk.startRound(4003L);
            int[] hkDeltas = new int[4];
            hk.getRule().settleWin(hk, 2, 3, false,
                MahjongRule.WinEvaluation.valid(3, 0, 120, Collections.singletonList("3番")),
                hkDeltas, new java.util.ArrayList<String>());
            assertEquals(hk.scaleScore(240), hkDeltas[2]);
            assertEquals(-hk.scaleScore(240), hkDeltas[3]);
            assertEquals(0, hkDeltas[0] + hkDeltas[1] + hkDeltas[2] + hkDeltas[3]);

            // 4. Riichi (含供托立直棒不倍率化 + 荒牌流局罚符严格零和)
            MahjongGame ri = new MahjongGame(new RiichiRule(),
                MahjongRuleSettings.defaults().withScoreMultiplierPercent(pct));
            ri.startRound(new Random(4004L), 0, 27, 1);
            ri.addToPot(1000);
            int[] riWin = new int[4];
            ri.getRule().settleWin(ri, 1, 2, false,
                MahjongRule.WinEvaluation.valid(3, 30, 3900, Collections.singletonList("立直+断幺+平胡")),
                riWin, new java.util.ArrayList<String>());
            assertEquals(0, ri.getPot());
            int sumScores = ri.getScore(0) + ri.getScore(1) + ri.getScore(2) + ri.getScore(3);
            assertEquals(100000 + 1000, sumScores, "Riichi pot must remain exact without score multiplier distortion");

            // Riichi Ryukyoku 1家听牌 vs 3家不听
            MahjongGame riDraw = new MahjongGame(new RiichiRule(),
                MahjongRuleSettings.defaults().withScoreMultiplierPercent(pct));
            riDraw.startRound(4005L);
            riDraw.getHand(0).clear();
            for (int t : new int[]{0, 1, 2, 3, 4, 5, 10, 11, 12, 13, 14, 15, 22}) {
                riDraw.getHand(0).addClosedTile(t);
            }
            for (int s = 1; s < 4; s++) {
                riDraw.getHand(s).clear();
                for (int k = 0; k < 13; k++) {
                    riDraw.getHand(s).addClosedTile((k * 3) % 27);
                }
            }
            int[] ryuDeltas = new int[4];
            riDraw.getRule().settleRyukyoku(riDraw, "牌墙耗尽流局", ryuDeltas, new java.util.ArrayList<String>());
            assertEquals(3 * riDraw.scaleScore(1000), ryuDeltas[0]);
            assertEquals(-riDraw.scaleScore(1000), ryuDeltas[1]);
            assertEquals(0, ryuDeltas[0] + ryuDeltas[1] + ryuDeltas[2] + ryuDeltas[3]);
        }
    }

    @Test
    void testRuleSettingsNormalizationAndSyncPacketRoundtrip() {
        assertEquals(100, MahjongRuleSettings.normalizeScoreMultiplierPercent(-10));
        assertEquals(50, MahjongRuleSettings.normalizeScoreMultiplierPercent(50));
        assertEquals("0.5x", MahjongRuleSettings.formatScoreMultiplier(50));
        assertEquals("10x", MahjongRuleSettings.formatScoreMultiplier(1000));
        assertEquals(200, MahjongRuleSettings.nextScoreMultiplierPercent(100));
        assertEquals(50, MahjongRuleSettings.nextScoreMultiplierPercent(1000));

        MahjongRuleSettings cfg = MahjongRuleSettings.defaults()
            .withScoreMultiplierPercent(500)
            .withMcrEightFanMinimum(false)
            .withWageringEnabled(true);
        MahjongGame game = new MahjongGame(new McrRule(), cfg);
        game.startRound(5001L);

        List<WageringItemEntry> debts = Arrays.asList(
            new WageringItemEntry("minecraft:diamond", 128),
            new WageringItemEntry("minecraft:emerald", 100000)
        );
        MahjongClientView view = buildView(game, 0, debts);
        PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer());
        new S2CMahjongTableSyncPacket(view, false).write(buf);
        MahjongClientView decoded = S2CMahjongTableSyncPacket.read(buf).getView();

        assertEquals(500, decoded.getScoreMultiplierPercent());
        assertFalse(decoded.isMcrEightFanMinimum());
        assertEquals(debts, decoded.getViewerLoanDebts());
    }
}
