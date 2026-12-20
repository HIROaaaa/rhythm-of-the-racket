package io.github.hiroaaaa.ballsports.mahjong.core.engine;

/**
 * 麻将牌桌主状态机阶段枚举。
 */
public enum GamePhase {
    INIT,
    EXCHANGE,
    LACK_SELECTION,
    DRAW,
    DISCARD,
    WAIT_ACTION,
    AGARI,
    RYUKYOKU,
    SKILL_SELECT
}
