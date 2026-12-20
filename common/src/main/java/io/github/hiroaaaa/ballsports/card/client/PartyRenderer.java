package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.card.BoardHud;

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
            else board(m,g,now,age,t.quick(g.turn));
        }
        a.pop();
    }
    private static void link(Mesh m,int i,int j) {
        double dx=px(j)-px(i),dz=pz(j)-pz(i);
        MatrixStack a=m.matrices;
        a.push();
        a.translate(px(i)+dx/2,.004,pz(i)+dz/2);
        a.multiply(RotationAxis.POSITIVE_Y.rotation((float)atan2(dx,dz)));
        m.box(0,0,0,.078,.009,hypot(dx,dz),GOLD);
        for (int k=0;k<4;k++) m.top(0,.037,k*.012-.02,.085-.02*k,.013,WHITE);
        a.pop();
    }
    private static void ring(Mesh m,double x,double y,double z,double radius,double phase,int color) {
        for (int j=0;j<16;j++) {
            double a=phase+j*PI/8;
            m.box(x+radius*cos(a),y+.009*sin(a*2+phase),z+radius*sin(a),.018,.012,.018,j%4==0?WHITE:color);
        }
    }
    private static void landmark(Mesh m,int i,char type,double now) {
        MatrixStack a=m.matrices;
        a.push();
        a.translate(px(i),.034,pz(i));
        if (i<32) a.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-90*(i/8)));
        if (i==0) {
            for (int s=-1;s<=1;s+=2) m.box(.09*s,0,0,.021,.18,.028,GOLD);
            m.box(0,.18,0,.21,.032,.035,WHITE);
            for (int j=-2;j<=2;j++) m.box(j*.042,.181,0,.02,.034,.036,INK);
        }
        a.translate(0,0,-.083);
        if (i==1 || i==17) {
            m.box(0,0,0,.015,.12,.016,GOLD);
            for (int s=-1;s<=1;s+=2) {
                int c=sin(now*.2)*s>0?WHITE:s<0?0x63eaff:GOLD;
                m.box(.036*s,.118,0,.072,.026,.02,c);
                for (int k=0;k<4;k++) m.box(s*(.072+.009*k),.105+.006*k,0,.01,.052-.012*k,.052-.012*k,c);
            }
        } else if (type=='S') {
            m.box(0,0,0,.11,.044,.046,0xa44e30);
            for (int s=-1;s<=1;s+=2) m.box(.046*s,.044,0,.009,.054,.009,WHITE);
            for (int j=-3;j<=3;j++) m.box(j*.018,.095,0,.018,.018,.061,j%2==0?0xf13749:WHITE);
        } else if (type=='L') {
            m.box(0,0,0,.063,.052,.052,0xe94373);
            m.box(0,.05,0,.07,.012,.06,GOLD);
            m.box(0,0,0,.012,.066,.063,WHITE);
            for (int s=-1;s<=1;s+=2) m.box(.014*s,.062,0,.02,.015,.018,GOLD);
        } else if (type=='C') {
            ring(m,0,.035,0,.045,now*.08,0xab5bff);
            ring(m,0,.015,0,.026,-now*.1,0x562299);
        } else if (type=='D') {
            for (int s=-1;s<=1;s+=2) {
                a.push();
                a.translate(0,.05,s*.009);
                a.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(s*43));
                m.box(0,-.05,0,.014,.112,.012,WHITE);
                m.box(0,-.026,0,.045,.012,.016,GOLD);
                a.pop();
            }
        }
        a.pop();
    }
    private static void path(Mesh m,int p,int q,int star,int color) {
        for (int left=distance(q,star);left>=0;left--) {
            double dx=px(q)-px(p),dz=pz(q)-pz(p);
            int n=(int)ceil(hypot(dx,dz)/.055);
            for (int j=0;j<n;j++) {
                double u=(j+.5)/n,offset=color==GOLD?.014:-.014;
                m.box(px(p)+u*dx,.112,pz(p)+u*dz+offset,.026,.009,.026,color);
            }
            if (left==0) break;
            p=q;
            q=next(p,false);
            if ((p==1 || p==17) && distance(q,star)!=left-1) q=next(p,true);
        }
    }
    private static void board(Mesh m,StarlightParty g,double now,double age,boolean quick) {
        m.box(0,-.005,0,2,.008,2,INK);
        MatrixStack mat=m.matrices;
        mat.push();
        for (int j=0;j<4;j++) {
            mat.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(90));
            m.box(0,.004,1.004,2.032,.044,.024,0x89482f);
            m.box(0,.048,1.004,2,.004,.012,GOLD);
            for (int k=-4;k<=4;k++) m.box(k*.22,.052,1.004,.018,.009,.018,WHITE);
        }
        mat.pop();
        mat.push();
        for (int j=0;j<5;j++) {
            mat.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(72));
            for (int k=0;k<6;k++) m.box(0,.004,.063*k,.42-.066*k,.036,.074,GOLD);
        }
        mat.pop();
        m.box(0,.039,0,.43,.013,.38,0x563285);
        String lang=EstateRenderer.artPath(MinecraftClient.getInstance().getLanguageManager().getLanguage()).contains("/zh/")?"zh/":"en/";
        for (int i=0;i<36;i++) link(m,i,next(i,false));
        link(m,1,32); link(m,17,34);
        for (int i=0;i<36;i++) {
            char type=TILES.charAt(i);
            double x=px(i),z=pz(i);
            int id="BRLSCD".indexOf(type);
            m.box(x,.008,z,.218,.02,.218,TINT[id]);
            m.box(x,.028,z,.212,.005,.212,WHITE);
            if (g.round>0 && g.limit-g.round<3 && id<2) id+=6;
            m.texture("party/"+lang+id);
            m.top(x,.034,z,.207,.207,0xffffff);
            m.texture("grain");
            landmark(m,i,type,now);
        }
        if (g.phase!=WON) label(m,net.minecraft.text.Text.translatable("card.ballsports.starlight").getString(),0,.056,0,.69);
        star(m,px(g.star),.22+.026*sin(now*.15),pz(g.star),now);
        if (g.phase==FORK) for (int i=0;i<2;i++) {
            int p=g.pos[g.turn],q=next(p,i==1);
            path(m,p,q,g.star,i==0?GOLD:0x5afaff);
            MatrixStack a=m.matrices;
            a.push();
            a.translate(px(q),.14+.012*sin(now*.3),pz(q));
            a.multiply(RotationAxis.POSITIVE_Y.rotation((float)atan2(px(q)-px(p),pz(q)-pz(p))));
            m.box(0,0,-.03,.095,.02,.13,GOLD);
            for (int j=0;j<5;j++) m.box(0,0,.04+j*.02,.18-.033*j,.02,.021,GOLD);
            a.pop();
            label(m,(i==0?"A ":"D ")+(1+distance(q,g.star)),px(q),.21,pz(q),.22);
        }
        for (int i=0;i<4;i++) if (g.has(i)) {
            int p=g.pos[i];
            boolean turn=i==g.turn;
            double u=turn && g.phase==WALK?min(1,age/BoardHud.delay(6,quick)):1;
            double x=px(g.from)+(px(p)-px(g.from))*ease(u)+(i%2*2-1)*.046;
            double z=pz(g.from)+(pz(p)-pz(g.from))*ease(u)+(i/2*2-1)*.046;
            double y=.036+.11*arc(u);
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
                    m.box(0,0,0,.15,.15,.15,0x6842bd);
                    for (int s=-1;s<=1;s+=2) {
                        m.box(s*.075,0,0,.009,.155,.16,0x88eeff);
                        m.box(0,0,s*.075,.16,.155,.009,WHITE);
                    }
                    label(m,""+(g.phase==ROLL || age<15?1+(int)(now%10):j==0?g.d1:g.d2),0,.156,0,.142);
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
        ring(m,x,.07,z,.129,now*.065,GOLD);
        ring(m,x,.099,z,.087,-now*.09,0xff9933);
        for (int j=0;j<9;j++) {
            double u=(now*.018+j/9.)%1;
            m.box(x+.12*cos(j*7),.06+.32*u,z+.12*sin(j*7),.012,.021,.012,GOLD);
        }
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
        if (hurt) {
            ring(m,0,.197,0,.067,now*.19,GOLD);
            a.multiply(RotationAxis.POSITIVE_Z.rotationDegrees((float)(24+12*sin(now*.5))));
        }
        m.box(0,.086,-.024,.084,.062,.039,INK);
        m.box(0,.129,0,.085,.01,.077,WHITE);
        m.box(0,.04,.024,.014,.047,.006,WHITE);
        m.box(0,.039,0,.069,.01,.053,INK);
        double stride=run?.024*sin(now*.88):0;
        for (int s:new int[]{-1,1}) {
            m.box(.017*s,0,s*stride,.025,.044,.032,INK);
            m.box(.017*s,0,s*stride+.006,.028,.015,.04,COLORS[i]);
            m.box(.043*s,.069,-s*stride,.024,.022,.024,COLORS[i]);
            m.box(.043*s,.046,-s*stride,.021,.04,.022,0xffc69a);
            m.box(.016*s,.108,.035,.009,.014,.008,INK);
        }
        m.box(0,.035,0,.066,.053,.048,COLORS[i]);
        m.box(0,.087,0,.077,.062,.069,0xffcfab);
        m.box(0,.138,0,.088,.022,.082,COLORS[i]);
        m.box(0,.151,.04,.089,.009,.022,WHITE);
        for (int k=0;k<=i;k++) m.box((k-i*.5)*.019,.16,0,.013,.016,.018,WHITE);
        a.pop();
    }
    // Keep short-lived render effects local to each visible table.
    private static final java.util.Map<CardTableBlockEntity,Effects> EFFECTS=new java.util.WeakHashMap<>();
    private static final class Effects {
        final int[] changed=new int[64],grid=new int[64],kind=new int[24],burst=new int[24],x=new int[24],z=new int[24];
        int time=-1,game=-1;
        void update(PartyArena a) {
            if (game==a.game && time==a.time) return;
            if (game!=a.game || time>a.time) {
                java.util.Arrays.fill(burst,-100);
                java.util.Arrays.fill(changed,-100);
                java.util.Arrays.fill(kind,0);
                java.util.Arrays.fill(grid,0);
            }
            game=a.game;
            time=a.time;
            for (int i=0;i<64;i++) if (grid[i]!=a.grid[i]) {
                changed[i]=time;
                grid[i]=a.grid[i];
            }
            for (int k=0;k<24;k++) {
                if (kind[k]!=0 && a.kind[k]==0 && (game!=0 || kind[k]<0)) {
                    x[k]=a.ox[k]; z[k]=a.oz[k]; burst[k]=time;
                }
                kind[k]=a.kind[k];
            }
        }
    }
    private static void spray(Mesh m,double x,double z,double u,int color,boolean fall) {
        if (u>=1) return;
        for (int j=0;j<10;j++) {
            double r=u*(.13+j*.012),s=.034*(1-u);
            m.box(x+r*cos(j*2.4),.06+(fall?-.42*u*u:.18*arc(u)),z+r*sin(j*2.4),s,s,s,j%4==0?WHITE:color);
        }
    }
    private static void arena(CardTableBlockEntity t,Mesh m,PartyArena a,double now,float delta) {
        int game=a.game;
        MatrixStack mat=m.matrices;
        Effects fx=EFFECTS.computeIfAbsent(t,key->new Effects());
        fx.update(a);
        if (game==0 || game==3 || game==4) for (int k=0;k<24;k++)
            spray(m,fx.x[k]*.002,fx.z[k]*.002,(a.time-fx.burst[k]+delta)/10,
                    game==0?0x91827c:game==3?0xff53aa:GOLD,false);
        if (game==1 || game==3) {
            int n=game==1?6:8;
            for (int j=0;j<n*n;j++) {
                int v=a.grid[j];
                double x=(2*(j%n)+1.)/n-1,z=(2*(j/n)+1.)/n-1,u=(a.time-fx.changed[j]+delta)/7;
                if (v<0) { spray(m,x,z,u,0x74d4ff,true); continue; }
                int color=game==1?(v>0 && v%6<3?0xff6655:0x85dfea):v==0?0x696d91:COLORS[v-1];
                mat.push();
                mat.translate(x,.02,z);
                if (game==1) {
                    int stage=v==0?0:3-(v-1)/9;
                    mat.multiply(RotationAxis.POSITIVE_Z.rotationDegrees((float)(stage*2*sin(now*1.7+j))));
                    m.box(0,-.074,0,.322,.08,.322,0x3287ce);
                    m.box(0,.006,0,.317,.016,.317,color);
                    for (int k=0;k<stage;k++) {
                        mat.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(113));
                        m.top(0,.024,.066,.009,.14,INK);
                        m.top(.023,.025,.083,.05,.009,INK);
                    }
                } else {
                    if (u<1) mat.multiply(RotationAxis.POSITIVE_X.rotation((float)(PI*2*ease(u))));
                    m.box(0,-.02,0,.244,.036,.244,INK);
                    m.box(0,.016,0,.233,.009,.233,color);
                }
                mat.pop();
            }
        } else m.box(0,0,0,2,.042,2,game==4?0x217d81:INK);
        if (game==2) {
            for (int s=-1;s<=1;s+=2) {
                for (int d=-1;d<=1;d+=2) m.box(s*.9,.043,d*.96,.038,.28,.04,WHITE);
                m.box(s*.9,.323,0,.04,.046,1.96,s<0?0x50deba:GOLD);
            }
            for (int j=0;j<5;j++) {
                m.box(0,.043,(j-2)*.48,2,.003,.012,WHITE);
                mat.push();
                mat.translate(a.hurdle(j)*.002,.092,0);
                if (j%2==0) {
                    for (int k=0;k<16;k++) m.box(0,0,(k-7.5)*.12,.036,.034,.12,k%2==0?0xff3824:WHITE);
                    for (int k=-2;k<=2;k++) m.box(0,-.05,k*.48,.022,.05,.022,WHITE);
                } else {
                    mat.multiply(RotationAxis.POSITIVE_Z.rotation((float)(now*.16)));
                    for (int k=0;k<4;k++) {
                        mat.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(45));
                        m.box(0,-.045,0,.04,.09,1.91,k==0?0xe7a35d:0x96502c);
                    }
                }
                mat.pop();
            }
            m.box(.9,.044,0,.02,.004,1.92,GOLD);
        }
        if (game==4) for (int s=-1;s<=1;s+=2) {
            for (int d=-1;d<=1;d+=2) m.box(s*.97,.043,d*.37,.036,.213,.033,WHITE);
            m.box(s*.97,.256,0,.038,.035,.77,COLORS[s<0?0:1]);
            for (int k=-5;k<=5;k++) m.box(s*.995,.044,k*.07,.008,.217,.008,0x79fcff);
            for (int k=1;k<=3;k++) m.box(s*.995,.044+k*.055,0,.009,.007,.74,0x79fcff);
        }
        if (game==5) {
            m.matrices.push();
            m.matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-a.angle));
            m.box(0,.043,0,.24,.072,.24,0x9059cd);
            m.box(.14,.085,0,.3,.065,.074,GOLD);
            m.box(.276,.077,0,.05,.086,.094,INK);
            m.box(.302,.09,0,.007,.056,.057,0x91fcff);
            ring(m,0,.079,0,.155+a.cool[a.boss]*.002,now*.14,a.cool[a.boss]<7?GOLD:0xb278ff);
            m.matrices.pop();
        }
        for (int k=0;k<a.kind.length;k++) if (a.kind[k]!=0) {
            double x=a.ox[k]*.002,z=a.oz[k]*.002;
            if (a.kind[k]<0) {
                double u=(-a.kind[k]-1-delta)/24,y=.05+.68*u;
                ring(m,x,.053,z,.23*u,0,0xff3232);
                m.box(x,y,z,.134,.126,.134,0xbc3924);
                for (int j=0;j<6;j++) {
                    double s=.115-j*.016;
                    m.box(x+.024*sin(now+j),y+.118+j*.043,z,s,.051,s,j%2==0?GOLD:0xff6521);
                }
            } else {
                double s=a.kind[k]==3?.125:.084;
                int col=game==3?0xff54af:game==5?0xd093ff:game==4 && a.kind[k]==1?0x5deeff:GOLD;
                mat.push();
                mat.translate(x,.108,z);
                mat.multiply(RotationAxis.POSITIVE_Y.rotation((float)(now*.14)));
                if (game==0) {
                    mat.multiply(RotationAxis.POSITIVE_X.rotationDegrees(23));
                    for (int j=0;j<4;j++) {
                        mat.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(45));
                        m.box(0,-s*.5,0,s*.46,s,.029,GOLD);
                    }
                    m.box(0,-s*.29,0,.015,s*.58,.034,WHITE);
                } else if (game==3) {
                    m.box(0,-.056,0,.092,.103,.092,col);
                    for (int j=0;j<2;j++) m.box(0,-.046+j*.078,0,.104,.013,.104,INK);
                    m.box(0,.047,0,.013,.035,.013,GOLD);
                } else {
                    mat.multiply(RotationAxis.POSITIVE_X.rotation((float)(now*.27)));
                    for (int j=0;j<3;j++) {
                        mat.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(60));
                        m.box(0,-s*.48,0,s*.62,s*.96,s*.77,col);
                    }
                    m.box(0,-s*.23,0,s*1.04,s*.46,s*.46,WHITE);
                }
                mat.pop();
                if (game>=4) for (int j=1;j<=4;j++) {
                    double r=.054-j*.01;
                    m.box(x-j*a.vx[k]*.002,.088,z-j*a.vz[k]*.002,r,r,r,col);
                }
            }
        }
        PartyArena prev=t.previousArena;
        for (int i=0;i<4;i++) if (a.has(i) && (a.out[i]==0 || game==2)) {
            double x=(prev.x[i]+(a.x[i]-prev.x[i])*delta)*.002,z=(prev.z[i]+(a.z[i]-prev.z[i])*delta)*.002;
            double y=.045+(game==5 && i==a.boss?.07:0);
            if (game>=3) m.box(x,y,z,.116,.005,.116,COLORS[a.team[i]]);
            if (a.jump[i]>0) y+=.14*arc(a.jump[i]/(game==1?17.:game==2?12.:game==5?PartyArena.DASH_TICKS:5.));
            if (game==5 && a.jump[i]>0) for (int k=1;k<=4;k++)
                m.box(x+(prev.x[i]-a.x[i])*.002*k,y+.05,z+(prev.z[i]-a.z[i])*.002*k,.033,.063,.033,COLORS[i]);
            figure(m,i,x,y,z,now,game==2 || (a.input[i]&15)!=0,a.stun[i]>0);
        }
    }
}
