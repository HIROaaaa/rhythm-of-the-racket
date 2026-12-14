package io.github.hiroaaaa.ballsports.card;

import java.nio.IntBuffer;
import net.minecraft.nbt.NbtCompound;

/** The same bounded encoding carries a public projection or a unicast seat projection. */
public final class CardSnapshot {
    private CardSnapshot() {}

    static void publish(NbtCompound tag,CardRound round) {
        if (round!=null) tag.putIntArray("tableView",encode(round.view(-1)));
    }

    static int[] encode(CardRound.View v) {
        IntBuffer b=IntBuffer.allocate(1024);
        b.put(v.phase.ordinal()).put(v.turn).put(v.button).put(v.price).put(v.color).put(v.remaining)
                .put(v.mask).put(v.min).put(v.max).put(v.points).put(v.hands.length);
        for (int[] hand:v.hands) put(b,hand);
        put(b,v.board);
        put(b,v.bottom);
        put(b,v.paid);
        put(b,v.net);
        put(b,v.flags);
        put(b,v.hint);
        b.put(v.publicOnly?1:0).put(v.leader).put(v.lastSeat).put(v.lastAction==null?-1:v.lastAction.ordinal());
        return java.util.Arrays.copyOf(b.array(),b.position());
    }
    private static void put(IntBuffer b,int[] a) { b.put(a.length).put(a); }
    private static int[] get(IntBuffer b,int limit) {
        int n=b.get();
        if (n<0 || n>limit) throw new IllegalArgumentException();
        int[] result=new int[n];
        b.get(result);
        return result;
    }
    public static CardRound.View decode(int[] data) {
        if (data.length==0) return null;
        try {
            IntBuffer b=IntBuffer.wrap(data);
            CardRound.View v=new CardRound.View();
            v.phase=CardRound.Phase.values()[b.get()];
            v.turn=b.get();
            v.button=b.get();
            v.price=b.get();
            v.color=b.get();
            v.remaining=b.get();
            v.mask=b.get();
            v.min=b.get();
            v.max=b.get();
            v.points=b.get();
            int n=b.get();
            if (n<2 || n>8) return null;
            v.hands=new int[n][];
            for (int i=0;i<n;i++) v.hands[i]=get(b,216);
            v.board=get(b,40);
            v.bottom=get(b,12);
            v.paid=get(b,n);
            v.net=get(b,n);
            v.flags=get(b,n);
            v.hint=get(b,40);
            v.publicOnly=b.get()==1;
            v.leader=b.get();
            v.lastSeat=b.get();
            int action=b.get();
            if (action>=0) v.lastAction=CardRound.Action.values()[action];
            if (v.paid.length!=n || v.net.length!=n || v.flags.length!=n) return null;
            return v;
        } catch (RuntimeException invalid) { return null; }
    }
}
