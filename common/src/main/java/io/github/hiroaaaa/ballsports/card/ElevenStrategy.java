package io.github.hiroaaaa.ballsports.card;

import static io.github.hiroaaaa.ballsports.card.CardRound.Action.*;
import static io.github.hiroaaaa.ballsports.card.CardRules.Rule.*;

/** Enumerate draws in half-points with DP memoization so server ticks stay O(1) bounded.
 * Unknown holes are exchangeable with the unseen shoe. A manual opposing bank is modeled by the table threshold. */
final class ElevenStrategy {
    private static final int[] CARD_VALUES = {1, 2, 4, 6, 8, 10, 12, 14, 16, 18, 20};

    private final int[] unseen = new int[21];
    private final CardRules rules;
    private final CardRound.View view;
    private final boolean bank;
    private int remaining = 52;

    // Memoized dealer final-score probability distribution (score 0..23) for non-banker evaluations.
    private final double[] dealerScoreDist;
    private final double[][] standCache = new double[24][6];
    private final boolean[][] standValid = new boolean[24][6];
    private final double[][][] drawCache = new double[23][6][2];
    private final boolean[][][] drawValid = new boolean[23][6][2];

    ElevenStrategy(CardRules rules, CardRound.View v) {
        this.rules = rules;
        this.view = v;
        this.bank = v.turn == 0;
        for (int c = 0; c < 52; c++) {
            unseen[value(c)]++;
        }
        for (int[] h : v.hands) {
            for (int c : h) {
                if (c >= 0) {
                    unseen[value(c)]--;
                    remaining--;
                }
            }
        }
        this.dealerScoreDist = bank ? null : computeDealerScoreDist();
    }

    private static int value(int c) {
        int r = c % 13 + 2;
        return r == 14 ? 2 : r > 10 ? 1 : 2 * r;
    }

    private int score(int points, int count) {
        return points > 22 ? 0 : count == 5 && rules.value(FIVE) > 0 ? 23 : points;
    }

    /**
     * Computes exact dealer terminal score distribution (0=bust, 1..22=half-points, 23=five-card charlie)
     * in O(threshold * 5 * 11) via dynamic programming instead of exponential recursion.
     */
    private double[] computeDealerScoreDist() {
        double[] dist = new double[24];
        if (view.hands.length == 0 || remaining <= 0) {
            dist[0] = 1.0;
            return dist;
        }
        int[] hand = view.hands[0];
        int visible = 0;
        for (int c : hand) {
            if (c >= 0) {
                visible += value(c);
            }
        }
        int startCount = Math.min(5, hand.length);
        int limit = 2 * rules.value(THRESHOLD);

        // dp[cnt][pts]: probability of reaching state (pts, cnt) while still active.
        double[][] dp = new double[6][23];
        if (hand.length > 0 && hand[0] >= 0) {
            if (visible > 22) {
                dist[0] = 1.0;
                return dist;
            }
            if (startCount >= 5 || visible >= limit) {
                dist[score(visible, startCount)] = 1.0;
                return dist;
            }
            dp[startCount][visible] = 1.0;
        } else {
            for (int k = 0; k < CARD_VALUES.length; k++) {
                int p = CARD_VALUES[k];
                if (unseen[p] <= 0) {
                    continue;
                }
                double prob = (double) unseen[p] / remaining;
                int np = visible + p;
                if (np > 22) {
                    dist[0] += prob;
                } else if (startCount >= 5 || np >= limit) {
                    dist[score(np, startCount)] += prob;
                } else {
                    dp[startCount][np] += prob;
                }
            }
        }

        double invRem = 1.0 / remaining;
        for (int cnt = startCount; cnt < 5; cnt++) {
            for (int pts = 0; pts < limit && pts <= 22; pts++) {
                double mass = dp[cnt][pts];
                if (mass <= 0.0) {
                    continue;
                }
                for (int k = 0; k < CARD_VALUES.length; k++) {
                    int p = CARD_VALUES[k];
                    if (unseen[p] <= 0) {
                        continue;
                    }
                    double nextMass = mass * (unseen[p] * invRem);
                    int np = pts + p;
                    int nc = cnt + 1;
                    if (np > 22) {
                        dist[0] += nextMass;
                    } else if (nc >= 5 || np >= limit) {
                        dist[score(np, nc)] += nextMass;
                    } else {
                        dp[nc][np] += nextMass;
                    }
                }
            }
        }
        return dist;
    }

    private double compareScores(int own, int other) {
        if (bank && other == 0) {
            return 1.0;
        }
        if (own == 0) {
            return -1.0;
        }
        if (own != other) {
            return Integer.compare(own, other);
        }
        return rules.value(DEALER_TIES) == 0 ? 0.0 : (bank ? 1.0 : -1.0);
    }

    private double stand(int points, int count) {
        int safePts = Math.min(23, Math.max(0, points));
        int safeCnt = Math.min(5, Math.max(0, count));
        if (standValid[safePts][safeCnt]) {
            return standCache[safePts][safeCnt];
        }
        int own = score(points, count);
        double result;
        if (!bank) {
            if (own == 0) {
                result = -1.0;
            } else {
                result = 0.0;
                for (int other = 0; other < 24; other++) {
                    double prob = dealerScoreDist[other];
                    if (prob > 0.0) {
                        result += prob * compareScores(own, other);
                    }
                }
            }
        } else {
            result = 0.0;
            double invRem = remaining > 0 ? (1.0 / remaining) : 0.0;
            for (int i = 1; i < view.hands.length; i++) {
                int[] hand = view.hands[i];
                int visible = 0;
                for (int c : hand) {
                    if (c >= 0) {
                        visible += value(c);
                    }
                }
                int units = view.paid[i];
                if (hand.length > 0 && hand[0] >= 0) {
                    result += units * compareScores(own, score(visible, hand.length));
                } else {
                    for (int k = 0; k < CARD_VALUES.length; k++) {
                        int p = CARD_VALUES[k];
                        if (unseen[p] <= 0) {
                            continue;
                        }
                        double chance = unseen[p] * invRem;
                        result += units * chance * compareScores(own, score(visible + p, hand.length));
                    }
                }
            }
        }
        standCache[safePts][safeCnt] = result;
        standValid[safePts][safeCnt] = true;
        return result;
    }

    private double draw(int points, int count, boolean stop) {
        if (remaining <= 0) {
            return stand(points, count);
        }
        int safePts = Math.min(22, Math.max(0, points));
        int safeCnt = Math.min(5, Math.max(0, count));
        int stopIdx = stop ? 1 : 0;
        if (drawValid[safePts][safeCnt][stopIdx]) {
            return drawCache[safePts][safeCnt][stopIdx];
        }
        double ev = 0.0;
        double invRem = 1.0 / remaining;
        for (int k = 0; k < CARD_VALUES.length; k++) {
            int p = CARD_VALUES[k];
            if (unseen[p] <= 0) {
                continue;
            }
            double chance = unseen[p] * invRem;
            int next = points + p;
            double val = stand(next, count + 1);
            if (!stop && next < 22 && count < 4) {
                val = Math.max(val, draw(next, count + 1, false));
            }
            ev += chance * val;
        }
        drawCache[safePts][safeCnt][stopIdx] = ev;
        drawValid[safePts][safeCnt][stopIdx] = true;
        return ev;
    }

    CardRound.Action best() {
        int count = view.hands[view.turn].length;
        double stand = stand(view.points, count);
        double hit = draw(view.points, count, false);
        if (view.allows(DOUBLE_DOWN) && 2 * draw(view.points, count, true) > Math.max(stand, hit)) {
            return DOUBLE_DOWN;
        }
        return hit > stand ? HIT : STAND;
    }
}
