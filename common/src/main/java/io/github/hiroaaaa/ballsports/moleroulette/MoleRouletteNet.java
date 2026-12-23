package io.github.hiroaaaa.ballsports.moleroulette;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import net.minecraft.util.Identifier;

/**
 * Network channel IDs and action constants for Mole Roulette.
 */
public final class MoleRouletteNet {
    public static final Identifier C2S_ACTION = BallSportsMod.id("mole_roulette_action");
    public static final Identifier C2S_SETTINGS = BallSportsMod.id("mole_roulette_settings_action");
    public static final Identifier S2C_SYNC = BallSportsMod.id("mole_roulette_sync");
    public static final Identifier S2C_EVENT = BallSportsMod.id("mole_roulette_event");
    public static final Identifier S2C_SETTINGS = BallSportsMod.id("mole_roulette_settings");

    public static final byte ACTION_JOIN_OR_START = 0;
    public static final byte ACTION_CYCLE_MODE = 1;
    public static final byte ACTION_LEAVE = 2;
    public static final byte ACTION_SELECT_HIDE = 3;
    public static final byte ACTION_CONFIRM_HIDE = 4;
    public static final byte ACTION_ATTACK_HOLE = 5;
    public static final byte ACTION_DISCARD = 8;
    public static final byte ACTION_TAIL = 7;
    public static final byte ACTION_USE_ITEM = 6;
    public static final byte ACTION_REQUEST_SETTINGS = 9;

    public static final byte SETTINGS_SET_MODE = 1;
    public static final byte SETTINGS_SET_DIFFICULTY = 2;
    public static final byte SETTINGS_SELECT_MAID = 3;
    public static final byte SETTINGS_AUTO_SELECT_MAIDS = 4;
    public static final byte SETTINGS_CLEAR_SEATS = 5;
    public static final byte SETTINGS_START_MATCH = 6;
    public static final byte SETTINGS_FORCE_END = 7;
    public static final byte SETTINGS_REFRESH = 8;

    public static final byte PARTICIPANT_EMPTY = 0;
    public static final byte PARTICIPANT_PLAYER = 1;
    public static final byte PARTICIPANT_MAID = 2;

    private MoleRouletteNet() {
    }
}
