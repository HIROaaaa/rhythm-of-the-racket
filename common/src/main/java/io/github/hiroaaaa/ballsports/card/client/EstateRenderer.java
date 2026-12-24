package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.card.*;
import io.github.hiroaaaa.ballsports.card.client.CardTableRenderer.Mesh;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.RotationAxis;
import static io.github.hiroaaaa.ballsports.card.BoardMotion.*;
import static io.github.hiroaaaa.ballsports.card.Monopoly.*;
import static java.lang.Math.*;

final class EstateRenderer {
    private static final int[] COLORS={0xeb414d,0xffc537,0x3384eb,0x1ab589};
    private static final int GOLD=0xffc35e, CREAM=0xffefd1, INK=0x243446;
    private EstateRenderer() {}

    static String artPath(String language) {
        return language.startsWith("zh_") || language.equals("zh") || language.equals("lzh")?
                "estate/zh/":"estate/en/";
    }

    static void render(CardTableBlockEntity table,Mesh m,float delta,Monopoly g,boolean showDetail,boolean showOverlay) {
        MatrixStack a=m.matrices;
        double now=table.pause.time(table.getWorld().getTime())+(table.pause.paused()?0:delta),age=(now-g.since)*(table.quick(g.turn)?1.5:1),elapsed=now-g.changed;
        String art=artPath(net.minecraft.client.MinecraftClient.getInstance().getLanguageManager().getLanguage());
        m.texture(art+"estate");
        m.top(0,.985,0,2,2,0xffffff);
        if (g.salary==100 || g.salary==300) {
            m.texture("estate/pay"+g.salary);
            m.top(.888,.9855,.951,.175,.066,0xffffff);
        }
        if (!showDetail) return;
        for (int i=0;i<2;i++) {
            a.push();
            a.translate(i==0?-.47:-.17,0,-.32);
            AirRenderer.dice(m,i==0?g.d1:g.d2,g.phase==DICE?min(1,max(0,(age-2*i)/(24-2*i))):1,g.turn*PI/2+i*.58);
            if (showOverlay && g.d1==g.d2 && g.mask!=0 && g.phase!=DICE) {
                a.translate(.32,.025,.32);
                m.texture("grain");
                for (int j=0;j<32;j++) m.arc(j*PI/16,(j+1)*PI/16,.115,.121+.003*sin(now*.3),0,GOLD);
            }
            a.pop();
            int color=i==0?0xde693b:0x26779a;
            double z=i==0?-.42:.42;
            m.texture("grain");
            for (int h=0;h<5;h++) m.box(0,.986+h*.008,z,.32,.008,.19,h%2==0?color:CREAM);
            m.texture(art+"estate_deck"+i);
            m.top(0,1.0265,z,.32,.19,0xffffff);
            if (g.phase==DRAW && g.card/6==i) {
                double t=min(1,max(0,age/56)),u=flip(t)/PI;
                a.push();
                a.translate(0,1.027+.4*u,z*(1-u));
                a.multiply(RotationAxis.POSITIVE_X.rotation((float)flip(t)));
                a.scale((float)(1+u),1,(float)(1+u));
                m.box(0,0,0,.32,.008,.19,0xffffff);
                a.multiply(RotationAxis.POSITIVE_X.rotationDegrees(180));
                m.texture(art+"event"+g.card);
                m.top(0,.001,0,.32,.19,0xffffff);
                a.pop();
            }
        }
        m.texture("grain");
        int hover=showOverlay?AirClient.property(table):-1;
        for (int i=0;i<32;i++) {
            a.push();
            a.translate(x(i),.987,z(i));
            a.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-90*(i/8)));
            if (showOverlay && g.owner[i]>=0) {
                if (g.monopoly(i)) frame(m,.108,.001,.006,GOLD);
                frame(m,.100,.003,.011,g.loan[i]==0?COLORS[g.owner[i]]:0x626274);
                if (g.danger(i)) frame(m,.09,.006,.007+.004*sin(now*.09),0xff2636);
            }
            if (showOverlay && i==hover) for (int sign:new int[]{-1,1}) {
                m.box(.106*sign,0,0,.009,.004,.22,GOLD);
                m.box(0,0,.106*sign,.22,.004,.009,GOLD);
            }
            if (g.owner[i]>=0) lot(m,g,i,i==g.mark?elapsed:30);
            a.pop();
        }
        for (int p=0;p<4;p++) if ((g.mask&1<<p)!=0 || g.mask==0) {
            double[] v=token(g,p,age);
            double win=g.phase==WON && g.turn==p?ease(age/32):0;
            double out=g.phase==OUT && g.turn==p?ease(age/22):0;
            a.push();
            a.translate(v[0]*(1-win),.993+v[1]+win*(.37+.04*sin(age*.25)),v[2]*(1-win));
            a.multiply(RotationAxis.POSITIVE_Y.rotation((float)(v[3]+age*.13*win)));
            a.multiply(RotationAxis.POSITIVE_Z.rotation((float)(out*1.5)));
            float scale=(float)((1-out)*(1+win));
            if (scale>.001) {
                a.scale(scale,scale,scale);
                model(m,p);
            }
            a.pop();
        }
        if (g.mask!=0 && g.amount!=0 && elapsed>=0 && elapsed<21) {
            double[] src=token(g,g.turn,age),dst=g.recipient<0?new double[4]:token(g,g.recipient,age);
            for (int j=0;j<4;j++) {
                double t=(elapsed-j*2)/15;
                if (t<=0 || t>=1) continue;
                if (g.amount>0) t=1-t;
                a.push();
                a.translate(src[0]*(1-t)+dst[0]*t,1.09+.32*arc(t),src[2]*(1-t)+dst[2]*t);
                a.multiply(RotationAxis.POSITIVE_X.rotation((float)(t*PI*4)));
                m.box(0,0,0,.056,.012,.056,GOLD);
                a.pop();
            }
        }
    }

    private static void frame(Mesh m,double r,double y,double w,int c) {
        for (int s=-1;s<=1;s+=2) {
            m.top(r*s,y,0,w,2*r+w,c);
            m.top(0,y,r*s,2*r,w,c);
        }
    }

    private static void lot(Mesh m,Monopoly g,int i,double age) {
        MatrixStack a=m.matrices;
        double t=max(0,min(1,age/16)),u=g.action==CLAIM?pop(t):1;
        a.push();
        a.translate(-.077,0,.073);
        a.multiply(RotationAxis.POSITIVE_Y.rotation((float)((1-ease(t))*(g.action==CLAIM?2*PI:PI))));
        int color=(g.loan[i]!=0 ^ (g.action==LOAN || g.action==REDEEM) && t<.5)?0x777777:COLORS[g.owner[i]];
        boolean lien=g.loan[i]!=0;
        double pole=(lien?.015:.087)*u;
        m.box(0,0,0,.016,pole,.016,color);
        a.translate(0,pole,0);
        a.scale(.75f,.75f,.75f);
        model(m,g.owner[i],color,lien);
        a.pop();
        if (lien) {
            m.texture("estate/lien");
            m.top(0,.005,0,.19,.19,0xffffff);
            m.texture("grain");
            m.box(0,.008,.01,.075,.012,.048,0xd51628);
            m.box(0,.02,.01,.009,.002,.022,INK);
            for (int s=-1;s<=1;s+=2) m.box(.023*s,.008,-.028,.012,.012,.032,0xd51628);
            m.box(0,.008,-.045,.056,.012,.012,0xd51628);
        }
        int level=g.houses[i];
        if (level==5) {
            double h=g.action==BUILD?ease(2*t):1;
            if (h<1) homes(m,4,1-h,1-h);
            double k=pop(2*t-1);
            m.box(0,0,-.08,.12*k,.08*k,.052*k,0xc53932);
            m.box(0,.08*k,-.08,.135*k,.024*k,.064*k,0x892327);
        } else homes(m,level,1,g.action==BUILD?pop(t):1);
    }
    private static void homes(Mesh m,int n,double spread,double last) {
        for (int j=0;j<n;j++) {
            double k=j==n-1?last:spread,x=(j-1.5)*.05*spread;
            m.box(x,0,-.084,.04*k,.042*k,.038*k,0x24975a);
            m.box(x,.042*k,-.084,.047*k,.016*k,.044*k,0x155638);
        }
    }
    private static void model(Mesh m,int p) {
        model(m,p,COLORS[p],false);
    }
    private static void model(Mesh m,int p,int color,boolean lien) {
        int trim=lien?0x60616a:GOLD;
        m.box(0,0,0,.074,.015,.074,color);
        if (p==0) {
            m.box(0,.015,0,.066,.01,.066,INK);
            m.box(0,.025,0,.046,.056,.046,color);
            m.box(0,.033,0,.048,.01,.048,trim);
        } else if (p==1) {
            m.box(0,.025,0,.055,.022,.079,color);
            m.box(0,.047,.006,.04,.02,.038,CREAM);
            for (int i:new int[]{-1,1}) for (int j:new int[]{-1,1})
                m.box(.031*i,.015,.025*j,.012,.026,.02,INK);
        } else if (p==2) {
            m.box(0,.015,0,.074,.022,.034,INK);
            m.box(0,.037,0,.006,.071,.006,trim);
            for (int i=0;i<6;i++) m.box(.007,.04+.01*i,0,.009*(6-i),.01,.008,color);
        } else {
            m.box(0,.015,0,.057,.033,.057,color);
            for (int i:new int[]{-1,1}) for (int j:new int[]{-1,1})
                m.box(i*.022,.048,j*.022,.016,.025,.016,trim);
            m.box(0,.03,.029,.014,.014,.005,0xb52e40);
        }
    }
}
