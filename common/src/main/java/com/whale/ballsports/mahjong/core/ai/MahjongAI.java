package com.whale.ballsports.mahjong.core.ai;

import com.whale.ballsports.mahjong.core.engine.MahjongGame;
import com.whale.ballsports.mahjong.core.model.PlayerAction;

/**
 * 通用麻将 AI 决策接口（供女仆联动与离线托管使用）。
 */
public interface MahjongAI {

    /**
     * 基于当前牌桌公开信息与指定座位手牌，选出一个合法动作。
     */
    PlayerAction decideAction(MahjongGame game, int seat, AIDifficulty difficulty);
}
