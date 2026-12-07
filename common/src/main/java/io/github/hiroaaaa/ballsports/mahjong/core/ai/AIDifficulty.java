package io.github.hiroaaaa.ballsports.mahjong.core.ai;

/**
 * 麻将 AI 难度等级。
 */
public enum AIDifficulty {
    /** 休闲：仅按最大进张出牌，不做防守与安全牌保留 */
    CASUAL,
    /** 普通：具备基础防守意识，立直时保留现物/安牌 */
    NORMAL,
    /** 困难：全面综合向听数、进张面、役种保留与对手牌河危险度 */
    HARD,
    /** 宗师：全维度计算场上余牌概率分布，极致防守与大番型规划 */
    GODLIKE
}
