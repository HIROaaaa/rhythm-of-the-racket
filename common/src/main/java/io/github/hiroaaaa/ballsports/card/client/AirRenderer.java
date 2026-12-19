package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.aeroplane.AirGame;
import io.github.hiroaaaa.ballsports.card.CardLayout;
import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import io.github.hiroaaaa.ballsports.card.client.CardTableRenderer.Mesh;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.Vec3d;
import static io.github.hiroaaaa.ballsports.aeroplane.AirBoard.*;
import static java.lang.Math.*;

final class AirRenderer {
    private static final int GOLD=0xefbd65, WOOD=0x743d25, WHITE=0xfff5dc;
    private AirRenderer() {}

    static void render(CardTableBlockEntity table,Mesh m,float delta) {
        MatrixStack mat=m.matrices;
        AirGame a=table.air;
        double time=table.getWorld().getTime()+delta, age=max(0,time-a.since);
        m.texture("walnut");
        m.box(0,.77,0,2.12,.19,2.12,WOOD);
        m.box(0,.96,0,2.08,.02,2.08,GOLD);
        m.box(0,0,0,.65,.77,.65,WOOD);
        for (int c=0;c<4;c++) {
            mat.push();
            mat.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-90*c));
            m.texture("walnut");
            m.box(.87,0,.87,.14,.78,.14,WOOD);
            m.box(.87,.12,.87,.15,.035,.15,GOLD);
            m.box(0,.98,-1.025,2.05,.023,.05,WOOD);
            m.box(0,.81,-1.067,.63,.11,.023,0x502812);
            m.box(0,.845,-1.088,.15,.035,.04,GOLD);
            m.box(1.02,.981,-1.02,.075,.034,.075,GOLD);
            mat.translate(0,0,-1.62);
            final int color=COLORS[c];
            CardLayout.chair((x,y,z,w,h,d,material)->{
                m.texture(material==2?"damask":"walnut");
                m.box(x,y,z,w,h,d,material==2?color:material==1?GOLD:WOOD);
            });
            mat.pop();
        }
        m.texture("air");
        m.top(0,TOP,0,2,2,0xffffff);
        m.texture("grain");
        m.box(.32,TOP+.001,.32,.214,.005,.214,GOLD);
        m.box(.32,TOP+.006,.32,.194,.005,.194,0x235044);
        die(m,a,age);
        m.texture("grain");
        int hovered=AirClient.hover(table);
        if (hovered>=0) {
            AirGame.Route route=a.route(hovered,a.die);
            int prev=a.planes[hovered];
            for (int k=0;k<route.count;k++) {
                int next=route.steps[k];
                double[] xy=point(hovered,next);
                ring(m,xy[0],xy[1],.04,next-prev==12?0x42ffff:next-prev==4?GOLD:WHITE);
                prev=next;
            }
            for (int i=0;i<16;i++) if ((route.hits>>i&1)!=0) {
                double[] p=slot(a.planes,i);
                ring(m,p[0],p[2],.057,0xff2222);
            }
        }
        AirGame.Route path=a.phase==AirGame.FLIGHT?a.replay():null;
        for (int i=0;i<16;i++) if (a.mask==0 || a.active(i/4))
            piece(table,m,i,hovered,age,time,path);
    }

    private static void ring(Mesh m,double x,double z,double radius,int color) {
        m.matrices.push();
        m.matrices.translate(x,.026,z);
        for (int j=0;j<24;j++) m.arc(j*PI/12,(j+1)*PI/12,radius,radius+.009,0,color);
        m.matrices.pop();
    }

    private static void die(Mesh m,AirGame a,double age) {
        MatrixStack mat=m.matrices;
        int face=max(1,a.die);
        double t=a.phase==AirGame.DICE && a.mask!=0?min(1,age/24):1;
        double u=1-smooth(t),angle=a.turn*PI/2;
        mat.push();
        mat.translate(.32+u*(sin(angle)*.89-.32),1.062+bounce(t)+.19*u,.32+u*(-cos(angle)*.89-.32));
        mat.multiply(RotationAxis.POSITIVE_X.rotationDegrees((float)(DIE_X[face]+1080*u)));
        mat.multiply(RotationAxis.POSITIVE_Z.rotationDegrees((float)(DIE_Z[face]+720*u)));
        for (int f=1;f<=6;f++) {
            mat.push();
            mat.multiply(RotationAxis.POSITIVE_Z.rotationDegrees((float)-DIE_Z[f]));
            mat.multiply(RotationAxis.POSITIVE_X.rotationDegrees((float)-DIE_X[f]));
            m.texture("die"+f);
            m.top(0,.065,0,.13,.13,0xffffff);
            mat.pop();
        }
        mat.pop();
    }

    private static void piece(CardTableBlockEntity table,Mesh m,int i,int hover,double age,double time,AirGame.Route path) {
        AirGame a=table.air;
        double[] slot=slot(a.planes,i);
        double x=slot[0],y=slot[1],z=slot[2],yaw=-i/4*PI/2-PI/2,pitch=0;
        int progress=path!=null && i==a.moving?a.from:a.planes[i];
        if (progress>=0) {
            double[] at=point(i,progress),next=point(i,min(progress+1,56));
            if (progress==56) at=point(i,55);
            yaw=atan2(at[0]-next[0],at[1]-next[1]);
        }
        double lift=AirClient.lift(table,i);
        if (a.planes[i]==56 && (path==null || a.moving!=i)) ring(m,x,z,.046,GOLD);
        if (hover==i) ring(m,x,z,.057,GOLD);
        y+=lift*(.1+.008*sin(time*.55));
        pitch+=lift*.18;
        boolean trail=false;
        if (path!=null && i==a.moving) {
            y=slot[1];
            double[] start=slot(a.before,i);
            double elapsed=age;
            int prev=a.from;
            for (int k=0;k<path.count;k++) {
                int next=path.steps[k],gap=next-prev;
                double[] end=point(i,next);
                boolean last=k==path.count-1;
                if (last) end=new double[]{x,z};
                double length=gap==12?14:4;
                double heading=atan2(start[0]-end[0],start[2]-end[1]);
                if (elapsed<length) {
                    double u=elapsed/length;
                    yaw+=IEEEremainder(heading-yaw,2*PI)*smooth(u*2);
                    x=start[0]+(end[0]-start[0])*u;
                    z=start[2]+(end[1]-start[2])*u;
                    y=start[1]+((last?y:TOP)-start[1])*u+4*u*(1-u)*(gap==12?.45:gap==4?.22:.068);
                    trail=gap==12;
                    pitch=(.5-u)*(trail?.95:.42);
                    break;
                }
                yaw=heading;
                elapsed-=length;
                start=new double[]{end[0],TOP,end[1]};
                prev=next;
                if (last && next==56) {
                    double u=min(1,elapsed/14);
                    yaw+=2*PI*u;
                    y+=.25*sin(PI*u);
                    ring(m,x,z,.05,GOLD);
                }
            }
        } else if ((a.phase==AirGame.FLIGHT || a.phase==AirGame.PASS) && (a.victims>>i&1)!=0) {
            double u=smooth((age-(path==null?0:path.ticks()))/14);
            double[] src=slot(a.before,i);
            x=src[0]+(x-src[0])*u;
            z=src[2]+(z-src[2])*u;
            y=src[1]+(y-src[1])*u+1.6*u*(1-u);
            yaw+=4*PI*u;
            trail=u>0 && u<.5;
        }
        if (trail && table.getWorld().random.nextFloat()<.24f) {
            Vec3d v=new Vec3d(x,y,z).rotateY((float)-AirClient.rotation(table)).add(Vec3d.ofBottomCenter(table.getPos()));
            table.getWorld().addParticle(ParticleTypes.CLOUD,v.x,v.y,v.z,0,.006,0);
        }
        m.matrices.push();
        m.matrices.translate(x,y+.016,z);
        m.matrices.multiply(RotationAxis.POSITIVE_Y.rotation((float)yaw));
        m.matrices.multiply(RotationAxis.POSITIVE_X.rotation((float)pitch));
        plane(m,COLORS[i/4]);
        m.matrices.pop();
    }

    private static void plane(Mesh m,int color) {
        double[] stations={-.055,-.038,.011,.049}, radii={.002,.014,.013,.004};
        for (int j=0;j<3;j++) for (int k=0;k<10;k++) {
            for (int v=0;v<4;v++) {
                double a=(k+(v>=2?1:0))*PI/5;
                int n=j+(v==1 || v==2?1:0);
                m.point(radii[n]*sin(a),radii[n]*cos(a),stations[n],k==9?WHITE:color,
                        .5f,.5f,(float)sin(a),(float)cos(a),0);
            }
        }
        for (int side=-1;side<=1;side+=2) {
            foil(m,side,.055,-.022,.008,.011,.025,color);
            foil(m,side,.051,-.017,.011,-.012,.015,WHITE);
            foil(m,side,.024,.027,.043,.038,.05,color);
        }
        m.box(0,.011,-.018,.014,.007,.021,0x254978);
        m.point(-.002,.003,.018,color,0,0,1,0,0);
        m.point(-.002,.034,.042,color,0,1,1,0,0);
        m.point(-.002,.034,.049,WHITE,1,1,1,0,0);
        m.point(-.002,.003,.049,color,1,0,1,0,0);
    }

    private static void foil(Mesh m,int side,double span,double root,double tip,double back,double end,int c) {
        m.point(0,.001,root,c,0,0,0,1,0);
        m.point(side*span,.005,tip,c,1,0,0,1,0);
        m.point(side*span,.005,end,c,1,1,0,1,0);
        m.point(0,.001,back,c,0,1,0,1,0);
    }
}
