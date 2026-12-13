package io.github.hiroaaaa.ballsports.card;

import java.util.*;

final class LandlordPlay {
    enum Kind { SINGLE, PAIR, TRIPLE, WITH_ONE, WITH_TWO, RUN, PAIRS, PLANE, SINGLES, DOUBLES, FOUR_TWO, FOUR_PAIRS, BOMB, ROCKET }
    final Kind kind;
    final int rank, length;

    private LandlordPlay(Kind kind,int rank,int length) {
        this.kind=kind;
        this.rank=rank;
        this.length=length;
    }
    static int rank(int card) { return card>=52 ? card-39 : (card%13+12)%13; }
    boolean bomb() { return kind==Kind.BOMB || kind==Kind.ROCKET; }
    boolean beats(LandlordPlay last) {
        if (last==null) return true;
        if (kind!=last.kind) return bomb() && kind.ordinal()>last.kind.ordinal();
        if (length!=last.length) return bomb() && length>last.length;
        return rank>last.rank;
    }

    static LandlordPlay read(List<Integer> cards) {
        int[] freq=new int[15];
        for (int card:cards) freq[rank(card)]++;
        int size=cards.size();
        if (size==0) return null;
        if (freq[13]>0 && freq[14]>0 && freq[13]+freq[14]==size)
            return new LandlordPlay(Kind.ROCKET,freq[14],size);
        int first=0;
        while (freq[first]==0) first++;
        if (freq[first]==size) return new LandlordPlay(size>=4 ? Kind.BOMB : Kind.values()[size-1],first,size);
        for (int k=1;k<=3;k++) {
            int span=size/k;
            if (size%k!=0 || span<(k==1?5:k==2?3:2) || first+span>12) continue;
            int j=first;
            while (j<first+span && freq[j]==k) j++;
            if (j==first+span) return new LandlordPlay(k==1?Kind.RUN:k==2?Kind.PAIRS:Kind.PLANE,first,size);
        }
        for (int core=4;core>=3;core--) for (int wing=1;wing<=2;wing++) {
            int unit=core==4 ? 4+2*wing : 3+wing;
            int span=size/unit;
            if (span==0 || size%unit!=0 || core==4 && span!=1) continue;
            for (int start=0;start+span<=(span==1?15:12);start++) {
                boolean ok=true;
                for (int i=0;i<15;i++) {
                    if (i>=start && i<start+span) ok &= freq[i]==core;
                    else if (wing==2) ok &= freq[i]==0 || freq[i]==2;
                }
                if (ok) {
                    Kind type=core==4 ? (wing==1?Kind.FOUR_TWO:Kind.FOUR_PAIRS)
                            : span==1 ? (wing==1?Kind.WITH_ONE:Kind.WITH_TWO)
                            : (wing==1?Kind.SINGLES:Kind.DOUBLES);
                    return new LandlordPlay(type,start,size);
                }
            }
        }
        return null;
    }

    // Construct matching bodies and wings by rank instead of enumerating hand subsets.
    static int[] suggest(List<Integer> hand,LandlordPlay last) {
        List<List<Integer>> bins=new ArrayList<>();
        for (int i=0;i<15;i++) bins.add(new ArrayList<>());
        for (int i=0;i<hand.size();i++) bins.get(rank(hand.get(i))).add(i);
        if (last==null) {
            if (read(hand)!=null) return java.util.stream.IntStream.range(0,hand.size()).toArray();
            for (List<Integer> bin:bins) if (!bin.isEmpty()) return new int[]{bin.get(0)};
        } else if (!last.bomb()) {
            int width,wing=0;
            switch (last.kind) {
                case SINGLE: case RUN: width=1; break;
                case PAIR: case PAIRS: width=2; break;
                case WITH_ONE: case SINGLES: width=3; wing=1; break;
                case WITH_TWO: case DOUBLES: width=3; wing=2; break;
                case FOUR_TWO: width=4; wing=1; break;
                case FOUR_PAIRS: width=4; wing=2; break;
                default: width=3;
            }
            int span=width==4 ? 1 : last.length/(width+wing);
            for (int start=last.rank+1;start+span<=(span==1?15:12);start++) {
                List<Integer> ids=new ArrayList<>();
                for (int j=start;j<start+span;j++) if (bins.get(j).size()>=width)
                    ids.addAll(bins.get(j).subList(0,width));
                if (ids.size()!=width*span) continue;
                for (int j=0;j<15 && ids.size()<last.length;j++) {
                    if (j>=start && j<start+span) continue;
                    List<Integer> bin=bins.get(j);
                    int count=wing==2 ? (bin.size()>=2?2:0) : Math.min(bin.size(),last.length-ids.size());
                    ids.addAll(bin.subList(0,count));
                }
                if (ids.size()==last.length) {
                    List<Integer> cards=new ArrayList<>();
                    for (int id:ids) cards.add(hand.get(id));
                    LandlordPlay p=read(cards);
                    if (p!=null && p.beats(last)) return CardRound.array(ids);
                }
            }
        }
        for (int k=4;k<=12;k++) for (int r=0;r<15;r++)
            if (bins.get(r).size()>=k && new LandlordPlay(Kind.BOMB,r,k).beats(last))
                return CardRound.array(bins.get(r).subList(0,k));
        for (int k=2;k<=6;k++) for (int red=1;red<k;red++) {
            if (bins.get(13).size()<k-red || bins.get(14).size()<red
                    || !new LandlordPlay(Kind.ROCKET,red,k).beats(last)) continue;
            List<Integer> ids=new ArrayList<>(bins.get(13).subList(0,k-red));
            ids.addAll(bins.get(14).subList(0,red));
            return CardRound.array(ids);
        }
        return new int[0];
    }
}
