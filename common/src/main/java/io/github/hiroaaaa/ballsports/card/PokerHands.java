package io.github.hiroaaaa.ballsports.card;

import java.util.*;

final class PokerHands {
    private PokerHands() {}

    // Category followed by five descending tie breakers, four bits per rank.
    static int rank(List<Integer> cards) {
        int[] count=new int[15];
        int mask=0;
        boolean flush=true;
        for (int c:cards) {
            int r=c%13+2;
            count[r]++;
            mask|=1<<r;
            flush &= c/13==cards.get(0)/13;
        }
        int size=cards.size(), high=0;
        if (count[14]>0) mask|=2;
        int run=(1<<size)-1;
        for (int r=14;r>=size;r--) if ((mask>>(r-size+1)&run)==run) { high=r; break; }
        int groups=0,kickers=0,pairs=0;
        for (int copies=4;copies>0;copies--) for (int r=14;r>=2;r--) {
            if (count[r]!=copies) continue;
            groups=Math.max(groups,copies);
            if (copies==2) pairs++;
            kickers=kickers*16+r;
        }
        if (size==3) {
            if (groups==3) return (5<<20)+kickers;
            if (flush && high>0) return (4<<20)+high;
            if (flush) return (3<<20)+kickers;
            if (high>0) return (2<<20)+high;
            return (pairs<<20)+kickers;
        }
        if (flush && high>0) return ((high==14?9:8)<<20)+high;
        if (groups==4) return (7<<20)+kickers;
        if (groups==3 && pairs==1) return (6<<20)+kickers;
        if (flush) return (5<<20)+kickers;
        if (high>0) return (4<<20)+high;
        return ((groups==3?3:pairs)<<20)+kickers;
    }
    static int best(List<Integer> hole,List<Integer> board) {
        List<Integer> seven=new ArrayList<>(board);
        seven.addAll(hole);
        if (seven.size()==5) return rank(seven);
        int best=0;
        if (seven.size()==6) {
            for (int i=0;i<6;i++) {
                List<Integer> five=new ArrayList<>(seven);
                five.remove(i);
                best=Math.max(best,rank(five));
            }
            return best;
        }
        for (int i=0;i<7;i++) for (int j=0;j<i;j++) {
            List<Integer> five=new ArrayList<>(seven);
            five.remove(i);
            five.remove(j);
            best=Math.max(best,rank(five));
        }
        return best;
    }

    /** Zero-allocation 5-card evaluator reusing a caller-provided int[15] scratch buffer. */
    static int rank5(int c0, int c1, int c2, int c3, int c4, int[] count) {
        for (int r = 2; r <= 14; r++) count[r] = 0;
        int r0 = c0 % 13 + 2;
        int r1 = c1 % 13 + 2;
        int r2 = c2 % 13 + 2;
        int r3 = c3 % 13 + 2;
        int r4 = c4 % 13 + 2;
        count[r0]++;
        count[r1]++;
        count[r2]++;
        count[r3]++;
        count[r4]++;
        int mask = (1 << r0) | (1 << r1) | (1 << r2) | (1 << r3) | (1 << r4);
        if (count[14] > 0) mask |= 2;
        int s0 = c0 / 13;
        boolean flush = (c1 / 13 == s0) && (c2 / 13 == s0) && (c3 / 13 == s0) && (c4 / 13 == s0);
        int high = 0;
        for (int r = 14; r >= 5; r--) {
            if (((mask >> (r - 4)) & 31) == 31) {
                high = r;
                break;
            }
        }
        int groups = 0, kickers = 0, pairs = 0;
        for (int copies = 4; copies > 0; copies--) {
            for (int r = 14; r >= 2; r--) {
                if (count[r] != copies) continue;
                if (copies > groups) groups = copies;
                if (copies == 2) pairs++;
                kickers = (kickers << 4) + r;
            }
        }
        if (flush && high > 0) return ((high == 14 ? 9 : 8) << 20) + high;
        if (groups == 4) return (7 << 20) + kickers;
        if (groups == 3 && pairs == 1) return (6 << 20) + kickers;
        if (flush) return (5 << 20) + kickers;
        if (high > 0) return (4 << 20) + high;
        return ((groups == 3 ? 3 : pairs) << 20) + kickers;
    }

    /** Zero-allocation best 5-of-N (N in 5..7) evaluator reusing int[7] and int[15] scratch buffers. */
    static int bestInt(int h0, int h1, int[] board, int boardLen, int[] seven, int[] count) {
        int n = boardLen + 2;
        for (int i = 0; i < boardLen; i++) seven[i] = board[i];
        seven[boardLen] = h0;
        seven[boardLen + 1] = h1;
        if (n == 5) {
            return rank5(seven[0], seven[1], seven[2], seven[3], seven[4], count);
        }
        int best = 0;
        if (n == 6) {
            for (int skip = 0; skip < 6; skip++) {
                int a = skip == 0 ? seven[1] : seven[0];
                int b = skip <= 1 ? seven[2] : seven[1];
                int c = skip <= 2 ? seven[3] : seven[2];
                int d = skip <= 3 ? seven[4] : seven[3];
                int e = skip <= 4 ? seven[5] : seven[4];
                int v = rank5(a, b, c, d, e, count);
                if (v > best) best = v;
            }
            return best;
        }
        for (int i = 0; i < 7; i++) {
            for (int j = 0; j < i; j++) {
                int c0 = -1, c1 = -1, c2 = -1, c3 = -1, c4 = -1;
                int idx = 0;
                for (int k = 0; k < 7; k++) {
                    if (k == i || k == j) continue;
                    int card = seven[k];
                    if (idx == 0) c0 = card;
                    else if (idx == 1) c1 = card;
                    else if (idx == 2) c2 = card;
                    else if (idx == 3) c3 = card;
                    else c4 = card;
                    idx++;
                }
                int v = rank5(c0, c1, c2, c3, c4, count);
                if (v > best) best = v;
            }
        }
        return best;
    }

    // Count weaker three-card combinations by rank. Each distinct non-run has 60 non-flush suits.
    static double threeCardPercentile(int rank) {
        int category=rank>>20;
        if (category==0) {
            int h=rank>>8,m=(rank>>4)&15,l=rank&15;
            int below=(h-2)*(h-3)*(h-4)/6+(m-2)*(m-3)/2+l-2;
            int runs=h-4+(h==14?1:0);
            return (below-runs+.5)*60/22100.0;
        }
        if (category==1) {
            int pair=(rank>>4)&15,kicker=rank&15;
            int below=(pair-2)*12+kicker-2-(kicker>pair?1:0);
            return (16440+(below+.5)*24)/22100.0;
        }
        return category==2?.93:category==3?.97:.995;
    }

    static int compare(int a,int b,boolean special) {
        if (special && a==0x532 && b>>20==5) return 1;
        if (special && b==0x532 && a>>20==5) return -1;
        return Integer.compare(a,b);
    }

    /** Slice at each distinct contribution. Odd chips start left of the button. */
    static int[] pots(int[] paid,boolean[] folded,int[] ranks,int button) {
        int[] levels=paid.clone(),result=new int[paid.length];
        Arrays.sort(levels);
        int prev=0;
        for (int level:levels) {
            if (prev==level) continue;
            int best=-1,pot=0;
            List<Integer> winners=new ArrayList<>();
            for (int k=1;k<=paid.length;k++) {
                int i=(button+k)%paid.length;
                if (paid[i]<level) continue;
                pot+=level-prev;
                if (folded[i] || ranks[i]<best) continue;
                if (ranks[i]>best) winners.clear();
                best=ranks[i];
                winners.add(i);
            }
            if (winners.isEmpty()) {
                for (int i=0;i<paid.length;i++) if (paid[i]>=level) result[i]+=level-prev;
            } else for (int j=0;j<winners.size();j++)
                result[winners.get(j)]+=pot/winners.size()+(j<pot%winners.size()?1:0);
            prev=level;
        }
        return result;
    }
}
