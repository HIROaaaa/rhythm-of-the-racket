package io.github.hiroaaaa.ballsports.mahjong.core.engine.rules;

import io.github.hiroaaaa.ballsports.mahjong.core.algo.AgariHelper;
import io.github.hiroaaaa.ballsports.mahjong.core.model.MahjongTile;
import io.github.hiroaaaa.ballsports.mahjong.core.model.Meld;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerHand;

/**
 * 规则计番内部辅助工具：统一构建和牌时的 34 维封闭暗牌直方图（严禁混入副露）。
 */
final class RuleEvalUtil {

    private RuleEvalUtil() {
    }

    // 同一拆分中和牌可放入顺子时，保留原有暗刻。
    static boolean canCompleteSequence(AgariHelper.WinDecomposition dec, int tile) {
        for (AgariHelper.ClosedGroup group : dec.getClosedGroups()) {
            int start = group.getStartTile();
            if (group.isSequence() && tile >= start && tile <= start + 2) return true;
        }
        return false;
    }

    static int[] buildClosedCountsForWin(PlayerHand hand, int winningTile, boolean tsumo) {
        if (!MahjongTile.isValidBasicId(winningTile)) {
            return null;
        }
        if (tsumo) {
            if (hand.getDrawnTile() != winningTile) {
                return null;
            }
            return hand.getClosedWithDrawnCopy();
        }
        if (hand.getDrawnTile() >= 0) {
            return null;
        }
        int[] closed = hand.getClosedCountsCopy();
        if (closed[winningTile] >= 4) {
            return null;
        }
        closed[winningTile]++;
        return closed;
    }

    static boolean isAllTerminalsOrHonors(int[] closed, java.util.List<Meld> melds) {
        for (int i = 0; i < MahjongTile.BASIC_TILE_KIND_COUNT; i++) {
            if (closed[i] > 0 && !MahjongTile.isTerminalOrHonor(i)) {
                return false;
            }
        }
        for (Meld m : melds) {
            for (int t : m.getTiles()) {
                if (!MahjongTile.isTerminalOrHonor(t)) {
                    return false;
                }
            }
        }
        return true;
    }

    static boolean isAllHonors(int[] closed, java.util.List<Meld> melds) {
        for (int i = 0; i < 27; i++) {
            if (closed[i] > 0) {
                return false;
            }
        }
        for (Meld m : melds) {
            for (int t : m.getTiles()) {
                if (t < 27) {
                    return false;
                }
            }
        }
        return true;
    }

    static boolean isAllTerminals(int[] closed, java.util.List<Meld> melds) {
        for (int i = 0; i < MahjongTile.BASIC_TILE_KIND_COUNT; i++) {
            if (closed[i] > 0 && !MahjongTile.fromId(i).isTerminal()) {
                return false;
            }
        }
        for (Meld m : melds) {
            for (int t : m.getTiles()) {
                if (!MahjongTile.fromId(t).isTerminal()) {
                    return false;
                }
            }
        }
        return true;
    }

    static boolean isTanyao(int[] closed, java.util.List<Meld> melds) {
        for (int i = 0; i < MahjongTile.BASIC_TILE_KIND_COUNT; i++) {
            if (closed[i] > 0 && MahjongTile.isTerminalOrHonor(i)) {
                return false;
            }
        }
        for (Meld m : melds) {
            for (int t : m.getTiles()) {
                if (MahjongTile.isTerminalOrHonor(t)) {
                    return false;
                }
            }
        }
        return true;
    }

    static int countUsedNumberedSuits(int[] closed, java.util.List<Meld> melds, boolean[] hasHonorsOut) {
        boolean[] suits = new boolean[3];
        boolean hasHonor = false;
        for (int i = 0; i < 27; i++) {
            if (closed[i] > 0) {
                suits[i / 9] = true;
            }
        }
        for (int i = 27; i < 34; i++) {
            if (closed[i] > 0) {
                hasHonor = true;
            }
        }
        for (Meld m : melds) {
            for (int t : m.getTiles()) {
                if (t < 27) {
                    suits[t / 9] = true;
                } else {
                    hasHonor = true;
                }
            }
        }
        if (hasHonorsOut != null && hasHonorsOut.length > 0) {
            hasHonorsOut[0] = hasHonor;
        }
        int cnt = 0;
        for (boolean b : suits) {
            if (b) {
                cnt++;
            }
        }
        return cnt;
    }
}
