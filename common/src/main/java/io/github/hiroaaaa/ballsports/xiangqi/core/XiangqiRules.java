package io.github.hiroaaaa.ballsports.xiangqi.core;

import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;
import java.util.Random;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.PacketByteBuf;

/**
 * Persistent Chinese Chess table rules and AI difficulty/speed configuration.
 */
public final class XiangqiRules {

    public enum MaidSpeed {
        VERY_SLOW(68, 96),
        SLOW(50, 72),
        NORMAL(36, 54),
        FAST(20, 34),
        TURBO(8, 16);

        public final int minTicks;
        public final int maxTicks;

        MaidSpeed(int minTicks, int maxTicks) {
            this.minTicks = minTicks;
            this.maxTicks = maxTicks;
        }

        public int delayTicks(Random rng) {
            return minTicks + rng.nextInt(maxTicks - minTicks + 1);
        }

        public static MaidSpeed byOrdinal(int ord) {
            MaidSpeed[] vals = values();
            return ord >= 0 && ord < vals.length ? vals[ord] : NORMAL;
        }
    }

    private static final int[] NATURAL_LIMIT_PRESETS = {40, 60, 80, 100};
    private static final int[] TURN_TIME_PRESETS = {0, 30, 60, 120};

    private MaidPingPongDifficulty maidDifficulty = MaidPingPongDifficulty.NORMAL;
    private MaidSpeed maidSpeed = MaidSpeed.NORMAL;
    private boolean undoEnabled = true;
    private boolean naturalLimitEnabled = true;
    private int naturalLimitMoves = 60;
    private boolean perpetualCheckLoss = true;
    private int turnTimeSeconds = 60;
    private boolean swapSides = false;
    private boolean wagering = false;
    private int stakeMultiplier = 1;
    private boolean sounds = true;
    private boolean voices = true;

    public MaidPingPongDifficulty maidDifficulty() {
        return maidDifficulty;
    }

    public int maidTier() {
        return maidDifficulty.id;
    }

    public void setMaidDifficulty(MaidPingPongDifficulty difficulty) {
        if (difficulty != null) {
            this.maidDifficulty = difficulty;
        }
    }

    public void setMaidDifficulty(int id) {
        this.maidDifficulty = MaidPingPongDifficulty.byId(id);
    }

    public void cycleMaidDifficulty() {
        MaidPingPongDifficulty[] vals = MaidPingPongDifficulty.values();
        this.maidDifficulty = vals[(maidDifficulty.ordinal() + 1) % vals.length];
    }

    public MaidSpeed maidSpeed() {
        return maidSpeed;
    }

    public void setMaidSpeed(MaidSpeed speed) {
        if (speed != null) {
            this.maidSpeed = speed;
        }
    }

    public void cycleMaidSpeed() {
        MaidSpeed[] vals = MaidSpeed.values();
        this.maidSpeed = vals[(maidSpeed.ordinal() + 1) % vals.length];
    }

    public boolean isUndoEnabled() {
        return undoEnabled;
    }

    public void setUndoEnabled(boolean undoEnabled) {
        this.undoEnabled = undoEnabled;
    }

    public boolean isNaturalLimitEnabled() {
        return naturalLimitEnabled;
    }

    public void setNaturalLimitEnabled(boolean naturalLimitEnabled) {
        this.naturalLimitEnabled = naturalLimitEnabled;
    }

    public int getNaturalLimitMoves() {
        return naturalLimitMoves;
    }

    public void setNaturalLimitMoves(int moves) {
        this.naturalLimitMoves = Math.max(20, Math.min(200, moves));
    }

    public void cycleNaturalLimitMoves() {
        for (int i = 0; i < NATURAL_LIMIT_PRESETS.length; i++) {
            if (NATURAL_LIMIT_PRESETS[i] == naturalLimitMoves) {
                naturalLimitMoves = NATURAL_LIMIT_PRESETS[(i + 1) % NATURAL_LIMIT_PRESETS.length];
                return;
            }
        }
        naturalLimitMoves = 60;
    }

    public boolean isPerpetualCheckLoss() {
        return perpetualCheckLoss;
    }

    public void setPerpetualCheckLoss(boolean perpetualCheckLoss) {
        this.perpetualCheckLoss = perpetualCheckLoss;
    }

    public int getTurnTimeSeconds() {
        return turnTimeSeconds;
    }

    public void setTurnTimeSeconds(int turnTimeSeconds) {
        this.turnTimeSeconds = Math.max(0, Math.min(300, turnTimeSeconds));
    }

    public void cycleTurnTimeSeconds() {
        for (int i = 0; i < TURN_TIME_PRESETS.length; i++) {
            if (TURN_TIME_PRESETS[i] == turnTimeSeconds) {
                turnTimeSeconds = TURN_TIME_PRESETS[(i + 1) % TURN_TIME_PRESETS.length];
                return;
            }
        }
        turnTimeSeconds = 60;
    }

    public boolean isSwapSides() {
        return swapSides;
    }

    public void setSwapSides(boolean swapSides) {
        this.swapSides = swapSides;
    }

    public boolean isWagering() {
        return wagering;
    }

    public void setWagering(boolean wagering) {
        this.wagering = wagering;
    }

    public int getStakeMultiplier() {
        return stakeMultiplier;
    }

    public void setStakeMultiplier(int stakeMultiplier) {
        this.stakeMultiplier = Math.max(1, Math.min(8, stakeMultiplier));
    }

    public void cycleStakeMultiplier() {
        this.stakeMultiplier = (stakeMultiplier % 8) + 1;
    }

    public boolean isSounds() {
        return sounds;
    }

    public void setSounds(boolean sounds) {
        this.sounds = sounds;
    }

    public boolean isVoices() {
        return voices;
    }

    public void setVoices(boolean voices) {
        this.voices = voices;
    }

    public void write(NbtCompound tag) {
        tag.putInt("xqDifficulty", maidDifficulty.id);
        tag.putInt("xqSpeed", maidSpeed.ordinal());
        tag.putBoolean("xqUndo", undoEnabled);
        tag.putBoolean("xqNaturalLimit", naturalLimitEnabled);
        tag.putInt("xqNaturalMoves", naturalLimitMoves);
        tag.putBoolean("xqPerpetualCheckLoss", perpetualCheckLoss);
        tag.putInt("xqTurnTime", turnTimeSeconds);
        tag.putBoolean("xqSwapSides", swapSides);
        tag.putBoolean("xqWagering", wagering);
        tag.putInt("xqMultiplier", stakeMultiplier);
        tag.putBoolean("xqSounds", sounds);
        tag.putBoolean("xqVoices", voices);
    }

    public void read(NbtCompound tag) {
        if (tag == null) {
            return;
        }
        if (tag.contains("xqDifficulty")) setMaidDifficulty(tag.getInt("xqDifficulty"));
        if (tag.contains("xqSpeed")) setMaidSpeed(MaidSpeed.byOrdinal(tag.getInt("xqSpeed")));
        if (tag.contains("xqUndo")) undoEnabled = tag.getBoolean("xqUndo");
        if (tag.contains("xqNaturalLimit")) naturalLimitEnabled = tag.getBoolean("xqNaturalLimit");
        if (tag.contains("xqNaturalMoves")) setNaturalLimitMoves(tag.getInt("xqNaturalMoves"));
        if (tag.contains("xqPerpetualCheckLoss")) perpetualCheckLoss = tag.getBoolean("xqPerpetualCheckLoss");
        if (tag.contains("xqTurnTime")) setTurnTimeSeconds(tag.getInt("xqTurnTime"));
        if (tag.contains("xqSwapSides")) swapSides = tag.getBoolean("xqSwapSides");
        if (tag.contains("xqWagering")) wagering = tag.getBoolean("xqWagering");
        if (tag.contains("xqMultiplier")) setStakeMultiplier(tag.getInt("xqMultiplier"));
        if (tag.contains("xqSounds")) sounds = tag.getBoolean("xqSounds");
        if (tag.contains("xqVoices")) voices = tag.getBoolean("xqVoices");
    }

    public void writeBuf(PacketByteBuf buf) {
        buf.writeByte(maidDifficulty.id);
        buf.writeByte(maidSpeed.ordinal());
        buf.writeBoolean(undoEnabled);
        buf.writeBoolean(naturalLimitEnabled);
        buf.writeShort(naturalLimitMoves);
        buf.writeBoolean(perpetualCheckLoss);
        buf.writeShort(turnTimeSeconds);
        buf.writeBoolean(swapSides);
        buf.writeBoolean(wagering);
        buf.writeByte(stakeMultiplier);
        buf.writeBoolean(sounds);
        buf.writeBoolean(voices);
    }

    public void readBuf(PacketByteBuf buf) {
        setMaidDifficulty(buf.readUnsignedByte());
        setMaidSpeed(MaidSpeed.byOrdinal(buf.readUnsignedByte()));
        undoEnabled = buf.readBoolean();
        naturalLimitEnabled = buf.readBoolean();
        setNaturalLimitMoves(buf.readUnsignedShort());
        perpetualCheckLoss = buf.readBoolean();
        setTurnTimeSeconds(buf.readUnsignedShort());
        swapSides = buf.readBoolean();
        wagering = buf.readBoolean();
        setStakeMultiplier(buf.readUnsignedByte());
        sounds = buf.readBoolean();
        voices = buf.readBoolean();
    }
}
