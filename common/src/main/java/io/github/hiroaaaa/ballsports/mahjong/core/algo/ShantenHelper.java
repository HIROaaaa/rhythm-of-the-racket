package io.github.hiroaaaa.ballsports.mahjong.core.algo;

import io.github.hiroaaaa.ballsports.mahjong.core.model.MahjongTile;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerHand;

import java.util.Arrays;

/**
 * 麻将向听数（Shanten）计算器：
 * - 标准向听（8 - 2*面子 - 搭子/对子，严格遵守 4-meldCount 块数上限与无副露混入）
 * - 七对向听（支持严格七对与允许四归一的龙七对）
 * - 国士无双向听
 * 返回值：-1 表示已和牌，0 表示听牌，1 表示一向听，依此类推。
 */
public final class ShantenHelper {

    private ShantenHelper() {
    }

    public static int calculateShanten(PlayerHand hand,
                                       boolean allowSevenPairs,
                                       boolean allowQuadSevenPairs,
                                       boolean allowThirteenOrphans) {
        return calculateShanten(hand.getClosedWithDrawnCopy(), hand.getMeldCount(),
            allowSevenPairs, allowQuadSevenPairs, allowThirteenOrphans);
    }

    public static int calculateShanten(int[] closedCounts,
                                       int meldCount,
                                       boolean allowSevenPairs,
                                       boolean allowThirteenOrphans) {
        return calculateShanten(closedCounts, meldCount, allowSevenPairs, false, allowThirteenOrphans);
    }

    public static int calculateShanten(int[] closedCounts,
                                       int meldCount,
                                       boolean allowSevenPairs,
                                       boolean allowQuadSevenPairs,
                                       boolean allowThirteenOrphans) {
        int best = calculateStandardShanten(closedCounts, meldCount);
        if (meldCount == 0 && allowSevenPairs) {
            int qd = calculateSevenPairsShanten(closedCounts, allowQuadSevenPairs);
            if (qd < best) {
                best = qd;
            }
        }
        if (meldCount == 0 && allowThirteenOrphans) {
            int ko = calculateThirteenOrphansShanten(closedCounts);
            if (ko < best) {
                best = ko;
            }
        }
        return best;
    }

    /**
     * 标准型向听计算：支持手牌（13 或 14 张，或 3k+1 / 3k+2 张）与固定副露隔离。
     */
    public static int calculateStandardShanten(int[] closedCounts, int meldCount) {
        int neededMelds = 4 - meldCount;
        if (neededMelds <= 0) {
            // 已有 4 副露，只需 1 个雀头
            for (int i = 0; i < MahjongTile.BASIC_TILE_KIND_COUNT; i++) {
                if (closedCounts[i] >= 2) {
                    return -1;
                }
            }
            return 0;
        }

        int[] c = Arrays.copyOf(closedCounts, MahjongTile.BASIC_TILE_KIND_COUNT);
        int best = 2 * neededMelds;

        // 1. 不带雀头
        int noPair = evaluateStandardCore(c, neededMelds, false);
        if (noPair < best) {
            best = noPair;
        }

        // 2. 枚举雀头
        for (int p = 0; p < MahjongTile.BASIC_TILE_KIND_COUNT; p++) {
            if (c[p] < 2) {
                continue;
            }
            c[p] -= 2;
            int withPair = evaluateStandardCore(c, neededMelds, true);
            c[p] += 2;
            if (withPair < best) {
                best = withPair;
            }
            if (best == -1) {
                return -1;
            }
        }
        return best;
    }

    public static int calculateSevenPairsShanten(int[] closedCounts, boolean allowQuadAsTwoPairs) {
        int pairs = 0;
        int distinct = 0;
        for (int i = 0; i < MahjongTile.BASIC_TILE_KIND_COUNT; i++) {
            int count = closedCounts[i];
            if (count <= 0) {
                continue;
            }
            distinct++;
            if (count == 4 && allowQuadAsTwoPairs) {
                pairs += 2;
            } else if (count >= 2) {
                pairs += 1;
            }
        }
        if (allowQuadAsTwoPairs) {
            return 6 - pairs;
        }
        return 6 - pairs + Math.max(0, 7 - distinct);
    }

    public static int calculateThirteenOrphansShanten(int[] closedCounts) {
        int unique = 0;
        boolean hasPair = false;
        for (int id : AgariHelper.YAOJIU_IDS) {
            int c = closedCounts[id];
            if (c >= 1) {
                unique++;
            }
            if (c >= 2) {
                hasPair = true;
            }
        }
        return 13 - unique - (hasPair ? 1 : 0);
    }

    /**
     * 核心：给定已扣除（或未扣除）雀头的暗牌直方图，求 3 门数牌 + 字牌的最大有效块组合。
     */
    private static int evaluateStandardCore(int[] c, int neededMelds, boolean hasPair) {
        int honorMelds = 0;
        int honorTaatsu = 0;
        for (int i = 27; i < 34; i++) {
            if (c[i] >= 3) {
                honorMelds++;
            } else if (c[i] == 2) {
                honorTaatsu++;
            }
        }

        // 3 门数牌分别独立求最优 (m, t) 组合，注意存在 "4张牌 vs 散牌" 等同分但 m 不同，
        // 实际上 1 门内可能出现多个 (m, t) 对（虽然通常仅 1-2 个帕累托点），合并后按 5-block 上限计算
        SuitEval eval0 = evaluateSuit(c, 0);
        SuitEval eval1 = evaluateSuit(c, 9);
        SuitEval eval2 = evaluateSuit(c, 18);

        int bestScore = -1;
        for (int a = 0; a < eval0.size; a++) {
            int m0 = eval0.melds[a];
            int t0 = eval0.taatsu[a];
            for (int b = 0; b < eval1.size; b++) {
                int m1 = m0 + eval1.melds[b];
                int t1 = t0 + eval1.taatsu[b];
                for (int d = 0; d < eval2.size; d++) {
                    int totalMelds = m1 + eval2.melds[d] + honorMelds;
                    if (totalMelds > neededMelds) {
                        totalMelds = neededMelds;
                    }
                    int totalTaatsu = t1 + eval2.taatsu[d] + honorTaatsu;
                    int usedTaatsu = Math.min(totalTaatsu, neededMelds - totalMelds);
                    int score = 2 * totalMelds + usedTaatsu + (hasPair ? 1 : 0);
                    if (score > bestScore) {
                        bestScore = score;
                    }
                }
            }
        }
        return 2 * neededMelds - bestScore;
    }

    private static SuitEval evaluateSuit(int[] c, int base) {
        int[] s = new int[9];
        int sum = 0;
        for (int i = 0; i < 9; i++) {
            s[i] = c[base + i];
            sum += s[i];
        }
        SuitEval out = new SuitEval();
        if (sum == 0) {
            out.add(0, 0);
            return out;
        }
        searchSuit(s, 0, 0, 0, out);
        return out;
    }

    private static void searchSuit(int[] s, int idx, int melds, int taatsu, SuitEval out) {
        while (idx < 9 && s[idx] == 0) {
            idx++;
        }
        if (idx == 9) {
            out.add(melds, taatsu);
            return;
        }
        // 分支 1：提取刻子
        if (s[idx] >= 3) {
            s[idx] -= 3;
            searchSuit(s, idx, melds + 1, taatsu, out);
            s[idx] += 3;
        }
        // 分支 2：提取顺子
        if (idx <= 6 && s[idx] > 0 && s[idx + 1] > 0 && s[idx + 2] > 0) {
            s[idx]--;
            s[idx + 1]--;
            s[idx + 2]--;
            searchSuit(s, idx, melds + 1, taatsu, out);
            s[idx]++;
            s[idx + 1]++;
            s[idx + 2]++;
        }
        // 分支 3：提取对子搭子
        if (s[idx] >= 2) {
            s[idx] -= 2;
            searchSuit(s, idx, melds, taatsu + 1, out);
            s[idx] += 2;
        }
        // 分支 4：提取两面/边张搭子
        if (idx <= 7 && s[idx] > 0 && s[idx + 1] > 0) {
            s[idx]--;
            s[idx + 1]--;
            searchSuit(s, idx, melds, taatsu + 1, out);
            s[idx]++;
            s[idx + 1]++;
        }
        // 分支 5：提取嵌张搭子
        if (idx <= 6 && s[idx] > 0 && s[idx + 2] > 0) {
            s[idx]--;
            s[idx + 2]--;
            searchSuit(s, idx, melds, taatsu + 1, out);
            s[idx]++;
            s[idx + 2]++;
        }
        // 分支 6：当前张作为孤张跳过（必须放在最后）
        int saved = s[idx];
        s[idx] = 0;
        searchSuit(s, idx + 1, melds, taatsu, out);
        s[idx] = saved;
    }

    /**
     * 维护单一花色下的帕累托前沿 (melds, taatsu)，去重并剔除严格被支配解。
     */
    private static final class SuitEval {
        final int[] melds = new int[8];
        final int[] taatsu = new int[8];
        int size = 0;

        void add(int m, int t) {
            int val = 2 * m + t;
            for (int i = 0; i < size; i++) {
                // 如果已存在 m >= m_new 且 t >= t_new，则严格被支配
                if (melds[i] >= m && taatsu[i] >= t) {
                    return;
                }
                // 如果新点严格支配旧点，替换之
                if (m >= melds[i] && t >= taatsu[i]) {
                    melds[i] = m;
                    taatsu[i] = t;
                    return;
                }
            }
            if (size < melds.length) {
                melds[size] = m;
                taatsu[size] = t;
                size++;
            } else {
                // 极少出现，按 2*m + t 替换最差项
                int worstIdx = 0;
                int worstVal = 2 * melds[0] + taatsu[0];
                for (int i = 1; i < size; i++) {
                    int v = 2 * melds[i] + taatsu[i];
                    if (v < worstVal) {
                        worstVal = v;
                        worstIdx = i;
                    }
                }
                if (val > worstVal) {
                    melds[worstIdx] = m;
                    taatsu[worstIdx] = t;
                }
            }
        }
    }
}
