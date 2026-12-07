package io.github.hiroaaaa.ballsports.mahjong.core.engine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * 单局结算报告（不可变）：包含胜负方、番型明细、分值转移与退税/流局明细。
 */
public final class GameResult {

    public static final class WinRecord {
        private final int winnerSeat;
        private final int loserSeat; // 自摸时为 -1
        private final boolean tsumo;
        private final int winningTile;
        private final int fan;
        private final int fu;
        private final int basePoints;
        private final List<String> yakuNames;

        public WinRecord(int winnerSeat,
                         int loserSeat,
                         boolean tsumo,
                         int winningTile,
                         int fan,
                         int fu,
                         int basePoints,
                         List<String> yakuNames) {
            this.winnerSeat = winnerSeat;
            this.loserSeat = loserSeat;
            this.tsumo = tsumo;
            this.winningTile = winningTile;
            this.fan = fan;
            this.fu = fu;
            this.basePoints = basePoints;
            this.yakuNames = yakuNames == null
                ? Collections.<String>emptyList()
                : Collections.unmodifiableList(new ArrayList<String>(yakuNames));
        }

        public int getWinnerSeat() {
            return winnerSeat;
        }

        public int getLoserSeat() {
            return loserSeat;
        }

        public boolean isTsumo() {
            return tsumo;
        }

        public int getWinningTile() {
            return winningTile;
        }

        public int getFan() {
            return fan;
        }

        public int getFu() {
            return fu;
        }

        public int getBasePoints() {
            return basePoints;
        }

        public List<String> getYakuNames() {
            return yakuNames;
        }
    }

    private final GamePhase endPhase;
    private final String reason;
    private final List<WinRecord> winRecords;
    private final int[] scoreDeltas;
    private final int[] finalScores;
    private final List<String> settlementLogs;

    public GameResult(GamePhase endPhase,
                      String reason,
                      List<WinRecord> winRecords,
                      int[] scoreDeltas,
                      int[] finalScores,
                      List<String> settlementLogs) {
        this.endPhase = endPhase;
        this.reason = reason;
        this.winRecords = winRecords == null
            ? Collections.<WinRecord>emptyList()
            : Collections.unmodifiableList(new ArrayList<WinRecord>(winRecords));
        this.scoreDeltas = Arrays.copyOf(scoreDeltas, 4);
        this.finalScores = Arrays.copyOf(finalScores, 4);
        this.settlementLogs = settlementLogs == null
            ? Collections.<String>emptyList()
            : Collections.unmodifiableList(new ArrayList<String>(settlementLogs));
    }

    public GamePhase getEndPhase() {
        return endPhase;
    }

    public String getReason() {
        return reason;
    }

    public List<WinRecord> getWinRecords() {
        return winRecords;
    }

    public int[] getScoreDeltas() {
        return Arrays.copyOf(scoreDeltas, 4);
    }

    public int[] getFinalScores() {
        return Arrays.copyOf(finalScores, 4);
    }

    public List<String> getSettlementLogs() {
        return settlementLogs;
    }
}
