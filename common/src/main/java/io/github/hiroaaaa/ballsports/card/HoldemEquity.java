package io.github.hiroaaaa.ballsports.card;

import java.util.*;

/** Bounded rollouts from an independent deck containing only unknown cards. */
final class HoldemEquity {
    private HoldemEquity() {}

    static double odds(int call,int pot) {
        return call==0?0:(double)call/(pot+call);
    }

    static double opening(int a,int b) {
        int high=Math.max(a%13,b%13)+2,low=Math.min(a%13,b%13)+2;
        if (high==low) return .50+.029*(high-2);
        return .30+.021*(high-2)+.011*(low-2)+(a/13==b/13?.03:0)
                + (high-low<=2 && high<12?.025:0);
    }

    private static int draw(Random random,long used) {
        int card;
        do { card=random.nextInt(52); } while ((used & (1L<<card))!=0);
        return card;
    }

    // A larger candidate pool models a tighter range. Rank candidates before dealing future streets.
    private static void pickOpponent(Random rng, long used, int[] boardArr, int boardLen,
                                     int candidates, int[] outPair, int[] seven, int[] count) {
        int bestA = 0, bestB = 1;
        double strength = -1.0;
        for (int i = 0; i < candidates; i++) {
            int a = draw(rng, used);
            int b = draw(rng, used | (1L << a));
            double score = boardLen == 0
                    ? opening(a, b)
                    : PokerHands.bestInt(a, b, boardArr, boardLen, seven, count);
            if (score > strength) {
                bestA = a;
                bestB = b;
                strength = score;
            }
        }
        outPair[0] = bestA;
        outPair[1] = bestB;
    }

    static double sample(List<Integer> hero,List<Integer> board,int callers,double loose,int trials,Random rng) {
        int h0 = hero.get(0).intValue();
        int h1 = hero.get(1).intValue();
        int boardLen = board.size();
        int[] boardArr = new int[5];
        long known = (1L << h0) | (1L << h1);
        for (int i = 0; i < boardLen; i++) {
            int c = board.get(i).intValue();
            boardArr[i] = c;
            known |= 1L << c;
        }
        int oppCount = Math.max(0, callers + 1);
        int[] oppA = new int[oppCount];
        int[] oppB = new int[oppCount];
        int[] pairScratch = new int[2];
        int[] river = new int[5];
        int[] seven = new int[7];
        int[] count = new int[15];
        double wins = 0.0;
        for (int t = 0; t < trials; t++) {
            long used = known;
            for (int i = 0; i < oppCount; i++) {
                int candidates = i > 0 ? 6 : (rng.nextDouble() < loose ? 1 : 8);
                pickOpponent(rng, used, boardArr, boardLen, candidates, pairScratch, seven, count);
                oppA[i] = pairScratch[0];
                oppB[i] = pairScratch[1];
                used |= (1L << pairScratch[0]) | (1L << pairScratch[1]);
            }
            for (int i = 0; i < boardLen; i++) {
                river[i] = boardArr[i];
            }
            for (int r = boardLen; r < 5; r++) {
                int c = draw(rng, used);
                used |= 1L << c;
                river[r] = c;
            }
            int rank = PokerHands.bestInt(h0, h1, river, 5, seven, count);
            int ties = 1;
            for (int i = 0; i < oppCount; i++) {
                int other = PokerHands.bestInt(oppA[i], oppB[i], river, 5, seven, count);
                if (other > rank) {
                    ties = 0;
                    break;
                }
                if (other == rank) {
                    ties++;
                }
            }
            if (ties > 0) wins += 1.0 / ties;
        }
        return wins / trials;
    }
}
