package io.github.hiroaaaa.ballsports.sport.volleyball.core;

import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;

public final class VolleyballAiDifficulty {
    public final int reaction;
    public final double error, spike, combination, speed;

    public VolleyballAiDifficulty(MaidPingPongDifficulty difficulty) {
        int level = difficulty.id;
        reaction = 10 - level * 2;
        error = 1.5 - level * .36;
        spike = .04 + .23 * level;
        combination = .08 + .22 * level;
        speed = .17 + .042 * level;
    }
}
