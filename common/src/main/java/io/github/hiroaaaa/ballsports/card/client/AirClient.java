package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.aeroplane.*;
import io.github.hiroaaaa.ballsports.card.*;
import io.github.hiroaaaa.ballsports.core.client.EntityAnimCache;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiCrosshairController;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.Camera;
import net.minecraft.entity.LivingEntity;
import net.minecraft.state.property.Properties;
import net.minecraft.text.Text;
import net.minecraft.util.math.*;

public final class AirClient {
    private static boolean held;
    private static final double[] lift=new double[16];
    private static CardTableBlockEntity current;
    private static long lastFrame;
    private AirClient() {}

    public static CardTableBlockEntity seated(MinecraftClient mc) {
        if (mc.player==null || !(mc.player.getVehicle() instanceof CardSeatEntity)) return null;
        CardTableBlockEntity t=((CardSeatEntity)mc.player.getVehicle()).table();
        return t!=null && !t.isRemoved() && t.air!=null && t.seat(mc.player.getUuid())>=0?t:null;
    }

    public static boolean menu(MinecraftClient mc) {
        CardTableBlockEntity t=seated(mc);
        if (t==null) return false;
        mc.setScreen(new CardScreen(t));
        return true;
    }

    public static void tick(MinecraftClient mc) {
        CardTableBlockEntity t=seated(mc);
        if (t!=current) {
            current=t;
            java.util.Arrays.fill(lift,0);
            held=false;
        }
        if (t==null || mc.currentScreen!=null) return;
        if (XiangqiCrosshairController.keyOpenMenu.wasPressed()) menu(mc);
        boolean down=mc.options.jumpKey.isPressed();
        if (down && !held && myTurn(mc,t) && t.air.phase==AirGame.ROLL) send(t,6);
        held=down;
    }

    private static boolean myTurn(MinecraftClient mc,CardTableBlockEntity t) {
        return mc.currentScreen==null && t.playing() && seated(mc)==t && t.seat(mc.player.getUuid())==t.air.turn;
    }

    private static void send(CardTableBlockEntity t,int value) {
        BallSportsServices.PLATFORM.sendToServer(CardTableBlockEntity.ACTION,b->{
            b.writeBlockPos(t.getPos());
            b.writeInt(t.revision());
            b.writeByte(CardTableBlockEntity.AIR_ACTION);
            b.writeByte(value);
        });
    }

    static double rotation(CardTableBlockEntity t) {
        Direction f=t.getCachedState().get(Properties.HORIZONTAL_FACING);
        return Math.atan2(f.getOffsetX(),-f.getOffsetZ());
    }

    private static int target(MinecraftClient mc,CardTableBlockEntity t) {
        if (!myTurn(mc,t)) return -1;
        Camera cam=mc.gameRenderer.getCamera();
        float angle=(float)rotation(t);
        Vec3d o=cam.getPos().subtract(Vec3d.ofBottomCenter(t.getPos())).rotateY(angle);
        Vec3d d=Vec3d.fromPolar(cam.getPitch(),cam.getYaw()).rotateY(angle);
        if (t.air.phase==AirGame.ROLL && d.y<0) {
            Vec3d p=o.add(d.multiply((1.04-o.y)/d.y));
            if (Math.abs(p.x)<1.06 && Math.abs(p.z)<1.06) return 16;
        }
        if (t.air.phase!=AirGame.PICK) return -1;
        return AirBoard.pick(t.air.planes,t.air.legal(),new double[]{o.x,o.y,o.z},new double[]{d.x,d.y,d.z});
    }

    public static boolean attack(MinecraftClient mc) {
        CardTableBlockEntity t=seated(mc);
        if (t==null) return false;
        int id=target(mc,t);
        if (id>=0) send(t,id==16?6:16+id);
        return true;
    }

    static int hover(CardTableBlockEntity t) {
        if (t!=current) return -1;
        int id=target(MinecraftClient.getInstance(),t);
        long now=System.nanoTime();
        double dt=Math.min(.05,(now-lastFrame)*1e-9);
        lastFrame=now;
        for (int i=0;i<16;i++) lift[i]=MathHelper.clamp(lift[i]+(i==id?1:-1)*dt*6,0,1);
        return id==16?-1:id;
    }

    static double lift(CardTableBlockEntity t,int i) {
        return current==t?AirBoard.smooth(lift[i]):0;
    }

    public static void hud(MinecraftClient mc,DrawContext c,int x) {
        CardTableBlockEntity t=seated(mc);
        if (t==null || mc.currentScreen!=null) return;
        AirGame a=t.air;
        int color=a.color(a.turn);
        String key=a.mask==0?"idle":a.phase==AirGame.WON?"won":a.phase==AirGame.PASS?
                (a.sixes==3 && (a.options&AirGame.PENALTY)!=0?"penalty":"pass"):
                a.phase==AirGame.DICE?"rolling":a.phase==AirGame.FLIGHT?"moving":
                !myTurn(mc,t)?"other":a.phase==AirGame.ROLL?"roll":"pick";
        Text msg=Text.translatable("air.ballsports."+key,Text.translatable("air.ballsports.color"+color),a.die);
        c.drawCenteredTextWithShadow(mc.textRenderer,msg,x,12,0xffffff);
        c.drawCenteredTextWithShadow(mc.textRenderer,Text.translatable("air.ballsports.controls"),x,25,0xffdd99);
    }

    public static EntityAnimCache.BonePose pose(LivingEntity e) {
        if (e==null || !(e.getVehicle() instanceof CardSeatEntity)) return null;
        CardTableBlockEntity t=((CardSeatEntity)e.getVehicle()).table();
        if (t==null || t.air==null || t.air.mask==0) return null;
        AirGame a=t.air;
        int s=t.seatOf(e.getUuid());
        if (s<0) return null;
        float age=e.getWorld().getTime()-a.since;
        boolean sad=(a.phase==AirGame.FLIGHT || a.phase==AirGame.PASS) && (a.victims>>(4*a.color(s))&15)!=0;
        boolean cheer=a.phase==AirGame.WON || a.phase==AirGame.FLIGHT && age>=8 &&
                (a.victims!=0 || a.planes[a.moving]-a.from>=12);
        if (!sad && (s!=a.turn || a.phase!=AirGame.DICE && a.phase!=AirGame.FLIGHT && !cheer)) return null;
        if (age<0 || age>32) return null;
        EntityAnimCache.BonePose p=new EntityAnimCache.BonePose();
        float w=(float)Math.sin(Math.PI*age/32);
        if (sad) { p.hasHeadOverride=true; p.headWorldRotX=.72f*w; p.bodyRotX=.32f*w; p.rightArmRotZ=.12f*w; }
        else if (cheer) {
            p.hasHeadOverride=true;
            p.headWorldRotX=.18f*w*(float)Math.sin(age*.8);
            p.rightArmRotX=-2.4f*w;
            p.rightArmRotZ=.45f*w*(float)Math.sin(age);
            p.leftArmRotX=-1.5f*w;
        } else if (a.phase==AirGame.DICE) {
            p.rightArmRotX=-w*(age<10?1.1f:1.65f);
            p.rightForeArmRotX=-w*(float)(.5+.45*Math.sin(age*1.6));
        } else {
            p.bodyRotX=.24f*w;
            p.rightArmRotX=-1.45f*w;
            p.rightForeArmRotX=-.3f*w;
        }
        return p;
    }
}
