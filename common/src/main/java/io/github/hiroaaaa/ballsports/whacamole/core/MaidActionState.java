package io.github.hiroaaaa.ballsports.whacamole.core;

/**
 * Six expressive maid animation states synced lightly from server to client.
 */
public enum MaidActionState {
    NONE(0, 0),
    READY(1, 0),
    SMASH(2, 8),
    FEVER_RUSH(3, 6),
    CHEER(4, 34),
    BOMBED_DIZZY(5, 12), // 0.6s stun
    MISS_POUT(6, 12);

    private final int id;
    private final int defaultDurationTicks;

    MaidActionState(int id, int defaultDurationTicks) {
        this.id = id;
        this.defaultDurationTicks = defaultDurationTicks;
    }

    public int getId() {
        return id;
    }

    public int getDefaultDurationTicks() {
        return defaultDurationTicks;
    }

    public static MaidActionState byId(int id) {
        MaidActionState[] vals = values();
        if (id >= 0 && id < vals.length) {
            return vals[id];
        }
        return NONE;
    }
}
