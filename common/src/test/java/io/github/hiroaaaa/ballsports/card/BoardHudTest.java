package io.github.hiroaaaa.ballsports.card;

import io.github.hiroaaaa.ballsports.aeroplane.AirGame;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;
import java.awt.image.BufferedImage;
import java.util.*;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static io.github.hiroaaaa.ballsports.card.StarlightParty.*;
import static io.github.hiroaaaa.ballsports.card.BoardHud.*;

class BoardHudTest {
    @Test void icons() throws Exception {
        Set<String> paths=new HashSet<>();
        for (BoardIcon id:BoardIcon.values()) {
            assertTrue(paths.add(id.path()));
            BufferedImage image=ImageIO.read(Objects.requireNonNull(getClass().getResource("/assets/ballsports/"+id.path())));
            assertEquals(16,image.getWidth());
            assertEquals(16,image.getHeight());
            assertTrue(Arrays.stream(image.getRGB(0,0,16,16,null,0,16)).filter(rgb->rgb!=0).count()>40);
        }
        assertEquals(31,paths.size());
        assertEquals(Arrays.asList(BoardIcon.DOUBLE_DIE,BoardIcon.PRECISION,BoardIcon.FLUTE,BoardIcon.SCROLL,BoardIcon.SHIELD),
                Arrays.asList(BoardIcon.item(1),BoardIcon.item(2),BoardIcon.item(3),BoardIcon.item(4),BoardIcon.item(5)));
        for (int i=0;i<4;i++) {
            assertEquals(new BoardIcon[]{BoardIcon.RED,BoardIcon.YELLOW,BoardIcon.BLUE,BoardIcon.GREEN}[i],BoardIcon.plane(i));
            assertEquals(new BoardIcon[]{BoardIcon.HAT,BoardIcon.CAR,BoardIcon.SAIL,BoardIcon.CROWN}[i],BoardIcon.token(i));
        }
        for (int i=0;i<32;i++) assertNotNull(BoardIcon.estate(i));
    }

    @Test void safeArea() {
        for (int[] size:new int[][]{{854,480},{1024,768},{1280,720},{1366,768},{1600,900},{1920,1080},
                {2560,1440},{3440,1440},{3840,2160}}) for (int gui=1;gui<=4;gui++) {
            int w=size[0]/gui,h=size[1]/gui;
            Layout l=new Layout(w,h);
            List<Rect> areas=new ArrayList<>(Arrays.asList(l.seats));
            Collections.addAll(areas,l.top,l.notice,l.actions,l.feed,l.hover,l.board,l.keys);
            for (Rect a:areas) {
                assertTrue(a.x>=0 && a.y>=0 && a.w>0 && a.h>0);
                assertTrue((a.x+a.w)*l.scale<=w && (a.y+a.h)*l.scale<=h);
                for (Rect b:areas) if (a!=b)
                    assertTrue(a.x+a.w<=b.x || b.x+b.w<=a.x || a.y+a.h<=b.y || b.y+b.h<=a.y);
            }
            assertTrue(l.keys.y*l.scale+18*l.scale<=h-Math.min(52,h/4));
            assertTrue(l.board.w*l.scale>w*.5 && l.board.h*l.scale>h*.53);
            assertTrue(l.board.y*l.scale<h/2 && (l.board.y+l.board.h)*l.scale>h/2);
        }
    }

    @Test void timedFeed() {
        Feed f=new Feed();
        for (int i=0;i<6;i++) f.add(Event.RENT,1,i,i);
        Feed copy=new Feed();
        copy.restore(f.snapshot(6));
        assertEquals(4,copy.entries.size());
        Entry e=copy.entries.getFirst();
        assertEquals(2,e.value);
        assertEquals(0f,e.opacity(2));
        assertEquals(1f,e.opacity(12));
        assertEquals(.5f,e.opacity(152));
        copy.expire(162);
        assertEquals(3,copy.entries.size());
        copy.expire(165);
        assertTrue(copy.entries.isEmpty());
    }

    @Test void fullBag() {
        Random r=new Random(4);
        for (int slot=0;slot<=3;slot++) {
            StarlightParty g=new StarlightParty();
            g.start(3,r);
            g.phase=SHOP;
            g.pos[0]=2;
            for (int i=0;i<3;i++) g.bag[i]=i+1;
            int[] expected=g.bag.clone();
            assertTrue(g.act(0,5,r));
            assertEquals(REPLACE,g.phase);
            assertEquals(10,g.coins[0]);
            StarlightParty copy=new StarlightParty();
            copy.restore(g.snapshot());
            assertFalse(copy.act(0,4,r));
            assertTrue(copy.act(0,slot,r));
            if (slot!=0) expected[slot-1]=5;
            assertArrayEquals(expected,copy.bag);
            assertEquals(slot==0?10:6,copy.coins[0]);
            assertEquals(LAND,copy.phase);
            copy.pos[0]=1;
            copy.land(new Random() { @Override public int nextInt(int bound) { return 1; } });
            assertEquals(REPLACE,copy.phase);
            assertTrue(copy.act(0,0,r));
            assertArrayEquals(expected,copy.bag);
            assertEquals(LAND,copy.phase);
        }
    }

    @Test void quickGame() {
        assertEquals(12,delay(18,true));
        assertEquals(18,delay(18,false));
        Random r=new Random(17);
        for (int tier=0;tier<=4;tier++) {
            StarlightParty g=new StarlightParty();
            g.start(15,r);
            for (int tick=0;tick<30000 && g.active();tick++) g.tick(r,15,tier,true);
            assertEquals(WON,g.phase);
            assertEquals(10,g.round);
        }
    }

    @Test void quickEstateAndFlight() {
        Random r=new Random(42);
        Monopoly m=new Monopoly();
        m.limit=30;
        m.start(15,0);
        AirGame air=new AirGame();
        air.start(15,0);
        for (int tick=1;tick<100000 && (m.active() || air.phase!=AirGame.WON);tick++) {
            if (m.active() && !m.advance(r,tick,true) && m.duration()==0 && tick-Math.max(m.since,m.changed)>=delay(18,true))
                assertTrue(m.act(m.choose(3,r),r,tick));
            if (air.phase==AirGame.WON || air.advance(tick,delay(air.duration,true)) || tick-air.since<delay(15,true)) continue;
            if (air.phase==AirGame.ROLL) air.roll(1+r.nextInt(6),tick);
            else if (air.phase==AirGame.PICK) air.move(air.choose(MaidPingPongDifficulty.NORMAL,r),tick);
        }
        assertEquals(Monopoly.WON,m.phase);
        assertEquals(AirGame.WON,air.phase);
    }

    @Test void debtOrder() {
        Monopoly m=new Monopoly();
        m.start(3,0);
        m.owner[1]=m.owner[31]=0;
        m.houses[31]=1;
        assertArrayEquals(new int[]{Monopoly.LOAN+1,Monopoly.SELL+31},m.funding());
    }

    @Test void keysBarFloatingAndNameSpacing() {
        assertFalse(BoardHud.keysBarHasBackground());
        assertFalse(BoardHud.shouldSendViewToast(true));
        assertTrue(BoardHud.shouldSendViewToast(false));
        assertEquals(4,BoardHud.NAME_GAP);
        // Verify >= 4px safe spacing between name text, AI badge, and right icon in all combinations.
        assertTrue(BoardHud.TEXT_OFFSET+BoardHud.seatNameTextWidth(true,true)+BoardHud.NAME_GAP<=BoardHud.AI_BADGE_WITH_RIGHT_X);
        assertTrue(BoardHud.AI_BADGE_WITH_RIGHT_X+BoardHud.AI_BADGE_WIDTH+BoardHud.NAME_GAP<=BoardHud.RIGHT_ICON_OFFSET);
        assertTrue(BoardHud.TEXT_OFFSET+BoardHud.seatNameTextWidth(true,false)+BoardHud.NAME_GAP<=BoardHud.AI_BADGE_NO_RIGHT_X);
        assertTrue(BoardHud.TEXT_OFFSET+BoardHud.seatNameTextWidth(false,true)+BoardHud.NAME_GAP<=BoardHud.RIGHT_ICON_OFFSET);
        assertEquals(BoardHud.SEAT_INNER_WIDTH-BoardHud.TEXT_OFFSET,BoardHud.seatNameTextWidth(false,false));

        java.util.function.ToIntFunction<String> measure=s->s.codePoints().map(c->c<128?6:10).sum();
        assertEquals("Alice",BoardHud.truncate("Alice",BoardHud.seatNameTextWidth(true,true),measure));
        String longName="▶ 1 VeryLongPlayerOrMaidName12345";
        int maxW=BoardHud.seatNameTextWidth(true,true);
        String clipped=BoardHud.truncate(longName,maxW,measure);
        assertTrue(clipped.endsWith("…"));
        assertTrue(measure.applyAsInt(clipped)<=maxW);
        String longCjk="▶ 2 博丽灵梦超级无敌长昵称测试";
        String clippedCjk=BoardHud.truncate(longCjk,maxW,measure);
        assertTrue(clippedCjk.endsWith("…"));
        assertTrue(measure.applyAsInt(clippedCjk)<=maxW);
    }
}
