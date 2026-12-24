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
    static void render(CardTableBlockEntity t,Mesh m,float delta,StarlightParty g,boolean showDetail,boolean showOverlay) {
        double now=t.getWorld().getTime()+delta,age=g.age+delta;
        double blend=MinigameCameraPreset.blend(g,delta);
        MatrixStack a=m.matrices;
        a.push();
        double scale=abs(1-2*blend);
        a.translate(0,.986-.18*(1-scale),0);
        a.scale((float)scale,(float)scale,(float)scale);
        m.texture("grain");
        if (scale>.001) {
            if (blend>.5) arena(t,m,g.arena,now,delta,showDetail,showOverlay);
            else board(m,g,now,age,t.quick(g.turn),showDetail,showOverlay);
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
    private static void board(Mesh m,StarlightParty g,double now,double age,boolean quick,boolean showDetail,boolean showOverlay) {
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
            if (showDetail) landmark(m,i,type,now);
        }
        if (!showDetail) return;
        if (showOverlay && g.phase!=WON) label(m,net.minecraft.text.Text.translatable("card.ballsports.starlight").getString(),0,.056,0,.69);
        star(m,px(g.star),.22+.026*sin(now*.15),pz(g.star),now);
        if (showOverlay && g.phase==FORK) for (int i=0;i<2;i++) {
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
    // 5x5 crisp high-contrast motifs for Memory Match Arena (Star, Gem, Leaf, Flame).
    private static final String[][] PATTERNS={
        {"..#..",".###.","#####",".###.","#.#.#"},
        {"..#..",".###.","#####",".###.","..#.."},
        {"..##.",".###.","#.###",".###.","#...."},
        {"..#..",".###.","##.##","#####",".###."}
    };
    private static final int[] PAT_BG={0x252d4b,0x1d3147,0x1e382b,0x3f2122};
    private static final int[] PAT_FG={0xffd23a,0x52e6ff,0x52f280,0xff6038};
    private static final int[] RAINBOW={0xff6270,0xffb845,0xfff059,0x52f09a,0x56d8ff,0xc57aff};
    private static void pattern(Mesh m,int id,double size,double y) {
        if (id<0 || id>3) return;
        double px=size/5.,half=size/2.;
        m.box(0,y,0,size,.012,size,PAT_BG[id]);
        String[] rows=PATTERNS[id];
        for (int r=0;r<5;r++) for (int c=0;c<5;c++) if (rows[r].charAt(c)=='#') {
            m.box((c+.5)*px-half,y+.012,(r+.5)*px-half,px*.92,.012,px*.92,
                    r==2 && c==2?WHITE:PAT_FG[id]);
        }
    }
    private static void beam(Mesh m,double x0,double y0,double z0,double x1,double y1,double z1,int color) {
        int segs=12;
        for (int s=0;s<=segs;s++) {
            double u=s/(double)segs,sz=s%3==0?.038:.024;
            m.box(x0+(x1-x0)*u,y0+(y1-y0)*u,z0+(z1-z0)*u,sz,sz,sz,s%2==0?WHITE:color);
        }
    }
    private static void miniStar(Mesh m,double x,double y,double z,double s,double now,int col) {
        MatrixStack a=m.matrices;
        a.push();
        a.translate(x,y,z);
        a.multiply(RotationAxis.POSITIVE_Y.rotation((float)(now*.16)));
        a.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-25));
        for (int j=0;j<5;j++) {
            a.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(72));
            m.box(0,s*.35,0,s*.42,s*.72,s*.24,col);
        }
        m.box(0,0,0,s*.34,s*.34,s*.32,WHITE);
        a.pop();
    }
    private static void crownModel(Mesh m,double x,double y,double z,double now) {
        MatrixStack a=m.matrices;
        a.push();
        a.translate(x,y,z);
        a.multiply(RotationAxis.POSITIVE_Y.rotation((float)(now*.12)));
        m.box(0,0,0,.095,.034,.095,GOLD);
        m.box(0,.022,0,.068,.028,.068,0x7b33a8);
        for (int j=0;j<4;j++) {
            a.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(90));
            m.box(0,.048,.04,.028,.038,.018,GOLD);
            m.box(0,.068,.042,.016,.016,.016,j%2==0?0x58f0ff:0xff5a8a);
        }
        m.box(0,.06,.0,.022,.024,.022,WHITE);
        a.pop();
    }
    private static void arena(CardTableBlockEntity t,Mesh m,PartyArena a,double now,float delta,boolean showDetail,boolean showOverlay) {
        int game=a.game;
        int me=MinecraftClient.getInstance().player!=null?t.seat(MinecraftClient.getInstance().player.getUuid()):-1;
        MatrixStack mat=m.matrices;
        Effects fx=EFFECTS.computeIfAbsent(t,key->new Effects());
        fx.update(a);
        if (!showDetail) {
            m.box(0,-.02,0,2,.024,2,game==4?0x217d81:game==PartyArena.RELAY?0x29354f:game==PartyArena.ZONE?0x1f2b42:game==PartyArena.CROWN?0x272042:INK);
            return;
        }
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
        } else if (game==PartyArena.MEMORY) {
            m.box(0,-.03,0,2,.024,2,INK);
            for (int j=0;j<16;j++) {
                int v=a.grid[j];
                double x=(2*(j%4)+1.)/4-1,z=(2*(j/4)+1.)/4-1;
                if (v<0) {
                    double u=(a.time-fx.changed[j]+delta)/12.;
                    spray(m,x,z,u,PAT_FG[a.grid[16+j]&3],true);
                    continue;
                }
                mat.push();
                mat.translate(x,.022,z);
                if (a.subPhase==0) {
                    m.box(0,-.02,0,.47,.036,.47,0x3d4868);
                    pattern(m,v,.39,.016);
                } else if (a.subPhase==1) {
                    m.box(0,-.02,0,.47,.036,.47,0x495370);
                    m.box(0,.016,0,.42,.008,.42,0x677294);
                    m.box(0,.024,0,.18,.006,.18,0x3a425c);
                } else {
                    m.box(0,-.02,0,.47,.036,.47,GOLD);
                    pattern(m,v,.39,.016);
                }
                mat.pop();
            }
            // Floating 3D target pattern display board above the north edge.
            mat.push();
            mat.translate(0,.44+.02*sin(now*.12),-.78);
            mat.multiply(RotationAxis.POSITIVE_X.rotationDegrees(74));
            m.box(0,-.025,0,.56,.038,.56,INK);
            m.box(0,.008,0,.52,.012,.52,a.subPhase==0?0x506088:GOLD);
            if (a.subPhase==0) {
                m.box(0,.022,0,.44,.012,.44,0x273252);
                m.box(0,.034,-.08,.18,.012,.06,WHITE);
                m.box(.06,.034,-.02,.06,.012,.09,WHITE);
                m.box(0,.034,.04,.06,.012,.06,WHITE);
                m.box(0,.034,.12,.06,.012,.06,GOLD);
            } else {
                pattern(m,a.target,.44,.020);
            }
            mat.pop();
        } else if (game==PartyArena.HAMMER || game==PartyArena.LASER) {
            m.box(0,-.02,0,2,.022,2,game==PartyArena.LASER?0x111524:0x191d2b);
            // Circular stone-patterned / obsidian energy ring arena.
            int c1=game==PartyArena.LASER?0x262d47:0x565e73,c2=game==PartyArena.LASER?0x1f253b:0x4b5266;
            for (int seg=0;seg<24;seg++) {
                double ang=seg*PI/12;
                mat.push();
                mat.multiply(RotationAxis.POSITIVE_Y.rotation((float)ang));
                m.box(0,0,.45,.26,.042,.9,seg%2==0?c1:c2);
                m.box(0,.042,.91,.26,.014,.04,seg%3==0?GOLD:game==PartyArena.LASER?0x5575a8:0x788199);
                mat.pop();
            }
            m.box(0,.003,0,.38,.041,.38,game==PartyArena.LASER?0x333c5d:0x3f4659);
            ring(m,0,.046,0,game==PartyArena.LASER?.56:.22,now*.04,game==PartyArena.LASER?0x4f7cc4:0x7e87a1);
            if (game==PartyArena.LASER) {
                ring(m,0,.046,0,.30,-now*.05,0x3f649c);
                int warnCol=a.charge>0 && (a.time/2)%2==0?GOLD:0xff4472;
                // Center rotating turret emitter.
                m.box(0,.043,0,.18,.11,.18,0x49356e);
                m.box(0,.155,0,.11,.08,.11,a.charge>0?GOLD:0x78e8ff);
                ring(m,0,.075,0,PartyArena.LASER_CENTER_R*.002,now*.18*a.subRound,warnCol);
                int beams=a.subPhase==1?2:1;
                for (int b=0;b<beams;b++) {
                    double rad=toRadians((a.angle+b*1800)/10.0);
                    double bx=cos(rad),bz=sin(rad);
                    for (int s=0;s<18;s++) {
                        double r=(PartyArena.LASER_CENTER_R+s*21)*.002;
                        double w=s%3==0?.056:.042;
                        int col=a.charge>0 && (a.time/2)%2==0?WHITE:(s%2==0?0xff3666:0xff7496);
                        m.box(bx*r,.085,bz*r,w,.036,w,col);
                        m.box(bx*r,.092,bz*r,w*.52,.018,w*.52,WHITE);
                    }
                }
                if (a.charge>0 && a.beamTarget==1) {
                    // Preview faint dashed opposite beam before beam 2 turns on.
                    double rad=toRadians((a.angle+1800)/10.0);
                    double bx=cos(rad),bz=sin(rad);
                    for (int s=1;s<16;s+=2) {
                        double r=(PartyArena.LASER_CENTER_R+s*24)*.002;
                        m.box(bx*r,.06,bz*r,.03,.014,.03,GOLD);
                    }
                }
            }
        } else {
            m.box(0,0,0,2,.042,2,game==4?0x217d81:game==PartyArena.RELAY?0x29354f:game==PartyArena.ZONE?0x1f2b42:game==PartyArena.CROWN?0x272042:INK);
            if (game==PartyArena.ZONE) {
                ring(m,0,.046,0,.38,0,0x3c527a);
                ring(m,0,.046,0,.74,0,0x2e4060);
                double zx=a.ox[0]*.002,zz=a.oz[0]*.002,zr=PartyArena.ZONE_R*.002;
                int zCol=a.beamTarget<0?GOLD:COLORS[a.ffa()?a.beamTarget:a.beamTarget];
                boolean blink=a.subPhase==1 && (a.time/3)%2==0;
                int ringCol=blink?WHITE:zCol;
                for (int j=0;j<24;j++) {
                    double ang=j*PI/12+now*.05;
                    m.box(zx+zr*cos(ang),.056,zz+zr*sin(ang),.032,.018,.032,j%4==0?WHITE:ringCol);
                }
                ring(m,zx,.085,zz,zr*.65,-now*.08,ringCol);
                m.box(zx,.046,zz,zr*1.3,.005,zr*1.3,ringCol);
                for (int c=0;c<4;c++) {
                    double ang=c*PI/2+now*.04;
                    m.box(zx+zr*cos(ang),.16,zz+zr*sin(ang),.018,.22,.018,ringCol);
                }
                if (a.kind[1]!=0) {
                    double nx=a.ox[1]*.002,nz=a.oz[1]*.002;
                    for (int j=0;j<16;j++) if ((j+(int)(now/2))%2==0) {
                        double ang=j*PI/8;
                        m.box(nx+zr*cos(ang),.054,nz+zr*sin(ang),.028,.014,.028,0x58f2ff);
                    }
                }
            } else if (game==PartyArena.CROWN) {
                ring(m,0,.046,0,.22,now*.04,GOLD);
                ring(m,0,.046,0,.62,-now*.03,0x6e4cc2);
                if (a.beamTarget<0) {
                    double cx=a.ox[0]*.002,cz=a.oz[0]*.002;
                    ring(m,cx,.058,cz,.12,now*.12,GOLD);
                    crownModel(m,cx,.12+.024*sin(now*.18),cz,now);
                }
            }
        }
        if (game==2 || game==PartyArena.REDLIGHT) {
            for (int s=-1;s<=1;s+=2) {
                for (int d=-1;d<=1;d+=2) m.box(s*.9,.043,d*.96,.038,.28,.04,WHITE);
                m.box(s*.9,.323,0,.04,.046,1.96,s<0?0x50deba:GOLD);
            }
            for (int j=0;j<5;j++) m.box(0,.043,(j-2)*.48,2,.003,.012,WHITE);
            m.box(.9,.044,0,.02,.004,1.92,GOLD);
            if (game==2) for (int j=0;j<5;j++) {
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
            } else {
                // Checkered start line + 3D rotatable Starlight Statue + 3-color signal light pole.
                for (int k=0;k<16;k++) m.box(-.9,.044,(k-7.5)*.12,.03,.005,.12,k%2==0?WHITE:INK);
                int sigColor=a.subPhase==2?0xff3238:a.subPhase==1?0xffd232:0x36e878;
                // Statue pedestal & rotating statue
                m.box(.95,.043,0,.22,.11,.24,0x434a66);
                m.box(.95,.153,0,.18,.024,.20,GOLD);
                mat.push();
                mat.translate(.95,.177,0);
                double lookYaw=a.subPhase==2?180:0;
                double shiver=a.subPhase==1?8*sin(now*1.3):0;
                mat.multiply(RotationAxis.POSITIVE_Y.rotationDegrees((float)(lookYaw+shiver)));
                m.box(0,0,0,.12,.14,.09,0x6e5c9e);
                m.box(0,.14,0,.13,.13,.12,0xede2c9);
                m.box(.065,.18,-.028,.018,.028,.024,sigColor);
                m.box(.065,.18,.028,.018,.028,.024,sigColor);
                m.box(0,.27,0,.14,.04,.13,GOLD);
                m.box(.05,.09,-.08,.03,.09,.03,GOLD);
                m.box(.05,.09,.08,.03,.09,.03,GOLD);
                mat.pop();
                // Traffic light pole (Red top, Yellow mid, Green bottom)
                m.box(.90,.043,-.82,.04,.46,.04,INK);
                m.box(.90,.28,-.82,.11,.28,.11,0x272d40);
                for (int li=0;li<3;li++) {
                    boolean lit=(li==0 && a.subPhase==2)||(li==1 && a.subPhase==1)||(li==2 && a.subPhase==0);
                    int onCol=li==0?0xff363c:li==1?0xffd633:0x36ee7a;
                    int offCol=li==0?0x4c1d21:li==1?0x50441c:0x1b4528;
                    double sz=lit?.088:.066;
                    m.box(.84,.48-li*.09,-.82,.03,sz,sz,lit?onCol:offCol);
                    if (lit) m.box(.82,.49-li*.09,-.82,.012,sz*.65,sz*.65,WHITE);
                }
                // Warning laser beam toward caught racer
                if (a.beamTimer>0 && a.beamTarget>=0 && a.beamTarget<4 && a.has(a.beamTarget)) {
                    double bx=a.x[a.beamTarget]*.002,bz=a.z[a.beamTarget]*.002;
                    beam(m,.92,.36,0,bx,.12,bz,0xff3840);
                    spray(m,bx,bz,(14-a.beamTimer+delta)/14.,0xff4a36,false);
                }
            }
        }
        if (game==PartyArena.RELAY) {
            // Diagonal glowing Red & Blue Star Vault Bases + light pillar burst on score.
            for (int side=0;side<2;side++) {
                double bx=(side==0?-PartyArena.RELAY_BASE_X:PartyArena.RELAY_BASE_X)*.002;
                double bz=(side==0?-PartyArena.RELAY_BASE_Z:PartyArena.RELAY_BASE_Z)*.002;
                int col=COLORS[side];
                m.box(bx,.042,bz,.54,.012,.54,col);
                m.box(bx,.054,bz,.44,.008,.44,WHITE);
                ring(m,bx,.065,bz,.28,now*.07*(side==0?1:-1),col);
                for (int cs=-1;cs<=1;cs+=2) for (int cd=-1;cd<=1;cd+=2)
                    m.box(bx+cs*.25,.045,bz+cd*.25,.04,.16,.04,GOLD);
                if (a.auxTimer>0 && a.beamTarget==side) {
                    double u=a.auxTimer/18.;
                    m.box(bx,.05,bz,.34*u,.85*u,.34*u,GOLD);
                    spray(m,bx,bz,1-u,GOLD,false);
                }
            }
            // Two small central obstacle bollards.
            for (int s=-1;s<=1;s+=2) {
                double px=s*PartyArena.RELAY_PILLAR_OFF*.002,pz=-s*PartyArena.RELAY_PILLAR_OFF*.002;
                m.box(px,.042,pz,.18,.18,.18,0x6a738f);
                m.box(px,.222,pz,.20,.026,.20,GOLD);
            }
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
            if (game==PartyArena.HAMMER) {
                double rad=(a.oaux[k]+delta*PartyArena.HAMMER_SHOCK_SPEED)*.002;
                int segs=max(16,(int)(rad*36));
                for (int j=0;j<segs;j++) {
                    double ang=j*2*PI/segs;
                    m.box(x+rad*cos(ang),.056,z+rad*sin(ang),.042,.042,.042,j%3==0?WHITE:0x5ceeff);
                }
                continue;
            }
            if (game==PartyArena.RELAY) {
                boolean tossed=a.kind[k]>10;
                int val=tossed?a.kind[k]-10:a.kind[k];
                int col=val==3?RAINBOW[((int)(now*.35))%RAINBOW.length]:GOLD;
                double y=.12+(tossed?.18*arc(a.oaux[k]/(double)PartyArena.RELAY_PASS_TICKS):.02*sin(now*.2+k));
                miniStar(m,x,y,z,val==3?.13:.088,now,col);
                if (tossed) for (int j=1;j<=3;j++)
                    m.box(x-j*a.vx[k]*.0015,y-.02*j,z-j*a.vz[k]*.0015,.034-.007*j,.034-.007*j,.034-.007*j,col);
                continue;
            }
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
        for (int i=0;i<4;i++) if (a.has(i) && (a.out[i]==0 || game==2 || game==PartyArena.REDLIGHT)) {
            double x=(prev.x[i]+(a.x[i]-prev.x[i])*delta)*.002,z=(prev.z[i]+(a.z[i]-prev.z[i])*delta)*.002;
            double y=.045+(game==5 && i==a.boss?.07:0);
            if (!a.ffa()) {
                int teamCol=PartyArena.isBoss(game)?(i==a.boss?GOLD:0x65bcff):COLORS[a.team[i]];
                m.box(x,y,z,.124,.006,.124,teamCol);
                ring(m,x,y+.008,z,.095,now*.1*(a.team[i]==0?1:-1),teamCol);
                if (me>=0 && a.has(me) && a.team[i]==a.team[me] && i!=me) {
                    ring(m,x,y+.014,z,.13,now*.16,WHITE);
                }
            }
            double jumpDiv=game==1?17.:game==2?12.:game==5?PartyArena.DASH_TICKS:
                    game==PartyArena.HAMMER?PartyArena.HAMMER_JUMP_TICKS:
                    game==PartyArena.LASER?PartyArena.LASER_JUMP_TICKS:
                    game==PartyArena.CROWN?PartyArena.CROWN_DASH_TICKS:
                    game==PartyArena.REDLIGHT?PartyArena.RED_DASH_TICKS:
                    game==PartyArena.MEMORY?6.:game==PartyArena.RELAY?PartyArena.DASH_TICKS:5.;
            if (a.jump[i]>0) {
                if (game==PartyArena.ZONE) ring(m,x,y+.025,z,.08+(.16*(6-a.jump[i])/5.),now*.25,0x64f4ff);
                else y+=(game==PartyArena.HAMMER || game==PartyArena.LASER?.19:.14)*arc(a.jump[i]/jumpDiv);
            }
            if ((game==5 || game==PartyArena.RELAY || game==PartyArena.CROWN) && a.jump[i]>0) for (int k=1;k<=4;k++)
                m.box(x+(prev.x[i]-a.x[i])*.002*k,y+.05,z+(prev.z[i]-a.z[i])*.002*k,.033,.063,.033,COLORS[i]);
            if (game==PartyArena.RELAY && a.boost[i]>0) ring(m,x,y+.015,z,.095,now*.25,0x63f5c8);
            figure(m,i,x,y,z,now,game==2 || (a.input[i]&15)!=0,a.stun[i]>0);
            if (game==PartyArena.CROWN && a.beamTarget==i) {
                crownModel(m,x,y+.22+.014*sin(now*.2),z,now);
                if (a.beamTimer>0) ring(m,x,y+.08,z,.115,now*.32,0x5cf2ff);
            }
            if (game==PartyArena.REDLIGHT && a.out[i]!=0) spray(m,x,z,((a.time%20)+delta)/20.,GOLD,false);
            if (game==PartyArena.RELAY && a.carry[i]>0) {
                int col=a.carry[i]==3?RAINBOW[((int)(now*.35))%RAINBOW.length]:GOLD;
                miniStar(m,x,y+.25,z,a.carry[i]==3?.11:.078,now,col);
            }
            if (game==PartyArena.HAMMER && i==a.boss) {
                // Giant glowing 3D energy hammer + charge warning ring.
                if (a.charge>0) ring(m,x,.05,z,PartyArena.HAMMER_DIRECT_R*.002,now*.3,0xff4838);
                if (a.auxTimer>0) spray(m,x,z,(12-a.auxTimer+delta)/12.,0xd4c8b4,false);
                mat.push();
                mat.translate(x,y+.12,z);
                float lift=a.charge>0?-65f*(1-a.charge/(float)PartyArena.HAMMER_CHARGE_TICKS)-20f:
                        a.auxTimer>6?48f:0f;
                mat.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(lift));
                m.box(.08,.04,0,.032,.22,.032,0x8a5230);
                m.box(.08,.24,0,.15,.09,.09,0x58e4ff);
                m.box(.08,.25,0,.16,.04,.095,GOLD);
                mat.pop();
            } else if (game==PartyArena.HAMMER && a.out[i]==0) {
                for (int h=0;h<a.hp[i];h++)
                    m.box(x+(h-(a.hp[i]-1)*.5)*.05,y+.21,z,.032,.032,.024,0xff4c58);
            }
        }
    }
}
