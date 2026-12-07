package io.github.hiroaaaa.ballsports.mahjong;

import io.github.hiroaaaa.ballsports.mahjong.core.algo.AgariHelper;
import io.github.hiroaaaa.ballsports.mahjong.core.model.Meld;
import io.github.hiroaaaa.ballsports.mahjong.core.model.MeldType;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerHand;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgariHelperTest {

    private static int[] countsOf(int... tiles) {
        int[] c = new int[34];
        for (int t : tiles) {
            c[t]++;
        }
        return c;
    }

    @Test
    void testStandardWinAndDecompositions() {
        // 111222333万 444条 55饼 -> 标准型且存在多组拆解
        int[] c = countsOf(0, 0, 0, 1, 1, 1, 2, 2, 2, 12, 12, 12, 22, 22);
        assertTrue(AgariHelper.isStandardWin(c, 0));
        List<AgariHelper.WinDecomposition> decs = AgariHelper.findAllDecompositions(
            c, 0, false, false, false, false);
        assertEquals(2, decs.size());
        for (AgariHelper.WinDecomposition dec : decs) {
            assertEquals(4, dec.getClosedGroups().size());
            assertEquals(22, dec.getPairTile());
        }
    }

    @Test
    void testSevenPairsStrictAndQuad() {
        // 严格七对
        int[] strict = countsOf(0, 0, 2, 2, 4, 4, 9, 9, 11, 11, 18, 18, 27, 27);
        assertTrue(AgariHelper.isSevenPairs(strict, 0));
        assertTrue(AgariHelper.isSevenPairs(strict, 0, false));

        // 龙七对（含四张相同牌）
        int[] quad = countsOf(0, 0, 0, 0, 4, 4, 9, 9, 11, 11, 18, 18, 27, 27);
        assertFalse(AgariHelper.isSevenPairs(quad, 0, false));
        assertTrue(AgariHelper.isSevenPairs(quad, 0, true));

        // 副露状态禁止胡七对
        assertFalse(AgariHelper.isSevenPairs(countsOf(0, 0, 2, 2, 4, 4, 9, 9, 11, 11, 27), 1, true));
    }

    @Test
    void testThirteenOrphans() {
        int[] kokushi = countsOf(0, 0, 8, 9, 17, 18, 26, 27, 28, 29, 30, 31, 32, 33);
        assertTrue(AgariHelper.isThirteenOrphans(kokushi, 0));
        // 含非幺九牌失败
        int[] bad = countsOf(0, 1, 8, 9, 17, 18, 26, 27, 28, 29, 30, 31, 32, 33);
        assertFalse(AgariHelper.isThirteenOrphans(bad, 0));
        // 副露失败
        assertFalse(AgariHelper.isThirteenOrphans(kokushi, 1));
    }

    @Test
    void testAllUnrelatedAndSevenStars() {
        // 全不靠: 147万 + 258条 + 369饼 + 东南西北中 (3+3+3+5 = 14)
        int[] qbk = countsOf(0, 3, 6, 10, 13, 16, 20, 23, 26, 27, 28, 29, 30, 31);
        assertTrue(AgariHelper.isAllUnrelated(qbk, 0));
        // 七星不靠: 147万 + 25条 + 36饼 + 东南西北中发白 (3+2+2+7 = 14)
        int[] sevenStars = countsOf(0, 3, 6, 10, 13, 20, 23, 27, 28, 29, 30, 31, 32, 33);
        assertTrue(AgariHelper.isAllUnrelated(sevenStars, 0));
        // 同花色混合不同序列 (1万+2万) 应失败
        int[] invalid = countsOf(0, 1, 6, 10, 13, 16, 20, 23, 26, 27, 28, 29, 30, 31);
        assertFalse(AgariHelper.isAllUnrelated(invalid, 0));
    }

    @Test
    void testRejectsFakeWinsAndMeldMixing() {
        // 陷阱 1：3 组孤立四张 + 1 对 = 14 张少面子假胡（原 C++ 会误判通过）
        int[] threeQuadsOnePair = countsOf(0, 0, 0, 0, 3, 3, 3, 3, 6, 6, 6, 6, 27, 27);
        assertFalse(AgariHelper.isStandardWin(threeQuadsOnePair, 0));
        assertFalse(AgariHelper.canWin(threeQuadsOnePair, 0, true, false, true, true));

        // 陷阱 2：副露隔离测试 —— 碰了二万，暗牌为 一万 三万 + 其他 3 副面子，绝不能把碰牌拆进一二三万
        PlayerHand hand = new PlayerHand();
        hand.addMeld(new Meld(MeldType.PENG, Arrays.asList(1, 1, 1), 1));
        int[] closed = {0, 2, 9, 10, 11, 18, 19, 20, 27, 27, 27}; // 11 张，含 1W 3W + 3 面子 (9+2=11? wait 1+1+3+3+3=11)
        for (int t : closed) {
            hand.addClosedTile(t);
        }
        assertFalse(AgariHelper.canWin(hand, true, true, true, true));

        // 陷阱 3：缺雀头（12 张或 13 张或 4 面子无对子）
        int[] noPair = countsOf(0, 1, 2, 9, 10, 11, 18, 19, 20, 27, 27, 27, 31);
        assertFalse(AgariHelper.isStandardWin(noPair, 0));
    }
}
