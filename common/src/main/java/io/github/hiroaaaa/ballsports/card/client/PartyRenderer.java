package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.card.*;
import io.github.hiroaaaa.ballsports.card.client.CardTableRenderer.Mesh;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.RotationAxis;
import static io.github.hiroaaaa.ballsports.card.StarlightParty.*;
import static io.github.hiroaaaa.ballsports.card.BoardMotion.*;
import static java.lang.Math.*;

final class PartyRenderer {
    static final int[] COLORS={0xff6468,0x65bcff,0xffcb45,0x53e8ab};
    private static final int GOLD=0xffc032,INK=0x19244d,WHITE=0xfff6dd;
    private static final int[] TINT={0x428fea,0xf05365,0x37c595,0xe99c35,0x9154ce,0xe364b4};
    private PartyRenderer() {}
    static double px(int i) { return i<32?x(i):(i==32 || i==35?.24:-.24); }
    static double pz(int i) { return i<32?z(i):i<34?.55:-.55; }
    private static void label(Mesh m,String text,double x,double y,double z,double w) {
        TextRenderer font=MinecraftClient.getInstance().textRenderer;
        MatrixStack a=m.matrices;
        a.push();
        a.translate(x,y,z);
        a.multiply(RotationAxis.POSITIVE_X.rotationDegrees(90));
        float scale=(float)min(.012,w/max(1,font.getWidth(text)));
        a.scale(scale,scale,scale);
        font.draw(text,-font.getWidth(text)/2f,-4,WHITE,false,a.peek().getPositionMatrix(),m.buffers,
                TextRenderer.TextLayerType.NORMAL,0,m.light);
        a.pop();
        m.current=null;
        m.texture("grain");
    }
    static void render(CardTableBlockEntity t,Mesh m,float delta,StarlightParty g) {
        double now=t.getWorld().getTime()+delta,age=g.age+delta;
        double blend=MinigameCameraPreset.blend(g,delta);
        MatrixStack a=m.matrices;
        a.push();
        double scale=abs(1-2*blend);
        a.translate(0,.986-.18*(1-scale),0);
        a.scale((float)scale,(float)scale,(float)scale);
        m.texture("grain");
        if (scale>.001) {
            if (blend>.5) arena(t,m,g.arena,now,delta);
            else board(m,g,now,age);
        }
        a.pop();
    }
    private static void link(Mesh m,int i,int j) {
        double dx=px(j)-px(i),dz=pz(j)-pz(i);
        MatrixStack a=m.matrices;
        a.push();
        a.translate(px(i)+dx/2,.004,pz(i)+dz/2);
        a.multiply(RotationAxis.POSITIVE_Y.rotation((float)atan2(dx,dz)));
        m.box(0,0,0,.065,.009,hypot(dx,dz),GOLD);
        a.pop();
    }
    private static void board(Mesh m,StarlightParty g,double now,double age) {
        m.box(0,-.005,0,2,.008,2,INK);
        for (int i=0;i<36;i++) link(m,i,next(i,false));
        link(m,1,32); link(m,17,34);
        for (int i=0;i<36;i++) {
            char type=TILES.charAt(i);
            double x=px(i),z=pz(i);
            m.box(x,.008,z,.2,.022,.2,TINT["BRLSCD".indexOf(type)]);
            label(m,g.round>0 && g.limit-g.round<3 && (type=='B' || type=='R')?(type=='B'?"+6":"-6"):PartyClient.msg("tile"+type),x,.032,z,.17);
        }
        if (g.phase!=WON) label(m,net.minecraft.text.Text.translatable("card.ballsports.starlight").getString(),0,.01,0,1.05);
        star(m,px(g.star),.22+.026*sin(now*.15),pz(g.star),now);
        if (g.phase==FORK) for (int i=0;i<2;i++) {
            int p=g.pos[g.turn],q=next(p,i==1);
            MatrixStack a=m.matrices;
            a.push();
            a.translate(px(q),.14+.012*sin(now*.3),pz(q));
            a.multiply(RotationAxis.POSITIVE_Y.rotation((float)atan2(px(q)-px(p),pz(q)-pz(p))));
            m.box(0,0,-.03,.095,.02,.13,GOLD);
            for (int j=0;j<5;j++) m.box(0,0,.04+j*.02,.18-.033*j,.02,.021,GOLD);
            a.pop();
            label(m,i==0?"A":"D",px(q),.18,pz(q),.09);
        }
        for (int i=0;i<4;i++) if (g.has(i)) {
            int p=g.pos[i];
            boolean turn=i==g.turn;
            double u=turn && g.phase==WALK?min(1,age/6):1;
            double x=px(g.from)+(px(p)-px(g.from))*ease(u)+(i%2*2-1)*.046;
            double z=pz(g.from)+(pz(p)-pz(g.from))*ease(u)+(i/2*2-1)*.046;
            double y=.033+.11*arc(u);
            if (g.phase==WON) {
                x=(i-1.5)*.29; z=0;
                y=(.3-.055*g.rank(i))*ease(age/15);
                m.box(x,0,z,.26,y,.27,g.rank(i)==0?GOLD:COLORS[i]);
                if (g.rank(i)==0) y+=.09*abs(sin(now*.2));
            }
            if (turn && g.phase==DICE) y+=.09*arc(age/10);
            figure(m,i,x,y,z,now,u<1,false);
            if (turn && (g.phase==ROLL || g.phase==DICE)) {
                for (int j=0;j<(g.phase==DICE && g.d2>0?2:1);j++) {
                    MatrixStack a=m.matrices;
                    a.push();
                    a.translate(x+j*.15,.275+.1*(g.phase==DICE?arc(age/18):0),z);
                    a.multiply(RotationAxis.POSITIVE_Y.rotation((float)(g.phase==ROLL?now*.13:2*PI*ease(age/14))));
                    m.box(0,0,0,.13,.13,.13,0x7651cd);
                    label(m,""+(g.phase==ROLL?1+(int)(now%10):j==0?g.d1:g.d2),0,.132,0,.115);
                    a.pop();
                }
            }
            if (turn && g.phase==STAR) {
                double v=ease(age/22);
                star(m,px(g.oldStar)*(1-v)+x*v,.23+.33*arc(v)-.14*v,pz(g.oldStar)*(1-v)+z*v,now);
                for (int j=0;j<12;j++) m.box(x+.26*v*cos(j*PI/6),.15+.24*arc(v),z+.26*v*sin(j*PI/6),.018,.018,.018,GOLD);
            }
        }
    }
    private static void star(Mesh m,double x,double y,double z,double now) {
        MatrixStack a=m.matrices;
        a.push();
        a.translate(x,y,z);
        a.multiply(RotationAxis.POSITIVE_Y.rotation((float)(now*.09)));
        a.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-35));
        for (int j=0;j<5;j++) {
            a.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(72));
            for (int k=0;k<5;k++) m.box(0,.018*k,0,.097-.019*k,.02,.048,GOLD);
        }
        m.box(0,-.018,.026,.054,.04,.009,0xffef81);
        a.pop();
    }
    private static void figure(Mesh m,int i,double x,double y,double z,double now,boolean run,boolean hurt) {
        MatrixStack a=m.matrices;
        a.push();
        a.translate(x,y,z);
        if (hurt) a.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(35));
        double stride=run?.024*sin(now*.88):0;
        for (int s:new int[]{-1,1}) {
            m.box(.017*s,0,s*stride,.025,.044,.032,INK);
            m.box(.043*s,.046,-s*stride,.021,.04,.022,0xffc69a);
            m.box(.016*s,.108,.035,.009,.014,.008,INK);
        }
        m.box(0,.035,0,.066,.053,.048,COLORS[i]);
        m.box(0,.087,0,.077,.062,.069,0xffcfab);
        m.box(0,.138,0,.088,.022,.082,COLORS[i]);
        for (int k=0;k<=i;k++) m.box((k-i*.5)*.019,.16,0,.013,.016,.018,WHITE);
        a.pop();
    }
    private static void arena(CardTableBlockEntity t,Mesh m,PartyArena a,double now,float delta) {
        int game=a.game;
        if (game==1 || game==3) {
            int n=game==1?6:8;
            for (int j=0;j<n*n;j++) {
                int v=a.grid[j];
                if (v<0) continue;
                int color=game==1?(v>0 && v%6<3?0xff6655:0x85dfea):v==0?0x696d91:COLORS[v-1];
                m.box((2*(j%n)+1.)/n-1,0,(2*(j/n)+1.)/n-1,2./n-.009,.042,2./n-.009,color);
            }
        } else m.box(0,0,0,2,.042,2,game==4?0x217d81:INK);
        if (game==2) {
            for (int j=0;j<5;j++) {
                m.box(0,.043,(j-2)*.48,2,.003,.012,WHITE);
                m.box(a.hurdle(j)*.002,.048,0,.033,.042,1.91,j%2==0?0xff633d:0xb07545);
            }
            m.box(.9,.044,0,.02,.004,1.92,GOLD);
        }
        if (game==4) for (int s:new int[]{-1,1}) m.box(s*.98,.045,0,.04,.085,.74,COLORS[s<0?0:1]);
        if (game==5) {
            m.matrices.push();
            m.matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-a.angle));
            m.box(0,.043,0,.24,.072,.24,0x9059cd);
            m.box(.14,.085,0,.3,.065,.074,GOLD);
            m.matrices.pop();
        }
        for (int k=0;k<a.kind.length;k++) if (a.kind[k]!=0) {
            double x=a.ox[k]*.002,z=a.oz[k]*.002;
            if (a.kind[k]<0) {
                for (int j=0;j<24;j++) m.box(x+.23*cos(j*PI/12),.046,z+.23*sin(j*PI/12),.04,.01,.04,0xff3232);
                m.box(x,.05-a.kind[k]*.027,z,.12,.12,.12,0xbc4937);
            } else {
                double s=a.kind[k]==3?.12:.078;
                int col=game==3?0xff84bf:game==5?0xd093ff:game==4 && a.kind[k]==1?WHITE:GOLD;
                m.box(x,.063,z,s,.068,game==0?.029:s,col);
                m.box(x,.132,z,s*.45,.008,s*.4,WHITE);
            }
        }
        PartyArena prev=t.previousArena;
        for (int i=0;i<4;i++) if (a.has(i) && (a.out[i]==0 || game==2)) {
            double x=(prev.x[i]+(a.x[i]-prev.x[i])*delta)*.002,z=(prev.z[i]+(a.z[i]-prev.z[i])*delta)*.002;
            double y=.045+(game==5 && i==a.boss?.07:0);
            if (game>=3) m.box(x,y,z,.116,.005,.116,COLORS[a.team[i]]);
            if (a.jump[i]>0) y+=.14*arc(a.jump[i]/(game==1?17.:game==2?12.:game==5?7.:5.));
            figure(m,i,x,y,z,now,game==2 || (a.input[i]&15)!=0,a.stun[i]>0);
        }
    }
}
