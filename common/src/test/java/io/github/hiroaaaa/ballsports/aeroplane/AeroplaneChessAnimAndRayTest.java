package io.github.hiroaaaa.ballsports.aeroplane;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static io.github.hiroaaaa.ballsports.aeroplane.AirGame.*;
import static io.github.hiroaaaa.ballsports.aeroplane.AirBoard.*;
import io.github.hiroaaaa.ballsports.core.util.TableTopDownMath;

class AeroplaneChessAnimAndRayTest {
    @Test void facesAndBounce() {
        double[][] normals={{},{0,1,0},{0,0,-1},{1,0,0},{-1,0,0},{0,0,1},{0,-1,0}};
        for (int f=1;f<=6;f++) {
            double x=Math.toRadians(DIE_X[f]),z=Math.toRadians(DIE_Z[f]);
            double[] n=normals[f];
            assertEquals(1,(n[0]*Math.sin(z)+n[1]*Math.cos(z))*Math.cos(x)-n[2]*Math.sin(x),1e-9);
        }
        for (double t:new double[]{0,.55,.8,1}) assertEquals(0,bounce(t),1e-9);
        assertEquals(0,smooth(0)); assertEquals(1,smooth(1));
        assertTrue(smooth(.001)<.00001 && 1-smooth(.999)<.00001);
    }

    @Test void rayFilters() {
        AirGame a=new AirGame();
        double[] p=slot(a.planes,3);
        p[1]+=2;
        assertEquals(3,pick(a.planes,15,p,new double[]{0,-1,0}));
        assertEquals(-1,pick(a.planes,7,p,new double[]{0,-1,0}));
        assertEquals(-1,pick(a.planes,15,p,new double[]{0,1,0}));
        p[0]+=1;
        assertEquals(3,pick(a.planes,15,p,new double[]{-.5,-1,0}));
    }

    @Test void resetCamera() {
        View v=new View();
        TableTopDownMath.ZoomState zoom=new TableTopDownMath.ZoomState();
        v.cycle(); v.step(.5);
        assertTrue(v.raised>.95 && v.vertical==0);
        v.cycle(); v.step(.5);
        assertTrue(v.vertical>.95);
        zoom.adjustByScroll(1); zoom.step(.1);
        assertTrue(zoom.isZoomed());
        v.reset(); zoom.reset();
        assertFalse(zoom.isZoomed());
        assertEquals(0,v.mode);
        assertEquals(0,v.raised+v.vertical);
    }

    @Test void outerRingCompleteAndDisjointFromSprintLanes() throws Exception {
        double radius=6.8*UNIT;
        double expectedChord=2*radius*Math.sin(Math.PI/52.0);
        double[][] ring=new double[52][];
        int[] quadrants=new int[4];
        boolean[] covered=new boolean[52];

        for (int sq=0;sq<52;sq++) {
            ring[sq]=ringPoint(sq);
            assertEquals(radius,Math.hypot(ring[sq][0],ring[sq][1]),1e-9,"radius sq="+sq);
            quadrants[sq/13]++;
        }
        for (int q=0;q<4;q++) assertEquals(13,quadrants[q],"quadrant "+q);

        for (int sq=0;sq<52;sq++) {
            double[] a=ring[sq], b=ring[(sq+1)%52];
            assertEquals(expectedChord,Math.hypot(a[0]-b[0],a[1]-b[1]),1e-9,"gap after sq="+sq);
        }

        for (int c=0;c<4;c++) {
            for (int p=1;p<=50;p++) {
                int sq=square(c,p);
                covered[sq]=true;
                assertArrayEquals(ring[sq],point(c*4,p),1e-9,"c="+c+" p="+p);
            }
            for (int p=51;p<=56;p++) {
                double[] lane=point(c*4,p);
                for (int sq=0;sq<52;sq++) {
                    assertTrue(Math.hypot(lane[0]-ring[sq][0],lane[1]-ring[sq][1])>0.08,
                            "sprint lane overlap c="+c+" p="+p+" sq="+sq);
                }
            }
        }
        for (int sq=0;sq<52;sq++) assertTrue(covered[sq],"uncovered sq="+sq);

        java.awt.image.BufferedImage img=javax.imageio.ImageIO.read(
                java.util.Objects.requireNonNull(getClass().getResource("/assets/ballsports/textures/card/air.png")));
        assertEquals(2048,img.getWidth());
        assertEquals(2048,img.getHeight());

        // Check all 52 outer ring squares (especially left-side arc sq=1 yellow, sq=2 blue).
        for (int sq=0;sq<52;sq++) {
            int px=(int)Math.round((ring[sq][0]+1.0)*1024);
            int py=(int)Math.round((ring[sq][1]+1.0)*1024);
            int expected=COLORS[sq%4];
            int bestDist=Integer.MAX_VALUE;
            for (int ox=-24;ox<=24;ox+=12) for (int oy=-24;oy<=24;oy+=12) {
                int rgb=img.getRGB(px+ox,py+oy)&0xFFFFFF;
                bestDist=Math.min(bestDist,colorDist(rgb,expected));
            }
            assertTrue(bestDist<24,"ring square sq="+sq+" missing expected color "+String.format("%06X",expected));
        }

        // Check all 4 sprint lanes are pure team color with ivory center (no yellow/blue bleed on red p=51,52).
        for (int c=0;c<4;c++) {
            int expected=COLORS[c];
            for (int p=51;p<=56;p++) {
                double[] lane=point(c*4,p);
                int px=(int)Math.round((lane[0]+1.0)*1024);
                int py=(int)Math.round((lane[1]+1.0)*1024);
                int center=img.getRGB(px,py)&0xFFFFFF;
                int offsetX=(int)Math.round(48*(c%2==0?0:1));
                int offsetY=(int)Math.round(48*(c%2==0?1:0));
                int ringRgb=img.getRGB(px+offsetX,py+offsetY)&0xFFFFFF;
                assertTrue(colorDist(center,0xFFF5DB)<24 || colorDist(center,expected)<24,
                        "sprint lane center contaminated c="+c+" p="+p+" rgb="+String.format("%06X",center));
                assertTrue(colorDist(ringRgb,expected)<24,
                        "sprint lane ring wrong color c="+c+" p="+p+" rgb="+String.format("%06X",ringRgb));
            }
        }
    }

    private static int colorDist(int a,int b) {
        int dr=((a>>16)&0xFF)-((b>>16)&0xFF);
        int dg=((a>>8)&0xFF)-((b>>8)&0xFF);
        int db=(a&0xFF)-(b&0xFF);
        return Math.abs(dr)+Math.abs(dg)+Math.abs(db);
    }
}
