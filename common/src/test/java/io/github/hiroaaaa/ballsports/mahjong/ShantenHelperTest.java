package io.github.hiroaaaa.ballsports.mahjong;

import io.github.hiroaaaa.ballsports.mahjong.core.algo.ShantenHelper;
import io.github.hiroaaaa.ballsports.mahjong.core.algo.UkeireHelper;
import io.github.hiroaaaa.ballsports.mahjong.core.model.Meld;
import io.github.hiroaaaa.ballsports.mahjong.core.model.MeldType;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerHand;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShantenHelperTest {

    private static int[] countsOf(int... tiles) {
        int[] c = new int[34];
        for (int t : tiles) {
            c[t]++;
        }
        return c;
    }

    @Test
    void testStandardShantenPrecision() {
        // 14 张已和牌 (-1): 123万 456万 789万 123条 55饼
        int[] won = countsOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 22, 22);
        assertEquals(-1, ShantenHelper.calculateShanten(won, 0, true, true));

        // 13 张听牌 (0): 123万 456万 789万 12条 55饼 -> 听 3条(11)
        int[] tenpai = countsOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 22, 22);
        assertEquals(0, ShantenHelper.calculateShanten(tenpai, 0, true, true));

        // 13 张一向听 (1): 123万 456万 78万 12条 55饼 9饼
        int[] oneShanten = countsOf(0, 1, 2, 3, 4, 5, 6, 7, 9, 10, 22, 22, 26);
        assertEquals(1, ShantenHelper.calculateShanten(oneShanten, 0, true, true));

        // 13 张二向听 (2): 123万 45万 79万 12条 55饼 东 南
        int[] twoShanten = countsOf(0, 1, 2, 3, 4, 6, 8, 9, 10, 22, 22, 27, 28);
        assertEquals(2, ShantenHelper.calculateShanten(twoShanten, 0, true, true));
    }

    @Test
    void testSpecialShantenSevenPairsAndKokushi() {
        // 七对子 0 向听 (6对 + 1单)
        int[] chiitoi0 = countsOf(0, 0, 2, 2, 4, 4, 9, 9, 11, 11, 18, 18, 27);
        assertEquals(0, ShantenHelper.calculateSevenPairsShanten(chiitoi0, false));

        // 严格七对 1 向听 (1个4张 + 4个对子 + 2个单张 = 14张)
        int[] chiitoiQuad = countsOf(0, 0, 0, 0, 2, 2, 4, 4, 9, 9, 11, 11, 18, 27);
        assertEquals(1, ShantenHelper.calculateSevenPairsShanten(chiitoiQuad, false));

        // 国士无双 0 向听 (13种幺九全齐 13张)
        int[] kokushi13Wait = countsOf(0, 8, 9, 17, 18, 26, 27, 28, 29, 30, 31, 32, 33);
        assertEquals(0, ShantenHelper.calculateThirteenOrphansShanten(kokushi13Wait));

        // 国士无双 1 向听 (11种 + 1对 + 1非幺九)
        int[] kokushi1 = countsOf(0, 0, 8, 9, 17, 18, 26, 27, 28, 29, 30, 31, 4);
        assertEquals(1, ShantenHelper.calculateThirteenOrphansShanten(kokushi1));
    }

    @Test
    void testUkeireAndDrawnTileInclusion() {
        // 碰出一副 2万 后，暗牌 123条 45678饼 55万 (10张) -> 三面听 3饼(20), 6饼(23), 9饼(26)
        PlayerHand hand = new PlayerHand();
        hand.addMeld(new Meld(MeldType.PENG, Arrays.asList(1, 1, 1), 2));
        for (int t : new int[]{9, 10, 11, 21, 22, 23, 24, 25, 4, 4}) {
            hand.addClosedTile(t);
        }
        List<Integer> waits = UkeireHelper.findTenpaiWaits(hand, false, false, false, false, true);
        assertEquals(3, waits.size());
        assertTrue(waits.contains(20));
        assertTrue(waits.contains(23));
        assertTrue(waits.contains(26));

        int[] visible = hand.getClosedCountsCopy();
        visible[23] += 2; // 场外再现 2 张 6饼
        UkeireHelper.UkeireResult uk = UkeireHelper.calculateUkeire(
            hand.getClosedCountsCopy(), hand.getMeldCount(), visible, false, false, false, true);
        assertEquals(0, uk.getShanten());
        // 3饼剩 4 张，6饼剩 4-1-2=1 张，9饼剩 4 张 -> 共 9 张
        assertEquals(9, uk.getTotalRemainingCopies());

        // 验证 drawnTile 纳入点听判定（原 C++ 点听牌漏洞回归）
        PlayerHand notYetTenpai = new PlayerHand();
        // 13 张：123万 456万 789万 111条 9饼 (13张其实已经听9饼)，改为：123万 456万 789万 12条 5万 9饼 (1一向听)
        for (int t : new int[]{0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 4, 26}) {
            notYetTenpai.addClosedTile(t);
        }
        assertFalse(UkeireHelper.canTenpaiAfterAnyDiscard(notYetTenpai, false, false, false));
        // 摸入第 2 张 5万(4) 后，打出 9饼(26) 即可听 3条(11) / 5万? 形成 12条 + 55万 对子听牌！
        notYetTenpai.setDrawnTile(4);
        assertTrue(UkeireHelper.canTenpaiAfterAnyDiscard(notYetTenpai, false, false, false));
    }
}
