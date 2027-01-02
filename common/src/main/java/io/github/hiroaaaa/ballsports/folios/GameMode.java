package io.github.hiroaaaa.ballsports.folios;

import java.util.Random;

public interface GameMode {
    enum Result { PLAYING, RED, BLUE, DRAW }
    int first(Random random);
    int team(int seat);
    Result evaluate(boolean[] alive);

    GameMode PAIRS = new GameMode() {
        public int first(Random random) { return random.nextInt(2) * 2; }
        public int team(int seat) { return seat == 0 || seat == 3 ? 0 : 1; }

        public Result evaluate(boolean[] alive) {
            boolean red = alive[0] || alive[3], blue = alive[1] || alive[2];
            if (red && blue) return Result.PLAYING;
            return red ? Result.RED : blue ? Result.BLUE : Result.DRAW;
        }
    };
}
