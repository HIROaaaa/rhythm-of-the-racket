package io.github.hiroaaaa.ballsports.sport.soccer;

import io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerBroadcastView;
import static io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerBroadcastView.Angle.*;
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class SoccerBroadcastViewTest {
    @Test void priorityAndRoof() {
        assertEquals(CLOSE,view(4.99,0).angle);
        assertEquals(BOX,view(5,0).angle);
        assertEquals(BOX,view(6,8).angle);
        assertEquals(WING,view(Math.sqrt(19),9).angle);
        assertEquals(WING,view(23,9).angle);
        assertEquals(LONG,view(13,0).angle);
        assertEquals(6.5,new SoccerBroadcastView(2,0,22,15,6,0,.5,true).y);
        assertEquals(1.96,.35+SoccerBroadcastView.clearance(2.2-.35),1e-6);
    }

    private SoccerBroadcastView view(double depth,double width) {
        return new SoccerBroadcastView(22-depth,width,22,21,1,0,0,false);
    }

    @Test void framingAcrossBothHalves() {
        for(double[] c:new double[][]{{2,0},{4,2},{1,12},{Math.sqrt(19),9},{10,3},{6,8},{24,4},{13,0}}) {
            double min=10,max=0,angle=0,vert=0;
            for(int dir:new int[]{1,-1}) for(int side:new int[]{1,-1}) for(int t=0;t<=40;t++) {
                double p=t/40., ku=(32-c[0])*dir, kw=side*c[1];
                double u=ku+dir*c[0]*p, y=.19+1.8*Math.sin(2.5*p), w=kw*(1-p)-side*2*p;
                SoccerBroadcastView v=new SoccerBroadcastView(ku,kw,32*dir,u,y,w,p,false);
                assertTrue(dir*v.u<=30.8 && (v.w-kw)*v.side>0 && v.y>=2.6 && v.y<=4.6);
                double shotU = dir*c[0], shotW = -kw;
                double lateral = Math.abs((v.u-ku)*shotW-(v.w-kw)*shotU)/Math.hypot(shotU,shotW);
                assertTrue(lateral > 4, "camera must stay beside the shot line");
                min=Math.min(v.y,min);
                max=Math.max(v.y,max);
                for(double[] target:new double[][]{{ku,0,kw},{ku,1.8,kw},{u,y,w},{32*dir,1.3,0},
                        {32*dir,0,-3.4},{32*dir,2.9,3.4},{32*dir,0,3.4},{32*dir,2.9,-3.4}}) {
                    double du=target[0]-v.u, dw=target[2]-v.w;
                    double fu=v.focusU-v.u,fw=v.focusW-v.w;
                    double horizontal=Math.toDegrees(Math.abs(Math.atan2(du*fw-dw*fu,du*fu+dw*fw)));
                    double vertical=Math.toDegrees(Math.abs(Math.atan2(target[1]-v.y,Math.hypot(du,dw))
                            - Math.atan2(v.focusY-v.y,Math.hypot(fu,fw))));
                    double h=Math.hypot(fu,fw), fy=v.focusY-v.y, length=Math.hypot(h,fy);
                    double dy=target[1]-v.y, along=(du*fu+dw*fw)/h;
                    double forward=(along*h+dy*fy)/length;
                    double across=(du*fw-dw*fu)/h;
                    double up=(dy*h-along*fy)/length;
                    assertTrue(forward>0 && Math.abs(across)<forward*Math.tan(Math.toRadians(49))
                            && Math.abs(up)<forward*Math.tan(Math.toRadians(35)), "depth "+c[0]+" forward "+forward);
                    vert=Math.max(vert,Math.toDegrees(Math.atan2(Math.abs(up),forward)));
                    angle=Math.max(angle,horizontal);
                    assertTrue(horizontal<49 && vertical<35,"depth "+c[0]+" h "+horizontal+" v "+vertical);
                }
            }
            System.out.printf("CAM %.2f %.2f height %.2f..%.2f horizontal %.2f vertical %.2f%n",c[0],c[1],min,max,angle,vert);
        }
    }
}
