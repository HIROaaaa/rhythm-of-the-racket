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
