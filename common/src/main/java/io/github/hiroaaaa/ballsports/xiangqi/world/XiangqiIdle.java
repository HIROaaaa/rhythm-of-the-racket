package io.github.hiroaaaa.ballsports.xiangqi.world;

import java.util.UUID;

final class XiangqiIdle {
    private XiangqiIdle() {}

    static boolean canSleep(boolean playing, UUID[] maids, UUID[] owners) {
        return !playing && maids[0] == null && maids[1] == null && owners[0] == null && owners[1] == null;
    }
}
