package io.github.hiroaaaa.ballsports.mahjong.core.engine;

import io.github.hiroaaaa.ballsports.mahjong.core.ai.AIDifficulty;

import java.util.List;

/**
 * 纯 Java 麻将桌自定义规则设置对象（零外部依赖，可安全随 NBT 与网络包同步）：
 * - dealerRule：DICE_ROLL（每局按掷骰点数定庄） vs WINNER_DEALER（首局骰定庄、后续和牌者当庄）；
 * - allowTenpaiChange：听牌后是否允许主动改听或拆听（日麻一旦宣言立直仍强制锁牌）；
 * - hkMinFan：香港清章起和番数（0 / 1 / 3）；
 * - sichuanExchangeTiles：四川血战换三张开关；
 * - aiDifficulty：四档 HeuristicAI 难度；
 * - muteMaidVoice：是否静音本桌入座的车万女仆原始语音（默认 true，即默认关闭女仆原始语音）；
 * - hideHandsFromSpectators：是否对未入座观战者隐藏四家暗手牌（默认 false，即允许旁观可见）；
 * - aiActionSpeedPercent：AI 与女仆打牌速度百分比（25..400，默认 100）；
 * - wageringEnabled：是否开启物品下注模式（默认 false）；
 * - scoreMultiplierPercent：局内积分倍率百分比（50/100/200/300/500/1000，默认 100 = 1x）；
 * - mcrEightFanMinimum：国标麻将是否启用 8 番起和门槛（默认 true）。
 */
public final class MahjongRuleSettings {

    public static final int DEFAULT_AI_ACTION_SPEED_PERCENT = 100;
    public static final int MIN_AI_ACTION_SPEED_PERCENT = 25;
    public static final int MAX_AI_ACTION_SPEED_PERCENT = 400;
    public static final int AI_ACTION_SPEED_STEP_PERCENT = 25;

    public static final int[] SCORE_MULTIPLIER_PRESETS = {50, 100, 200, 300, 500, 1000};
    public static final int DEFAULT_SCORE_MULTIPLIER_PERCENT = 100;
    public static final boolean DEFAULT_MCR_EIGHT_FAN_MIN = true;

    public enum DealerRule {
        DICE_ROLL,
        WINNER_DEALER;

        public static DealerRule fromOrdinal(int ordinal) {
            DealerRule[] vals = values();
            if (ordinal >= 0 && ordinal < vals.length) {
                return vals[ordinal];
            }
            return WINNER_DEALER;
        }
    }

    private final DealerRule dealerRule;
    private final boolean allowTenpaiChange;
    private final int hkMinFan;
    private final boolean sichuanExchangeTiles;
    private final AIDifficulty aiDifficulty;
    private final boolean muteMaidVoice;
    private final boolean hideHandsFromSpectators;
    private final int aiActionSpeedPercent;
    private final boolean wageringEnabled;
    private final int scoreMultiplierPercent;
    private final boolean mcrEightFanMinimum;

    public MahjongRuleSettings(DealerRule dealerRule,
                               boolean allowTenpaiChange,
                               int hkMinFan,
                               boolean sichuanExchangeTiles,
                               AIDifficulty aiDifficulty) {
        this(dealerRule, allowTenpaiChange, hkMinFan, sichuanExchangeTiles, aiDifficulty,
            true, false, DEFAULT_AI_ACTION_SPEED_PERCENT, false,
            DEFAULT_SCORE_MULTIPLIER_PERCENT, DEFAULT_MCR_EIGHT_FAN_MIN);
    }

    public MahjongRuleSettings(DealerRule dealerRule,
                               boolean allowTenpaiChange,
                               int hkMinFan,
                               boolean sichuanExchangeTiles,
                               AIDifficulty aiDifficulty,
                               boolean muteMaidVoice) {
        this(dealerRule, allowTenpaiChange, hkMinFan, sichuanExchangeTiles, aiDifficulty,
            muteMaidVoice, false, DEFAULT_AI_ACTION_SPEED_PERCENT, false,
            DEFAULT_SCORE_MULTIPLIER_PERCENT, DEFAULT_MCR_EIGHT_FAN_MIN);
    }

    public MahjongRuleSettings(DealerRule dealerRule,
                               boolean allowTenpaiChange,
                               int hkMinFan,
                               boolean sichuanExchangeTiles,
                               AIDifficulty aiDifficulty,
                               boolean muteMaidVoice,
                               boolean hideHandsFromSpectators) {
        this(dealerRule, allowTenpaiChange, hkMinFan, sichuanExchangeTiles, aiDifficulty,
            muteMaidVoice, hideHandsFromSpectators, DEFAULT_AI_ACTION_SPEED_PERCENT, false,
            DEFAULT_SCORE_MULTIPLIER_PERCENT, DEFAULT_MCR_EIGHT_FAN_MIN);
    }

    public MahjongRuleSettings(DealerRule dealerRule,
                               boolean allowTenpaiChange,
                               int hkMinFan,
                               boolean sichuanExchangeTiles,
                               AIDifficulty aiDifficulty,
                               boolean muteMaidVoice,
                               boolean hideHandsFromSpectators,
                               int aiActionSpeedPercent) {
        this(dealerRule, allowTenpaiChange, hkMinFan, sichuanExchangeTiles, aiDifficulty,
            muteMaidVoice, hideHandsFromSpectators, aiActionSpeedPercent, false,
            DEFAULT_SCORE_MULTIPLIER_PERCENT, DEFAULT_MCR_EIGHT_FAN_MIN);
    }

    public MahjongRuleSettings(DealerRule dealerRule,
                               boolean allowTenpaiChange,
                               int hkMinFan,
                               boolean sichuanExchangeTiles,
                               AIDifficulty aiDifficulty,
                               boolean muteMaidVoice,
                               boolean hideHandsFromSpectators,
                               int aiActionSpeedPercent,
                               boolean wageringEnabled) {
        this(dealerRule, allowTenpaiChange, hkMinFan, sichuanExchangeTiles, aiDifficulty,
            muteMaidVoice, hideHandsFromSpectators, aiActionSpeedPercent, wageringEnabled,
            DEFAULT_SCORE_MULTIPLIER_PERCENT, DEFAULT_MCR_EIGHT_FAN_MIN);
    }

    public MahjongRuleSettings(DealerRule dealerRule,
                               boolean allowTenpaiChange,
                               int hkMinFan,
                               boolean sichuanExchangeTiles,
                               AIDifficulty aiDifficulty,
                               boolean muteMaidVoice,
                               boolean hideHandsFromSpectators,
                               int aiActionSpeedPercent,
                               boolean wageringEnabled,
                               int scoreMultiplierPercent,
                               boolean mcrEightFanMinimum) {
        this.dealerRule = dealerRule == null ? DealerRule.WINNER_DEALER : dealerRule;
        this.allowTenpaiChange = allowTenpaiChange;
        this.hkMinFan = normalizeHkMinFan(hkMinFan);
        this.sichuanExchangeTiles = sichuanExchangeTiles;
        this.aiDifficulty = aiDifficulty == null ? AIDifficulty.NORMAL : aiDifficulty;
        this.muteMaidVoice = muteMaidVoice;
        this.hideHandsFromSpectators = hideHandsFromSpectators;
        this.aiActionSpeedPercent = clampAiActionSpeedPercent(aiActionSpeedPercent);
        this.wageringEnabled = wageringEnabled;
        this.scoreMultiplierPercent = normalizeScoreMultiplierPercent(scoreMultiplierPercent);
        this.mcrEightFanMinimum = mcrEightFanMinimum;
    }

    public static MahjongRuleSettings defaults() {
        return new MahjongRuleSettings(
            DealerRule.WINNER_DEALER, true, 3, true, AIDifficulty.NORMAL,
            true, false, DEFAULT_AI_ACTION_SPEED_PERCENT, false,
            DEFAULT_SCORE_MULTIPLIER_PERCENT, DEFAULT_MCR_EIGHT_FAN_MIN);
    }

    public static int normalizeScoreMultiplierPercent(int percent) {
        if (percent <= 0) {
            return DEFAULT_SCORE_MULTIPLIER_PERCENT;
        }
        int best = SCORE_MULTIPLIER_PRESETS[0];
        int bestDiff = Integer.MAX_VALUE;
        for (int preset : SCORE_MULTIPLIER_PRESETS) {
            if (preset == percent) {
                return preset;
            }
            int diff = Math.abs(preset - percent);
            if (diff < bestDiff) {
                bestDiff = diff;
                best = preset;
            }
        }
        return best;
    }

    public static int stepScoreMultiplierPercent(int current, int direction, boolean wrap) {
        int normalized = normalizeScoreMultiplierPercent(current);
        int idx = 1;
        for (int i = 0; i < SCORE_MULTIPLIER_PRESETS.length; i++) {
            if (SCORE_MULTIPLIER_PRESETS[i] == normalized) {
                idx = i;
                break;
            }
        }
        int len = SCORE_MULTIPLIER_PRESETS.length;
        int nextIdx;
        if (wrap) {
            nextIdx = (idx + (direction >= 0 ? 1 : len - 1)) % len;
        } else {
            nextIdx = Math.max(0, Math.min(len - 1, idx + (direction >= 0 ? 1 : -1)));
        }
        return SCORE_MULTIPLIER_PRESETS[nextIdx];
    }

    public static int nextScoreMultiplierPercent(int current) {
        return stepScoreMultiplierPercent(current, 1, true);
    }

    public static String formatScoreMultiplier(int percent) {
        int normalized = normalizeScoreMultiplierPercent(percent);
        if (normalized == 50) {
            return "0.5x";
        }
        return (normalized / 100) + "x";
    }

    public static int clampAiActionSpeedPercent(int percent) {
        return Math.max(MIN_AI_ACTION_SPEED_PERCENT, Math.min(MAX_AI_ACTION_SPEED_PERCENT, percent));
    }

    /**
     * 按 AI 行动速度百分比缩放延迟 tick（保留 >= 2 ticks 下限保证出牌前抬牌与语音动画节拍稳定）。
     */
    public static int scaleAiDelayTicks(int baseDelayTicks, int aiActionSpeedPercent) {
        if (baseDelayTicks <= 0) {
            return 0;
        }
        int pct = clampAiActionSpeedPercent(aiActionSpeedPercent);
        return Math.max(2, Math.round(baseDelayTicks * 100.0F / (float) pct));
    }

    public static MahjongRuleSettings defaultForRule(String ruleId) {
        return defaults();
    }

    public static int normalizeHkMinFan(int fan) {
        if (fan == 0 || fan == 1 || fan == 3) {
            return fan;
        }
        return 3;
    }

    public DealerRule getDealerRule() {
        return dealerRule;
    }

    public boolean isAllowTenpaiChange() {
        return allowTenpaiChange;
    }

    public int getHkMinFan() {
        return hkMinFan;
    }

    public boolean isSichuanExchangeTiles() {
        return sichuanExchangeTiles;
    }

    public AIDifficulty getAiDifficulty() {
        return aiDifficulty;
    }

    public boolean isMuteMaidVoice() {
        return muteMaidVoice;
    }

    public boolean isHideHandsFromSpectators() {
        return hideHandsFromSpectators;
    }

    public int getAiActionSpeedPercent() {
        return aiActionSpeedPercent;
    }

    public boolean isWageringEnabled() {
        return wageringEnabled;
    }

    public int getScoreMultiplierPercent() {
        return scoreMultiplierPercent;
    }

    public boolean isMcrEightFanMinimum() {
        return mcrEightFanMinimum;
    }

    public MahjongRuleSettings withDealerRule(DealerRule next) {
        return new MahjongRuleSettings(next, allowTenpaiChange, hkMinFan, sichuanExchangeTiles,
            aiDifficulty, muteMaidVoice, hideHandsFromSpectators, aiActionSpeedPercent, wageringEnabled,
            scoreMultiplierPercent, mcrEightFanMinimum);
    }

    public MahjongRuleSettings withAllowTenpaiChange(boolean allow) {
        return new MahjongRuleSettings(dealerRule, allow, hkMinFan, sichuanExchangeTiles,
            aiDifficulty, muteMaidVoice, hideHandsFromSpectators, aiActionSpeedPercent, wageringEnabled,
            scoreMultiplierPercent, mcrEightFanMinimum);
    }

    public MahjongRuleSettings withHkMinFan(int fan) {
        return new MahjongRuleSettings(dealerRule, allowTenpaiChange, fan, sichuanExchangeTiles,
            aiDifficulty, muteMaidVoice, hideHandsFromSpectators, aiActionSpeedPercent, wageringEnabled,
            scoreMultiplierPercent, mcrEightFanMinimum);
    }

    public MahjongRuleSettings withSichuanExchangeTiles(boolean enabled) {
        return new MahjongRuleSettings(dealerRule, allowTenpaiChange, hkMinFan, enabled,
            aiDifficulty, muteMaidVoice, hideHandsFromSpectators, aiActionSpeedPercent, wageringEnabled,
            scoreMultiplierPercent, mcrEightFanMinimum);
    }

    public MahjongRuleSettings withAiDifficulty(AIDifficulty diff) {
        return new MahjongRuleSettings(dealerRule, allowTenpaiChange, hkMinFan, sichuanExchangeTiles,
            diff, muteMaidVoice, hideHandsFromSpectators, aiActionSpeedPercent, wageringEnabled,
            scoreMultiplierPercent, mcrEightFanMinimum);
    }

    public MahjongRuleSettings withMuteMaidVoice(boolean mute) {
        return new MahjongRuleSettings(dealerRule, allowTenpaiChange, hkMinFan, sichuanExchangeTiles,
            aiDifficulty, mute, hideHandsFromSpectators, aiActionSpeedPercent, wageringEnabled,
            scoreMultiplierPercent, mcrEightFanMinimum);
    }

    public MahjongRuleSettings withHideHandsFromSpectators(boolean hide) {
        return new MahjongRuleSettings(dealerRule, allowTenpaiChange, hkMinFan, sichuanExchangeTiles,
            aiDifficulty, muteMaidVoice, hide, aiActionSpeedPercent, wageringEnabled,
            scoreMultiplierPercent, mcrEightFanMinimum);
    }

    public MahjongRuleSettings withAiActionSpeedPercent(int percent) {
        return new MahjongRuleSettings(dealerRule, allowTenpaiChange, hkMinFan, sichuanExchangeTiles,
            aiDifficulty, muteMaidVoice, hideHandsFromSpectators, percent, wageringEnabled,
            scoreMultiplierPercent, mcrEightFanMinimum);
    }

    public MahjongRuleSettings withWageringEnabled(boolean enabled) {
        return new MahjongRuleSettings(dealerRule, allowTenpaiChange, hkMinFan, sichuanExchangeTiles,
            aiDifficulty, muteMaidVoice, hideHandsFromSpectators, aiActionSpeedPercent, enabled,
            scoreMultiplierPercent, mcrEightFanMinimum);
    }

    public MahjongRuleSettings withScoreMultiplierPercent(int percent) {
        return new MahjongRuleSettings(dealerRule, allowTenpaiChange, hkMinFan, sichuanExchangeTiles,
            aiDifficulty, muteMaidVoice, hideHandsFromSpectators, aiActionSpeedPercent, wageringEnabled,
            percent, mcrEightFanMinimum);
    }

    public MahjongRuleSettings withMcrEightFanMinimum(boolean enabled) {
        return new MahjongRuleSettings(dealerRule, allowTenpaiChange, hkMinFan, sichuanExchangeTiles,
            aiDifficulty, muteMaidVoice, hideHandsFromSpectators, aiActionSpeedPercent, wageringEnabled,
            scoreMultiplierPercent, enabled);
    }

    /**
     * 计算本局开局庄家座位：
     * - DICE_ROLL：每局严格按两骰点数之和 (diceSum - 1) & 3 定庄；
     * - WINNER_DEALER：首局（或无上局结果）按两骰定庄，后续有和牌者则由顺位首位（头跳）胡牌者坐庄，荒庄保庄。
     */
    public int resolveNextDealerSeat(boolean isFirstRound,
                                     int currentDealerSeat,
                                     int diceSum,
                                     GameResult lastResult) {
        int clampedCur = currentDealerSeat & 3;
        int diceDealer = (Math.max(2, diceSum) - 1) & 3;
        if (dealerRule == DealerRule.DICE_ROLL || isFirstRound || lastResult == null) {
            return diceDealer;
        }
        List<GameResult.WinRecord> wins = lastResult.getWinRecords();
        if (wins != null && !wins.isEmpty()) {
            // WinRecord 在一炮多响时已按逆时针头跳顺位排列，第 0 位即为优先级首位和牌者
            return wins.get(0).getWinnerSeat() & 3;
        }
        // 荒庄流局：保留当前庄家（本场连庄）
        return clampedCur;
    }

    /**
     * 计算开局本场棒数量（连庄或流局时 +1，易庄后清零）。
     */
    public int resolveNextHonba(boolean isFirstRound,
                                int currentDealerSeat,
                                int nextDealerSeat,
                                int currentHonba,
                                GameResult lastResult) {
        if (isFirstRound || lastResult == null) {
            return 0;
        }
        List<GameResult.WinRecord> wins = lastResult.getWinRecords();
        if (wins == null || wins.isEmpty()) {
            return currentHonba + 1;
        }
        if ((nextDealerSeat & 3) == (currentDealerSeat & 3)) {
            return currentHonba + 1;
        }
        return 0;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof MahjongRuleSettings)) {
            return false;
        }
        MahjongRuleSettings o = (MahjongRuleSettings) obj;
        return allowTenpaiChange == o.allowTenpaiChange
            && hkMinFan == o.hkMinFan
            && sichuanExchangeTiles == o.sichuanExchangeTiles
            && muteMaidVoice == o.muteMaidVoice
            && hideHandsFromSpectators == o.hideHandsFromSpectators
            && aiActionSpeedPercent == o.aiActionSpeedPercent
            && wageringEnabled == o.wageringEnabled
            && scoreMultiplierPercent == o.scoreMultiplierPercent
            && mcrEightFanMinimum == o.mcrEightFanMinimum
            && dealerRule == o.dealerRule
            && aiDifficulty == o.aiDifficulty;
    }

    @Override
    public int hashCode() {
        int h = dealerRule.ordinal();
        h = 31 * h + (allowTenpaiChange ? 1 : 0);
        h = 31 * h + hkMinFan;
        h = 31 * h + (sichuanExchangeTiles ? 1 : 0);
        h = 31 * h + aiDifficulty.ordinal();
        h = 31 * h + (muteMaidVoice ? 1 : 0);
        h = 31 * h + (hideHandsFromSpectators ? 1 : 0);
        h = 31 * h + aiActionSpeedPercent;
        h = 31 * h + (wageringEnabled ? 1 : 0);
        h = 31 * h + scoreMultiplierPercent;
        h = 31 * h + (mcrEightFanMinimum ? 1 : 0);
        return h;
    }
}
