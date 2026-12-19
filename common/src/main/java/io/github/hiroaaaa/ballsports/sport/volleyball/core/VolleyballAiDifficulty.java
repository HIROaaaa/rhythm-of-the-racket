package io.github.hiroaaaa.ballsports.sport.volleyball.core;

import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;

public final class VolleyballAiDifficulty {
    public final int reaction;
    public final double error, spike, combination, speed;

    // Decide once per incoming shot, so repeated ticks do not amplify the spike probability.
    public boolean attacks(int ballId, int hitTick, int actorId) {
        long seed = 31L*(31L*ballId+hitTick)+actorId;
        return new java.util.Random(seed * 0x9E3779B9L).nextDouble() < spike;
    }

    public VolleyballAiDifficulty(MaidPingPongDifficulty difficulty) {
        int level = difficulty.id;
        reaction = 10 - level * 2;
        error = 1.5 - level * .36;
        spike = .04 + .23 * level;
        combination = .08 + .22 * level;
        speed = .17 + .042 * level;
    }
}
