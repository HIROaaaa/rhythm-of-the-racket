package io.github.hiroaaaa.ballsports.card;

/**
 * Timed state machine for RoundScreen's in-game maid voice subtitle strip.
 */
public final class CardVoiceSubtitle {
    public static final int FADE_IN_TICKS = 6;
    public static final int HOLD_TICKS = 58;
    public static final int FADE_OUT_TICKS = 10;
    public static final int TOTAL_TICKS = FADE_IN_TICKS + HOLD_TICKS + FADE_OUT_TICKS;

    private int seq;
    private int seat = -1;
    private int speakerEntityId = -1;
    private String speaker = "";
    private CardVoice voice;
    private long startTick = -1000L;

    public boolean push(int nextSeq, int seatIndex, String speakerName, CardVoice nextVoice, long nowTick) {
        return push(nextSeq, seatIndex, speakerName, nextVoice, nowTick, -1);
    }

    public boolean push(int nextSeq, int seatIndex, String speakerName, CardVoice nextVoice,
                        long nowTick, int nextSpeakerEntityId) {
        if (nextVoice == null || nextSeq <= seq) {
            return false;
        }
        seq = nextSeq;
        seat = seatIndex;
        speakerEntityId = nextSpeakerEntityId;
        speaker = speakerName == null ? "" : speakerName;
        voice = nextVoice;
        startTick = nowTick;
        return true;
    }

    public void clear() {
        seat = -1;
        speakerEntityId = -1;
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

    public int speakerEntityId() {
        return speakerEntityId;
    }

    public String speaker() {
        return speaker;
    }

    public CardVoice voice() {
        return voice;
    }
}
