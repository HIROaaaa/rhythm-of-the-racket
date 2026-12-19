package io.github.hiroaaaa.ballsports.sport.volleyball.core;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyHall.*;
import static org.junit.jupiter.api.Assertions.*;

class VolleyHallTest {
    @Test void rotatedHallKeepsEntrancesAndPlayingVolumeClear() {
        assertEquals(33,2*DEPTH+1);
        assertEquals(33,2*WIDTH+1);
        assertEquals(22,HEIGHT);
        for (boolean alongX : new boolean[]{true,false}) {
            Set<Integer> occupied = new HashSet<>();
            EnumSet<Part> parts = EnumSet.noneOf(Part.class);
            build((u,w,y,part) -> {
                int x=alongX ? u : -w, z=alongX ? w : u;
                assertTrue(Math.abs(x)<=16 && Math.abs(z)<=16 && y>=1 && y<=22);
                assertTrue(occupied.add((x+16)*1024+(z+16)*24+y));
                assertFalse(Math.abs(w)<=5 && Math.abs(u)<=13 && y<=16);
                assertFalse(Math.abs(u)==DEPTH && Math.abs(w)<=1 && y<=4);
                if (part==Part.CHAIR) assertTrue(u==0 && w==-7 && y==3);
                if (part==Part.SEAT) assertEquals(Math.abs(w)-10,y);
                parts.add(part);
            });
            assertEquals(EnumSet.allOf(Part.class),parts);
        }
    }
}
