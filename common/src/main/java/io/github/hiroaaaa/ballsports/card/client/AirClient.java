package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.core.client.TableSeatAccess;
import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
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
    private static boolean held,inventory;
    static boolean showItems=true;
    private static int prompted=-1;
    private static final double[] lift=new double[16];
    private static CardTableBlockEntity current;
    private static long lastFrame;
    private AirClient() {}

    public static CardTableBlockEntity seated(MinecraftClient mc) {
        net.minecraft.block.entity.BlockEntity table = TableSeatAccess.current(mc);
        return table instanceof CardTableBlockEntity && ((CardTableBlockEntity) table).board()
                ? (CardTableBlockEntity) table : null;
    }

    public static boolean menu(MinecraftClient mc) {
        CardTableBlockEntity t=seated(mc);
        if (t==null) return false;
        mc.setScreen(new CardScreen(t));
        return true;
    }

    public static void keyboard(net.minecraft.client.input.Input input) {
        CardTableBlockEntity t=seated(MinecraftClient.getInstance());
        if (t==null || t.pause.paused() || t.party==null || t.party.phase!=StarlightParty.PLAY) return;
        input.movementSideways=input.movementForward=0;
        input.pressingLeft=input.pressingRight=input.pressingForward=input.pressingBack=false;
        input.jumping=false;
    }

    public static void reset() {
        current=null;
        prompted=-1;
        showItems=true;
        inventory=false;
        held=false;
        lastFrame=0L;
        java.util.Arrays.fill(lift,0);
        PartyClient.reset();
        TableHud.reset();
        FolioClient.reset();
        CardSpectatorClient.reset();
    }

    public static boolean isInfoKeyActive(MinecraftClient mc) {
        CardTableBlockEntity t = seated(mc);
        if (t == null || mc.currentScreen != null || t.pause.paused()) return false;
        if (t.mono != null && myTurn(mc, t) && t.mono.duration() == 0) return true;
        return t.party != null && t.party.phase == StarlightParty.ROLL;
    }

    public static boolean triggerInfoKey(MinecraftClient mc) {
        CardTableBlockEntity t = seated(mc);
        if (t == null || mc.currentScreen != null || t.pause.paused()) return false;
        if (t.mono != null && myTurn(mc, t) && t.mono.duration() == 0) {
            inventory = true;
            mc.setScreen(new EstateScreen(t, property(t)));
            return true;
        }
        if (t.party != null && t.party.phase == StarlightParty.ROLL) {
            inventory = true;
            showItems = !showItems;
            return true;
        }
        return false;
    }

    public static void tick(MinecraftClient mc) {
        CardTableBlockEntity t=seated(mc);
        if (t!=current) {
            current=t;
            prompted=-1;
            showItems=true;
            java.util.Arrays.fill(lift,0);
            held=false;
        }
        PartyClient.tick(mc,t != null && t.pause.paused() ? null : t);
        FolioClient.tick(mc,t != null && t.pause.paused() ? null : t);
        if (t==null || mc.currentScreen!=null) return;
        if (XiangqiCrosshairController.keyOpenMenu.wasPressed()) menu(mc);
        if (t.pause.paused()) return;
        boolean key=net.minecraft.client.util.InputUtil.isKeyPressed(mc.getWindow().getHandle(),73);
        if (key && !inventory) triggerInfoKey(mc);
        inventory=key;
        if (t.party!=null) return;
        boolean down=mc.options.jumpKey.isPressed();
        if (t.folios!=null) {
            if (down && !held) FolioClient.reopenIfMyWindow(mc,t);
        } else if (t.mono!=null) {
            Monopoly g=t.mono;
            if (myTurn(mc,t) && g.duration()==0) {
                if (g.phase==Monopoly.BUY || g.phase==Monopoly.DEBT) {
                    if (prompted!=t.revision() || down && !held) {
                        prompted=t.revision();
                        mc.setScreen(new EstateScreen(t,property(t)));
                    }
                } else if (down && !held) {
                    if (g.jail[g.turn]>0) mc.setScreen(new EstateScreen(t,property(t)));
                    else send(t,6);
                }
            }
        } else if (down && !held && myTurn(mc,t) && t.air.phase==AirGame.ROLL) send(t,6);
        held=down;
    }

    private static boolean myTurn(MinecraftClient mc,CardTableBlockEntity t) {
        if (t.folios!=null) return false;
        return mc.currentScreen==null && !t.pause.paused() && t.playing() && seated(mc)==t && t.seat(mc.player.getUuid())==(t.mono!=null?t.mono.turn:t.air.turn);
    }

    static void send(CardTableBlockEntity t,int value) {
        BallSportsServices.PLATFORM.sendToServer(CardTableBlockEntity.ACTION,b->{
            b.writeBlockPos(t.getPos());
            b.writeInt(t.revision());
            b.writeByte(CardTableBlockEntity.AIR_ACTION);
            b.writeByte(value);
        });
    }

    public static double rotation(CardTableBlockEntity t) {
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
        return AirBoard.pick(t.air.planes,t.air.legal(),new double[]{o.x,o.y-BoardMotion.SURFACE+AirBoard.TOP,o.z},new double[]{d.x,d.y,d.z});
    }

    private static CardTableBlockEntity watching(MinecraftClient mc) {
        CardTableBlockEntity t=seated(mc);
        if (t!=null || mc.world==null || !(mc.crosshairTarget instanceof net.minecraft.util.hit.BlockHitResult)) return t;
        BlockPos pos=((net.minecraft.util.hit.BlockHitResult)mc.crosshairTarget).getBlockPos();
        net.minecraft.block.BlockState state=LoadedBlocks.stateOrAir(mc.world, pos);
        if (state.getBlock() instanceof CardTablePartBlock) pos=CardTablePartBlock.centerPosOf(pos,state);
        else if (!(state.getBlock() instanceof CardTableBlock)) return null;
        net.minecraft.block.entity.BlockEntity be=LoadedBlocks.entity(mc.world, pos);
        if (!(be instanceof CardTableBlockEntity)) return null;
        t=(CardTableBlockEntity)be;
        return t.board()?t:null;
    }

    static int property(CardTableBlockEntity t) {
        MinecraftClient mc=MinecraftClient.getInstance();
        if (watching(mc)!=t || mc.currentScreen!=null) return -1;
        Camera cam=mc.gameRenderer.getCamera();
        float angle=(float)rotation(t);
        Vec3d o=cam.getPos().subtract(Vec3d.ofBottomCenter(t.getPos())).rotateY(angle);
        Vec3d d=Vec3d.fromPolar(cam.getPitch(),cam.getYaw()).rotateY(angle);
        if (d.y>=0) return -1;
        Vec3d p=o.add(d.multiply((BoardMotion.SURFACE-o.y)/d.y));
        if (t.party!=null) {
            for (int i=0;i<36;i++)
                if (Math.hypot(p.x/BoardMotion.SCALE-PartyRenderer.px(i),p.z/BoardMotion.SCALE-PartyRenderer.pz(i))<.112) return i;
            return -1;
        }
        return BoardMotion.pick(p.x/BoardMotion.SCALE,p.z/BoardMotion.SCALE);
    }

    public static boolean attack(MinecraftClient mc) {
        CardTableBlockEntity t=seated(mc);
        if (t==null) return false;
        if (t.pause.paused()) return true;
        if (t.folios!=null) {
            FolioClient.reopenIfMyWindow(mc,t);
            return true;
        }
        if (t.party!=null) { PartyClient.click(mc,t); return true; }
        if (t.mono!=null) {
            if (myTurn(mc,t) && t.mono.duration()==0) mc.setScreen(new EstateScreen(t,property(t)));
            return true;
        }
        int id=target(mc,t);
        if (id>=0) send(t,id==16?6:16+id);
        return true;
    }

    static int hover(CardTableBlockEntity t) {
        if (t!=current || t.air==null) return -1;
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

    public static boolean hud(MinecraftClient mc,DrawContext c) {
        CardTableBlockEntity t=watching(mc);
        if (t==null || mc.currentScreen!=null) return false;
        if (io.github.hiroaaaa.ballsports.core.client.TablePauseLabel.hud(c, t.pause.waiting())) return true;
        if (t.folios!=null) {
            FolioHudRenderer.drawShared(mc,c,t,false,0,-1);
            return true;
        }
        int hover=-1;
        if (t.air!=null && t.air.mask!=0) {
            Camera cam=mc.gameRenderer.getCamera();
            float angle=(float)rotation(t);
            Vec3d o=cam.getPos().subtract(Vec3d.ofBottomCenter(t.getPos())).rotateY(angle);
            Vec3d d=Vec3d.fromPolar(cam.getPitch(),cam.getYaw()).rotateY(angle);
            int active=0;
            for (int i=0;i<4;i++) if (t.air.active(i)) active|=15<<(4*i);
            hover=AirBoard.pick(t.air.planes,active,new double[]{o.x,o.y-BoardMotion.SURFACE+AirBoard.TOP,o.z},new double[]{d.x,d.y,d.z});
        } else if (t.air==null) hover=property(t);
        new TableHud(mc,c,t).draw(hover);
        return true;
    }

    public static EntityAnimCache.BonePose pose(LivingEntity e) {
        if (e==null || !(e.getVehicle() instanceof CardSeatEntity)) return null;
        CardTableBlockEntity t=((CardSeatEntity)e.getVehicle()).table();
        if (t!=null && t.folios!=null) return FolioClient.pose(t,e);
        if (t!=null && t.party!=null) {
            StarlightParty g=t.party;
            int s=t.seatOf(e.getUuid());
            if (s<0 || !g.has(s)) return null;
            if (g.phase==StarlightParty.PLAY) {
                EntityAnimCache.BonePose p=arms(16,false,false,false);
                p.leftArmRotX=-1.4f+.09f*(float)Math.sin(g.age);
                p.rightArmRotX=-2.8f-p.leftArmRotX;
                return p;
            }
            if (g.phase==StarlightParty.PRIZE || g.phase==StarlightParty.WON) {
                boolean win=g.phase==StarlightParty.WON?g.rank(s)==0:g.arena.place(s)==0;
                return arms(g.phase==StarlightParty.WON?e.age%32:g.age,!win,win,false);
            }
            if (s!=g.turn) return null;
            if (g.phase==StarlightParty.DICE) return arms(g.age*1.7f,false,false,true);
            if (g.phase==StarlightParty.STAR) return arms(g.age*1.4f,false,true,false);
            if (g.phase==StarlightParty.LAND && g.event<0) return arms(g.age*1.7f,true,false,false);
            return null;
        }
        if (t!=null && t.mono!=null) return estatePose(t.mono,t.seatOf(e.getUuid()),e.getWorld().getTime());
        if (t==null || t.air==null || t.air.mask==0) return null;
        AirGame a=t.air;
        int s=t.seatOf(e.getUuid());
        if (s<0) return null;
        float age=e.getWorld().getTime()-a.since;
        boolean sad=(a.phase==AirGame.FLIGHT || a.phase==AirGame.PASS) && (a.victims>>(4*a.color(s))&15)!=0;
        boolean cheer=a.phase==AirGame.WON || a.phase==AirGame.FLIGHT && age>=8 &&
                (a.victims!=0 || a.planes[a.moving]-a.from>=12);
        if (!sad && (s!=a.turn || a.phase!=AirGame.DICE && a.phase!=AirGame.FLIGHT && !cheer)) return null;
        return arms(age,sad,cheer,a.phase==AirGame.DICE);
    }

    private static EntityAnimCache.BonePose estatePose(Monopoly g,int s,long now) {
        if (s<0 || g.mask==0) return null;
        boolean received=g.recipient==s && g.amount<0 && now-g.changed<20;
        if (s!=g.turn && !received) return null;
        boolean recent=now-g.changed<20;
        boolean cheer=received || g.phase==Monopoly.WON || recent && g.amount>0 && g.mark<0;
        boolean sad=!cheer && (g.phase==Monopoly.JAIL || g.phase==Monopoly.OUT || recent && g.amount<=-100 && g.mark<0);
        boolean roll=g.phase==Monopoly.DICE;
        if (!roll && !sad && !cheer && !(recent && g.mark>=0)) return null;
        return arms((now-(roll || !recent?g.since:g.changed))*1.6f,sad,cheer,roll);
    }

    private static EntityAnimCache.BonePose arms(float age,boolean sad,boolean cheer,boolean roll) {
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
        } else if (roll) {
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
