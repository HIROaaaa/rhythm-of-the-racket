package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.card.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.Camera;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import net.minecraft.util.math.Vec3d;
import static io.github.hiroaaaa.ballsports.card.StarlightParty.*;

final class PartyClient {
    private static int held;
    private static final int[] KEYS={65,68,87,83,32,48,49,50,51,52,53,54};
    private PartyClient() {}
    static void tick(MinecraftClient mc,CardTableBlockEntity t) {
        if (t==null || t.party==null || !t.playing()) { held=0; return; }
        StarlightParty g=t.party;
        int bits=0;
        if (mc.currentScreen==null) for (int i=0;i<KEYS.length;i++)
            if (InputUtil.isKeyPressed(mc.getWindow().getHandle(),KEYS[i])) bits|=1<<i;
        int pressed=bits&~held;
        held=bits;
        if (g.phase==PLAY) {
            int keys=bits&31;
            if (g.arena.game!=PartyArena.RACE && g.arena.game!=PartyArena.BOSS)
                keys=MinigameCameraPreset.project(bits,mc.gameRenderer.getCamera().getYaw(),AirClient.rotation(t));
            AirClient.send(t,64+keys);
            return;
        }
        if (t.seat(mc.player.getUuid())!=g.turn) return;
        if (g.phase==ROLL && (pressed&16)!=0) AirClient.send(t,6);
        else if (g.phase==FORK && (pressed&3)!=0) AirClient.send(t,(pressed&2)>>1);
        else if (pressed>=32) {
            int key=Integer.numberOfTrailingZeros(pressed>>5);
            if (g.phase==ROLL && key>=1 && key<=3) AirClient.send(t,9+key);
            else if (g.phase==STEAL && key>=1 && key<=4) AirClient.send(t,key-1);
            else if (g.phase==SHOP || g.phase==BUY || g.phase==EXACT) AirClient.send(t,key);
        }
    }
    static void click(MinecraftClient mc,CardTableBlockEntity t) {
        StarlightParty g=t.party;
        if (!t.playing() || t.seat(mc.player.getUuid())!=g.turn) return;
        if (g.phase==ROLL) AirClient.send(t,6);
        if (g.phase!=FORK) return;
        Camera cam=mc.gameRenderer.getCamera();
        float angle=(float)AirClient.rotation(t);
        Vec3d o=cam.getPos().subtract(Vec3d.ofBottomCenter(t.getPos())).rotateY(angle);
        Vec3d d=Vec3d.fromPolar(cam.getPitch(),cam.getYaw()).rotateY(angle);
        if (d.y>=0) return;
        Vec3d p=o.add(d.multiply((1.20-o.y)/d.y));
        for (int i=0;i<2;i++) {
            int q=next(g.pos[g.turn],i==1);
            if (Math.hypot(p.x/BoardMotion.SCALE-PartyRenderer.px(q),p.z/BoardMotion.SCALE-PartyRenderer.pz(q))<.14) {
                AirClient.send(t,i);
                break;
            }
        }
    }
    static String msg(String key,Object... args) { return Text.translatable("party.ballsports."+key,args).getString(); }
    private static void line(MinecraftClient mc,DrawContext c,String text,int x,int y,int color) {
        float scale=Math.min(1,(2*x-8f)/Math.max(1,mc.textRenderer.getWidth(text)));
        c.getMatrices().push();
        c.getMatrices().translate(x,y,0);
        c.getMatrices().scale(scale,scale,1);
        c.drawCenteredTextWithShadow(mc.textRenderer,text,0,0,color);
        c.getMatrices().pop();
    }
    static void hud(MinecraftClient mc,DrawContext c,CardTableBlockEntity t,int x) {
        StarlightParty g=t.party;
        if (g.mask==0) { line(mc,c,msg("idle"),x,12,0xffda82); return; }
        PartyArena a=g.arena;
        boolean mini=g.phase>=INTRO && g.phase<=RETURN;
        int me=t.seat(mc.player.getUuid());
        String title=mini?msg("game"+a.game)+"  "+(g.phase==INTRO?(g.age<50?"":String.valueOf((129-g.age)/20)):
                (a.duration()-a.time+19)/20+"s"):msg("round",g.round,g.limit,g.turn+1);
        if (g.phase==WON) title=msg("won");
        line(mc,c,title,x,6,0xffdb82);
        for (int i=0;i<4;i++) if (g.has(i)) {
            int cx=x+(2*i-3)*x/4;
            String stat=(me==i?">":"")+"#"+(i+1)+" "+(mini?(a.game<3?"FFA":msg(a.game==5?"role"+a.team[i]:"team"+a.team[i]))+
                    " "+(g.phase==PRIZE?"+"+a.reward[i]:a.score[i]):g.stars[i]+"★ "+g.coins[i]+"$");
            if (g.phase==WON) stat=(g.rank(i)+1)+". "+stat;
            c.drawCenteredTextWithShadow(mc.textRenderer,stat,cx,20,PartyRenderer.COLORS[i]);
            if (g.phase==PRIZE && a.reward[i]>0) {
                double u=BoardMotion.ease(g.age/32.);
                int tx=(int)(x+(cx-x)*u),ty=(int)(20+(1-u)*70);
                c.fill(tx-2,ty-2,tx+3,ty+3,0xffffcb32);
            }
        }
        if (mini) {
            line(mc,c,msg("hint"+a.game),x,34,0xffffff);
            if (me>=0 && g.phase==PLAY) line(mc,c,msg("cool",a.cool[me]),x,46,0x8effff);
        } else if (g.phase==WON) {
            String prizes="";
            for (int i=0;i<4;i++) if (g.bonus[i]!=0) prizes+=" #"+(i+1)+" "+msg("bonus"+g.bonus[i]);
            line(mc,c,prizes,x,36,0xffffff);
        } else if (g.phase==LAND) {
            char type=TILES.charAt(g.pos[g.turn]);
            String result=msg("tile"+type);
            if (g.limit-g.round<3 && (type=='B' || type=='R')) result=type=='B'?"+6":"-6";
            if (g.event>0) result=msg("luck"+g.event);
            line(mc,c,result,x,34,0xffffff);
        }
        else if (g.phase==DICE || g.phase==WALK) line(mc,c,g.d1+(g.d2>0?" + "+g.d2:"")+" → "+g.steps,x,34,0xffffff);
        else if (g.phase==STAR) line(mc,c,"+1 ★",x,34,0xffcb32);
        else if (me==g.turn) {
            line(mc,c,msg("phase"+g.phase),x,34,0xffffff);
            if (g.phase==ROLL || g.phase==SHOP) {
                String items="";
                for (int i=0;i<(g.phase==ROLL?3:5);i++) {
                    int id=g.phase==ROLL?g.bag[me*3+i]:i+1;
                    if (id!=0) items+=" ["+(i+1)+"] "+msg("item"+id)+(g.phase==SHOP?" "+PRICE[id]+"$":"");
                }
                line(mc,c,items,x,46,0xffda82);
            }
        }
    }
}
