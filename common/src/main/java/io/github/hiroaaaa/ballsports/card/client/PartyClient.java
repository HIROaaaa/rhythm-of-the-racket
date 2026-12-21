package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.card.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import net.minecraft.util.math.Vec3d;
import static io.github.hiroaaaa.ballsports.card.StarlightParty.*;

final class PartyClient {
    private static int held;
    private static final int[] KEYS={65,68,87,83,32,48,49,50,51,52,53,54};
    private PartyClient() {}
    static void reset() { held=0; }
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
            if (g.arena.game!=PartyArena.RACE && g.arena.game!=PartyArena.BOSS && g.arena.game!=PartyArena.REDLIGHT)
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
            else if (g.phase==REPLACE || g.phase==SHOP || g.phase==BUY || g.phase==EXACT) AirClient.send(t,key);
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
}
