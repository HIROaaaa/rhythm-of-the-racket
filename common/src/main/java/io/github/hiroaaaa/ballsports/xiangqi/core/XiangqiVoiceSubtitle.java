package io.github.hiroaaaa.ballsports.xiangqi.core;

/**
 * Timed state machine for XiangqiRoundScreen's in-game maid voice subtitle strip.
 */
public final class XiangqiVoiceSubtitle {
    public static final int FADE_IN_TICKS = 6;
    public static final int HOLD_TICKS = 58;
    public static final int FADE_OUT_TICKS = 10;
    public static final int TOTAL_TICKS = FADE_IN_TICKS + HOLD_TICKS + FADE_OUT_TICKS;

    private int seq;
    private int seat = -1;
    private String speaker = "";
    private XiangqiVoice voice;
    private long startTick = -1000L;

    public boolean push(int nextSeq, int seatIndex, String speakerName, XiangqiVoice nextVoice, long nowTick) {
        if (nextVoice == null || nextSeq <= seq) {
            return false;
        }
        seq = nextSeq;
        seat = seatIndex;
        speaker = speakerName == null ? "" : speakerName;
        voice = nextVoice;
        startTick = nowTick;
        return true;
    }

    public void clear() {
        seat = -1;
        speaker = "";
        voice = null;
        startTick = -1000L;
    }

    public boolean active(long nowTick) {
        return voice != null && nowTick >= startTick && nowTick - startTick < TOTAL_TICKS;
    }

    public float alpha(long nowTick, float partial) {
        if (voice == null) {
            return 0f;
        }
        float elapsed = (nowTick - startTick) + Math.max(0f, Math.min(1f, partial));
        if (elapsed < 0f || elapsed >= TOTAL_TICKS) {
            return 0f;
        }
        if (elapsed < FADE_IN_TICKS) {
            return elapsed / (float) FADE_IN_TICKS;
        }
        if (elapsed < FADE_IN_TICKS + HOLD_TICKS) {
            return 1f;
        }
        return Math.max(0f, (TOTAL_TICKS - elapsed) / (float) FADE_OUT_TICKS);
    }

    public int speakerSeat(long nowTick) {
        return active(nowTick) ? seat : -1;
    }

    public int seq() {
        return seq;
    }

    public int seat() {
        return seat;
    }

    public String speaker() {
        return speaker;
    }

    public XiangqiVoice voice() {
        return voice;
    }
}
