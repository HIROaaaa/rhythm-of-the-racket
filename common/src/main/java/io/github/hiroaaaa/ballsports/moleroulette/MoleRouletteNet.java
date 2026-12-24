package io.github.hiroaaaa.ballsports.moleroulette;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import net.minecraft.util.Identifier;
import net.minecraft.network.PacketByteBuf;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleFlight;

/**
 * Network channel IDs and action constants for Mole Roulette.
 */
public final class MoleRouletteNet {
    public static final Identifier C2S_ACTION = BallSportsMod.id("mole_roulette_action");
    public static final Identifier C2S_SETTINGS = BallSportsMod.id("mole_roulette_settings_action");
    // The boolean immediately following the machine position carries the authoritative wall orientation.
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
    public static final byte ACTION_LEAVE_SPECTATE = 10;
    public static final byte ACTION_AIM_HOLE = 11;

    public static final byte SETTINGS_SET_MODE = 1;
    public static final byte SETTINGS_SET_DIFFICULTY = 2;
    public static final byte SETTINGS_SELECT_MAID = 3;
    public static final byte SETTINGS_AUTO_SELECT_MAIDS = 4;
    public static final byte SETTINGS_CLEAR_SEATS = 5;
    public static final byte SETTINGS_START_MATCH = 6;
    public static final byte SETTINGS_FORCE_END = 7;
    public static final byte SETTINGS_REFRESH = 8;
    public static final byte SETTINGS_SET_MAX_HP = 9;
    public static final byte SETTINGS_SET_SUPPLY_COUNT = 10;

    public static final byte PARTICIPANT_EMPTY = 0;
    public static final byte PARTICIPANT_PLAYER = 1;
    public static final byte PARTICIPANT_MAID = 2;

    private MoleRouletteNet() {
    }

    static void writeFlight(PacketByteBuf buf, MoleFlight flight) {
        boolean hasFlight = flight != null;
        buf.writeBoolean(hasFlight);
        if (hasFlight) {
            buf.writeDouble(flight.x);
            buf.writeDouble(flight.y);
            buf.writeDouble(flight.z);
            buf.writeByte(flight.nx);
            buf.writeByte(flight.nz);
            buf.writeDouble(flight.slide);
            buf.writeVarInt(flight.duration);
            buf.writeDouble(flight.arc);
            buf.writeVarInt(flight.launchTick);
            buf.writeVarInt(flight.landTick);
            buf.writeDouble(flight.startX);
            buf.writeDouble(flight.startY);
            buf.writeDouble(flight.startZ);
        }
    }

    public static MoleFlight readFlight(PacketByteBuf buf, boolean faceIntoWall) {
        if (!buf.readBoolean()) return null;
        return new MoleFlight(
                    buf.readDouble(), buf.readDouble(), buf.readDouble(),
                    buf.readByte(), buf.readByte(), buf.readDouble(),
                    buf.readVarInt(), buf.readDouble(),
                    buf.readVarInt(), buf.readVarInt(),
                    buf.readDouble(), buf.readDouble(), buf.readDouble(), faceIntoWall);
    }
}
