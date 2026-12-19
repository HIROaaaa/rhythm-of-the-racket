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
}
