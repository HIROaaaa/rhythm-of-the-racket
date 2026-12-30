package io.github.hiroaaaa.ballsports.card;

import java.nio.IntBuffer;
import net.minecraft.nbt.NbtCompound;

/** The same bounded encoding carries a public projection or a unicast seat projection. */
public final class CardSnapshot {
    private CardSnapshot() {}

    /** Private packets may precede the chunk update, which can coalesce several revisions. */
    static final class Cache {
        private CardRound.View current,pending;
        private int pendingVersion=-1,roundId,version=-1;

        void clear() {
            current = pending = null;
            pendingVersion = version = -1;
        }

        void receive(int revision,int incoming,CardRound.View decoded) {
            if (incoming<revision || incoming<pendingVersion) return;
            if (decoded==null || decoded.publicOnly || decoded.spectator) return;
            pending=decoded;
            pendingVersion=incoming;
            promote(revision);
        }

        private void promote(int revision) {
            if (pending==null || pendingVersion>revision) return;
            if (pendingVersion==revision) {
                current=pending;
                version=revision;
            }
            pending=null;
        }

        void update(int revision,int id,CardRound.View pub) {
            if (id!=roundId || pub==null) current=null;
            roundId=id;
            promote(revision);
        }

        void result(int revision,int seat,CardRound.View pub) {
            if (!waiting(revision) || pub==null || pub.phase!=CardRound.Phase.RESULT) return;
            CardRound.View previous=current;
            current=null;
            if (seat<0 || seat>=pub.hands.length || pub.hands[seat].length==0
                    || pub.hands[seat][0]!=CardRound.BACK) return;
            // Retain only this seat's concealed cards while the result unicast is in flight.
            current=decode(encode(pub));
            current.publicOnly=false;
            current.hands[seat]=previous.hands[seat];
        }

        CardRound.View hand(CardRound.View pub) { return current==null?pub:current; }
        boolean waiting(int revision) { return current!=null && version!=revision; }
    }

    static final class Spectators {
        private CardRound.View cards,pending;
        private int version=-1,pendingVersion=-1;

        void clear() {
            cards = pending = null;
            pendingVersion = version = -1;
        }

        void receive(int incoming,CardRound.View view) {
            if (incoming<pendingVersion) return;
            pendingVersion=incoming;
            pending=view!=null && view.spectator?view:null;
            if (pending==null) cards=null;
        }

        CardRound.View get(int revision,int seat,boolean enabled) {
            if (pending!=null && revision>=pendingVersion) {
                version=pendingVersion;
                cards=pending;
                pending=null;
            }
            if (revision!=version || seat>=0 || !enabled) cards=null;
            return cards;
        }
    }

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
        b.put(v.spectator?2:v.publicOnly?1:0).put(v.leader).put(v.lastSeat).put(v.lastAction==null?-1:v.lastAction.ordinal());
        b.put(v.direction).put(v.splitOffset).put(v.lap).put(v.vulnerable);
        b.put(v.challengeFrom).put(v.challengeTarget).put(v.challengeColor);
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
            int role=b.get();
            v.publicOnly=role==1;
            v.spectator=role==2;
            v.leader=b.get();
            v.lastSeat=b.get();
            int action=b.get();
            if (action>=0) v.lastAction=CardRound.Action.values()[action];
            if (b.hasRemaining()) {
                v.direction=b.get();
                v.splitOffset=b.get();
                v.lap=b.get();
                v.vulnerable=b.get();
                if (b.hasRemaining()) {
                    v.challengeFrom=b.get();
                    v.challengeTarget=b.get();
                    v.challengeColor=b.get();
                }
            }
            if (v.paid.length!=n || v.net.length!=n || v.flags.length!=n) return null;
            return v;
        } catch (RuntimeException invalid) { return null; }
    }
}
