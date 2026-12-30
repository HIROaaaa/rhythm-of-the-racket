package io.github.hiroaaaa.ballsports.whacamole;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import net.minecraft.util.Identifier;

/**
 * Shared network channel identifiers and action constants for Whac-A-Mole.
 */
public final class WhacAMoleNet {
    public static final Identifier C2S_ACTION = BallSportsMod.id("whac_action");
    public static final Identifier S2C_SYNC = BallSportsMod.id("whac_sync");
    public static final Identifier S2C_HIT_FX = BallSportsMod.id("whac_hit_fx");
    public static final Identifier S2C_MAID_POSE = BallSportsMod.id("whac_maid_pose");

    public static final byte ACTION_WHACK_OR_START = 0;
    public static final byte ACTION_CYCLE_MODE = 1;
    public static final byte ACTION_STOP = 2;

    private WhacAMoleNet() {
    }
}
