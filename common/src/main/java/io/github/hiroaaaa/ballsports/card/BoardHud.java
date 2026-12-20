package io.github.hiroaaaa.ballsports.card;

import java.util.ArrayDeque;
import java.util.Deque;

public final class BoardHud {
    private BoardHud() {}
    public static int delay(int ticks,boolean fast) { return fast?(ticks*2+2)/3:ticks; }

    public static final class Rect {
        public final int x,y,w,h;
        Rect(int x,int y,int w,int h) { this.x=x; this.y=y; this.w=w; this.h=h; }
    }
    public static final class Layout {
        public final Rect[] seats=new Rect[4];
        public final Rect top,notice,hover,feed,keys,actions,board;
        public final float scale;
        public Layout(int width,int height) {
            // Keep the vanilla hotbar and survival meters below the tabletop controls.
            height-=Math.min(52,height/4);
            scale=Math.min(1,Math.min(width/640f,height/360f));
            int w=Math.max(640,Math.round(width/scale)),h=Math.max(360,Math.round(height/scale));
            for (int i=0;i<4;i++) seats[i]=new Rect(4,4+60*i,148,58);
            hover=new Rect(4,h-116,148,90);
            keys=new Rect(4,h-22,w-8,18);
            top=new Rect(w/2-160,4,320,42);
            notice=new Rect(w/2-126,49,252,20);
            actions=new Rect(w-152,74,148,134);
            feed=new Rect(w-152,h-110,148,84);
            board=new Rect(156,72,w-312,h-98);
        }
    }

    public enum Event {
        CLAIM, RENT, BUILD, SELL, LOAN, REDEEM, ITEM, HIT, FLY, HOP, STEAL,
        STAR, SPRINT, JAIL, DRAW, PRIZE, OUT, WIN, TRIPLE;
        public boolean major() { return ordinal()>=STAR.ordinal(); }
    }
    public static final class Entry {
        public final Event event;
        public final int seat,value;
        public final long time;
        Entry(Event event,int seat,int value,long time) {
            this.event=event; this.seat=seat; this.value=value; this.time=time;
        }
        public float opacity(double now) {
            double age=now-time;
            return (float)Math.max(0,Math.min(1,Math.min(age/5,(160-age)/20)));
        }
    }
    public static final class Feed {
        public final Deque<Entry> entries=new ArrayDeque<Entry>();
        public void expire(long now) {
            while (!entries.isEmpty() && now-entries.getFirst().time>=160) entries.removeFirst();
        }
        public void add(Event event,int seat,int value,long now) {
            expire(now);
            if (entries.size()==4) entries.removeFirst();
            entries.addLast(new Entry(event,seat,value,now));
        }
        public long[] snapshot(long now) {
            long[] data=new long[entries.size()*4];
            int n=0;
            for (Entry e:entries) if (now-e.time<160) {
                data[n++]=e.event.ordinal(); data[n++]=e.seat; data[n++]=e.value; data[n++]=e.time;
            }
            return java.util.Arrays.copyOf(data,n);
        }
        public void restore(long[] data) {
            entries.clear();
            for (int i=0;i+3<data.length;i+=4)
                if (data[i]>=0 && data[i]<Event.values().length && data[i+1]>=0 && data[i+1]<4)
                    add(Event.values()[(int)data[i]],(int)data[i+1],(int)data[i+2],data[i+3]);
        }
    }
}
