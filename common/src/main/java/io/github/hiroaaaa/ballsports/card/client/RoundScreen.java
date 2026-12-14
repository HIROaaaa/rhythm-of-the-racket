package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.card.*;
import io.github.hiroaaaa.ballsports.card.CardRound.Action;
import io.github.hiroaaaa.ballsports.card.CardRound.View;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import java.util.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RotationAxis;
import static io.github.hiroaaaa.ballsports.card.CardRound.Action.*;
import static io.github.hiroaaaa.ballsports.card.CardRules.Game.*;

public final class RoundScreen extends Screen {
    private final CardTableBlockEntity table;
    private final BitSet picked=new BitSet();
    private final List<Integer> order=new ArrayList<>();
    private final List<ButtonWidget> buttons=new ArrayList<>();
    private final Set<ButtonWidget> primary=new HashSet<>();
    private ButtonWidget pressed;
    private long pressUntil;
    private View v,shownPublic;
    private int[] shownCards;
    private String shownPattern;
    private int seat=-1,version=-1,amount,offset,rows;
    private boolean sorted,captured,dragValue,oldHud;
    private final CardPointer cursor=new CardPointer();
    private double rawX,rawY;
    private int drag=-1,hovered=-1;
    private long liftStart;

    private static boolean renderingFirstPersonArm;

    public static boolean pose(PlayerEntity player,net.minecraft.client.render.entity.model.PlayerEntityModel<?> model,float partial) {
        if (renderingFirstPersonArm) return false;
        if (!(player.getVehicle() instanceof CardSeatEntity)) return false;
        CardTableBlockEntity t=((CardSeatEntity)player.getVehicle()).table();
        if (t==null || t.display()==null) return false;
        int i=t.seat(player.getUuid());
        if (i<0) return false;
        float flick=t.gesture(i,partial,true),pick=t.gesture(i,partial,false);
        model.leftArm.pitch=-1.19f+.017f*(float)Math.sin((player.age+partial)*.11);
        model.leftArm.yaw=.22f;
        model.rightArm.pitch=-.80f-.52f*pick-.93f*flick;
        model.rightArm.yaw=-.22f-.55f*pick+.22f*flick;
        return true;
    }
    private Action popup;
    private long notice;
    private static final int GOLD=0xffd887, WHITE=0xfff6e7;

    public static void register() {
        CardScreen.registerRoster();
        BallSportsServices.client().registerEndClientTick(mc->{
            if (mc.player==null || mc.currentScreen!=null || !(mc.player.getVehicle() instanceof CardSeatEntity)) return;
            CardTableBlockEntity t=((CardSeatEntity)mc.player.getVehicle()).table();
            if (t!=null && t.playing() && t.seat(mc.player.getUuid())>=0) mc.setScreen(new RoundScreen(t));
        });
        CardTableBlockEntity.openGame=t -> MinecraftClient.getInstance().setScreen(new RoundScreen(t));
        BallSportsServices.client().registerS2C(CardTableBlockEntity.VIEW,buf -> {
            BlockPos pos=buf.readBlockPos();
            int revision=buf.readInt();
            int[] data=buf.readIntArray(1024);
            MinecraftClient mc=MinecraftClient.getInstance();
            mc.execute(() -> {
                if (mc.world!=null && mc.world.getBlockEntity(pos) instanceof CardTableBlockEntity)
                    ((CardTableBlockEntity)mc.world.getBlockEntity(pos)).receive(revision,data);
            });
        });
    }
    private RoundScreen(CardTableBlockEntity t) {
        super(label(t.rules.game()));
        table=t;
    }
    private static Text label(Object key,Object... args) {
        return Text.translatable("card.ballsports."+key.toString().toLowerCase(Locale.ROOT),args);
    }
    private void send(int code,int value) {
        int[] cards=code==32+PLAY.ordinal()?picked.stream().toArray():new int[0];
        BallSportsServices.PLATFORM.sendToServer(CardTableBlockEntity.ACTION,b -> {
            b.writeBlockPos(table.getPos());
            b.writeInt(version);
            b.writeByte(code);
            if (code>=32 && code<100) { b.writeInt(value); b.writeIntArray(cards); }
        });
    }
    private void button(Text text,Runnable press) {
        buttons.add(new ButtonWidget(0,0,50,17,text,b -> {
            pressed=b;
            pressUntil=System.nanoTime()+110000000L;
            press.run();
        },supplier->supplier.get()) {
            @Override public void playDownSound(net.minecraft.client.sound.SoundManager manager) {}
        });
    }
    private void choose(Action a) {
        if (a==COMPARE || a==PLAY && table.rules.game()==UNO && picked.cardinality()==1
                && v.hands[seat][picked.nextSetBit(0)]>=52) {
            popup=a;
            clearAndInit();
        } else send(32+a.ordinal(),a==PLAY?0:amount);
    }
    private void controls() {
        if (popup!=null) {
            for (int i=0;i<(popup==PLAY?4:v.hands.length);i++) {
                int k=i;
                if (popup==COMPARE && (i==seat || (v.flags[i]&128)!=0)) continue;
                button(popup==PLAY?label(CardFaces.COLORS[k]):Text.literal("#"+(i+1)),()->send(32+popup.ordinal(),k));
            }
            button(label("back"),()->{popup=null;clearAndInit();});
            return;
        }
        if (seat<0) {
            if (!table.playing()) {
                if (table.allMaids()) button(label("start"),()->send(31,0));
                else button(label("join"),()->send(23,0));
            }
            return;
        }
        if (!table.playing()) {
            if (!table.ready(seat)) button(label("switch"),()->send(27,0));
            button(label(table.ready(seat)?"unready":"ready"),()->send(25,0));
            if (table.ready(seat)) button(label("start"),()->send(26,0));
        } else if (v!=null) {
            for (Action a:Action.values()) if (v.allows(a)) {
                button(label(a),()->choose(a));
                if (a==PLAY || a==BID || a==RAISE || a==ALL_IN || a==SHOUT || a==HIT || a==BET || a==CALL)
                    primary.add(buttons.get(buttons.size()-1));
            }
            if (v.allows(BET) || v.allows(RAISE) || v.allows(BID)) {
                int step=table.rules.game()==BLACKJACK?2:1;
                button(Text.literal("− "+amount),()->{amount=Math.max(v.min,amount-step);clearAndInit();});
                buttons.get(buttons.size()-1).active=amount>v.min;
                button(Text.literal("+ "+step),()->{amount=Math.min(v.max,amount+step);clearAndInit();});
                button(Text.literal("×2"),()->{amount=Math.min(v.max,amount*2);clearAndInit();});
                button(Text.literal("↑ "+v.max),()->{amount=v.max;clearAndInit();});
                for (int i=buttons.size()-3;i<buttons.size();i++) buttons.get(i).active=amount<v.max;
            }
            if (table.rules.game()==DOU_DIZHU || table.rules.game()==UNO) {
                button(label("sort"),()->{send(CardRules.SORT,0);sorted=!sorted;clearAndInit();});
                if (v.allows(PLAY) && table.rules.game()==DOU_DIZHU) button(label("suggest"),()->{
                    picked.clear();
                    if (v.hint.length==0) notice=System.nanoTime()+1300000000L;
                    for (int i:v.hint) picked.set(i);
                });
            }
        }
        button(label("settings"),()->client.setScreen(new CardScreen(table)));
        button(label("leave"),()->{send(24,0);close();});
    }

    @Override protected void init() {
        View incoming=table.hand();
        if (version!=table.revision() || incoming!=v) {
            version=table.revision();
            v=incoming;
            seat=table.seat(client.player.getUuid());
            picked.clear();
            popup=null;
            offset=0;
            drag=hovered=-1;
            amount=v==null?0:v.min;
        }
        order.clear();
        if (v!=null && seat>=0 && seat<v.hands.length) {
            for (int i=0;i<v.hands[seat].length;i++) order.add(i);
            if (sorted) order.sort(Comparator.comparingInt(i -> {
                int c=v.hands[seat][i];
                return table.rules.game()==UNO || c>=52?c:(c%13+12)%13;
            }));
        }
        primary.clear();
        buttons.clear();
        controls();
        int cols=Math.max(1,Math.min(Math.max(5,width/(active()?46:60)),buttons.size()));
        int w=Math.min(active()?60:72,(width-8)/cols);
        rows=1+(buttons.size()-1)/cols;
        for (int i=0;i<buttons.size();i++) {
            ButtonWidget b=buttons.get(i);
            int count=Math.min(cols,buttons.size()-i/cols*cols);
            b.setWidth(w-2);
            b.setPosition((width-count*w)/2+i%cols*w,height-20-19*((buttons.size()-1)/cols-i/cols));
            addDrawableChild(b);
        }
    }
    @Override public void tick() {
        BlockPos p=table.getPos();
        if (table.isRemoved() || client.player.squaredDistanceTo(p.getX()+.5,p.getY()+.5,p.getZ()+.5)>36) close();
        else if (seat>=0 && (table.seat(client.player.getUuid())<0
                || captured && !(client.player.getVehicle() instanceof CardSeatEntity))) close();
        else if (version!=table.revision() || table.hand()!=v) clearAndInit();
    }
    @Override public boolean shouldPause() { return false; }
    @Override public boolean keyPressed(int key,int scan,int mods) {
        if (key==256 && table.playing()) {
            client.setScreen(null);
            client.openGameMenu(false);
            return true;
        }
        boolean command=client.options.commandKey.matchesKey(key,scan);
        if (command || client.options.chatKey.matchesKey(key,scan)) {
            client.setScreen(new ChatScreen(command?"/":""));
            return true;
        }
        return super.keyPressed(key,scan,mods);
    }
    @Override public void renderBackground(DrawContext c,int x,int y,float delta) {}
    private boolean active() { return table.playing() && seat>=0; }

    private void pointer() {
        if (!active()) { release(); return; }
        if (!captured) {
            captured=true;
            oldHud=client.options.hudHidden;
            client.options.hudHidden=true;
            org.lwjgl.glfw.GLFW.glfwSetInputMode(client.getWindow().getHandle(),org.lwjgl.glfw.GLFW.GLFW_CURSOR,
                    org.lwjgl.glfw.GLFW.GLFW_CURSOR_DISABLED);
            rawX=client.mouse.getX();
            rawY=client.mouse.getY();
            cursor.move(width*.35-cursor.x(),height*.76-cursor.y(),width,height,1);
        }
        double x=client.mouse.getX(),y=client.mouse.getY();
        cursor.move((x-rawX)*width/client.getWindow().getWidth(),(y-rawY)*height/client.getWindow().getHeight(),
                width,height,CardScreen.sensitivity);
        rawX=x;
        rawY=y;
    }

    private void release() {
        if (!captured) return;
        captured=false;
        client.options.hudHidden=oldHud;
        org.lwjgl.glfw.GLFW.glfwSetInputMode(client.getWindow().getHandle(),org.lwjgl.glfw.GLFW.GLFW_CURSOR,
                org.lwjgl.glfw.GLFW.GLFW_CURSOR_NORMAL);
    }
    @Override public void removed() { release(); }

    private int size() { return Math.min(47,Math.max(24,height/9)); }
    private int breadth() { return active()?width*2/3:width; }
    private int capacity() { return Math.max(1,(breadth()-size()-14)/7+1); }
    private int count() { return Math.min(capacity(),order.size()); }
    private int spacing() { return Math.min(size()*2/3,(breadth()-size()-14)/Math.max(1,count()-1)); }
    private int x(int i) { return (breadth()-size()-(count()-1)*spacing())/2+i*spacing(); }
    private int y(int i) {
        double f=(2.0*i-count()+1)/Math.max(1,count()-1);
        return height-(29+19*(rows-1))-size()*3/2+(int)(7*f*f)-(picked.get(order.get(offset+i))?9:0);
    }
    private int hover(double mx,double my) {
        return CardPointer.hit(mx,my,count(),x(0),spacing(),size(),this::y);
    }
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical) {
        drag=-1;
        offset=Math.max(0,Math.min(order.size()-count(),offset-(int)Math.signum(vertical)*3));
        return true;
    }
    @Override public boolean mouseClicked(double mx,double my,int button) {
        pointer();
        if (captured) { mx=cursor.x(); my=cursor.y(); }
        if (button==1 && captured) {
            if (popup!=null) { popup=null; clearAndInit(); }
            else if (!picked.isEmpty() && v!=null && v.allows(PLAY) && !hasShiftDown()) choose(PLAY);
            else picked.clear();
            return true;
        }
        int h=hover(mx,my);
        if (button==0 && popup==null && h>=0 && v.allows(PLAY)) {
            int i=order.get(h+offset);
            boolean was=picked.get(i);
            if (table.rules.game()==UNO) picked.clear();
            picked.set(i,!was);
            drag=h;
            dragValue=!was;
            send(9,0);
            return true;
        }
        return super.mouseClicked(mx,my,button);
    }
    @Override public boolean mouseReleased(double x,double y,int button) {
        drag=-1;
        return super.mouseReleased(captured?cursor.x():x,captured?cursor.y():y,button);
    }

    private void sweep(int h) {
        if (drag<0 || h<0 || h==drag || table.rules.game()==UNO) return;
        for (int i=Math.min(drag,h);i<=Math.max(drag,h);i++) picked.set(order.get(i+offset),dragValue);
        drag=h;
    }

    private void arm(DrawContext c, boolean left, CardArmLayout.Pose pose, float delta) {
        net.minecraft.client.render.entity.EntityRenderer<?> renderer =
                client.getEntityRenderDispatcher().getRenderer(client.player);
        if (!(renderer instanceof net.minecraft.client.render.entity.PlayerEntityRenderer)) return;
        net.minecraft.client.render.entity.PlayerEntityRenderer player =
                (net.minecraft.client.render.entity.PlayerEntityRenderer) renderer;
        int light = client.world == null ? 0xf000f0
                : client.getEntityRenderDispatcher().getLight(client.player, delta);
        c.draw();
        com.mojang.blaze3d.systems.RenderSystem.backupProjectionMatrix();
        com.mojang.blaze3d.systems.RenderSystem.setProjectionMatrix(
                client.gameRenderer.getBasicProjectionMatrix(CardArmLayout.HAND_FOV),
                com.mojang.blaze3d.systems.VertexSorter.BY_DISTANCE);
        org.joml.Matrix4fStack mv = com.mojang.blaze3d.systems.RenderSystem.getModelViewStack();
        mv.pushMatrix();
        mv.identity();
        com.mojang.blaze3d.systems.RenderSystem.applyModelViewMatrix();
        com.mojang.blaze3d.systems.RenderSystem.enableDepthTest();
        com.mojang.blaze3d.systems.RenderSystem.enableCull();
        com.mojang.blaze3d.systems.RenderSystem.clear(
                org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT, MinecraftClient.IS_SYSTEM_MAC);
        net.minecraft.client.render.DiffuseLighting.enableForLevel();
        try {
            net.minecraft.client.util.math.MatrixStack stack = new net.minecraft.client.util.math.MatrixStack();
            stack.translate(pose.tx, pose.ty, pose.tz);
            stack.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(pose.rzDeg));
            stack.multiply(RotationAxis.POSITIVE_X.rotationDegrees(pose.rxDeg));
            stack.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(pose.ryDeg));
            stack.translate(left ? -pose.armCenterX : pose.armCenterX, -pose.armLength, 0f);
            renderingFirstPersonArm = true;
            try {
                if (left) player.renderLeftArm(stack, c.getVertexConsumers(), light, client.player);
                else player.renderRightArm(stack, c.getVertexConsumers(), light, client.player);
            } finally {
                renderingFirstPersonArm = false;
            }
            c.draw();
        } finally {
            com.mojang.blaze3d.systems.RenderSystem.clear(
                    org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT, MinecraftClient.IS_SYSTEM_MAC);
            mv.popMatrix();
            com.mojang.blaze3d.systems.RenderSystem.applyModelViewMatrix();
            com.mojang.blaze3d.systems.RenderSystem.restoreProjectionMatrix();
            net.minecraft.client.render.DiffuseLighting.enableGuiDepthLighting();
        }
    }

    private void face(DrawContext c,int id,int x,int y,int w) {
        c.drawTexture(BallSportsMod.id("textures/card/"+CardFaces.path(table.rules.game(),id)+".png"),
                x,y,w,w*3/2,0,0,96,144,96,144);
    }
    private void line(DrawContext c,String text,int x,int y,int w,int color) {
        c.drawTextWithShadow(textRenderer,textRenderer.trimToWidth(text,w),x,y,color);
    }
    private void plaque(DrawContext c,ButtonWidget b,boolean over) {
        boolean down=pressed==b && System.nanoTime()<pressUntil;
        boolean main=primary.contains(b);
        int x=b.getX(),y=b.getY()+(down?1:over?-1:0),w=b.getWidth();
        int edge=!b.active?0xff807e77:over?0xffffeea4:main?0xffffce68:0xffd6a25b;
        if (over) c.fill(x-1,y-1,x+w+1,y+18,0x99ffb946);
        c.fill(x,y,x+w,y+18,0xff1c100e);
        c.fill(x+1,y+1,x+w-1,y+16,edge);
        c.fillGradient(x+2,y+2,x+w-2,y+15,!b.active?0xff535454:main?0xffcf4926:0xff70402a,
                !b.active?0xff303334:main?0xff761d14:0xff321b19);
        c.fill(x+3,y+2,x+w-3,y+3,down?0x90000000:0x55ffdf94);
        for (int dx:new int[]{2,w-4}) c.fill(x+dx,y+7,x+dx+2,y+10,edge);
        String text=b.getMessage().getString();
        float scale=Math.min(1f,(w-9f)/Math.max(1,textRenderer.getWidth(text)));
        c.getMatrices().push();
        c.getMatrices().translate(x+w/2f,y+8.5f,0);
        c.getMatrices().scale(scale,scale,1);
        c.drawCenteredTextWithShadow(textRenderer,text,0,-4,b.active?WHITE:0xaaa9a6);
        c.getMatrices().pop();
    }

    private String actor(int i) {
        if (i<0 || i>=table.rules.seats()) return "";
        UUID id=table.occupant(i);
        PlayerEntity p=id==null?null:client.world.getPlayerByUuid(id);
        String name=table.maidSeat(i)?table.maidName(i):p==null?"":p.getName().getString();
        return "#"+(i+1)+" "+textRenderer.trimToWidth(name,54);
    }

    private void recent(DrawContext c,View pub,boolean result) {
        CardRules.Game game=table.rules.game();
        if (shownPublic!=pub) {
            shownPublic=pub;
            shownCards=CardDisplay.faces(game,pub);
            if (game==DOU_DIZHU) shownPattern=CardDisplay.pattern(shownCards);
        }
        int[] cards=shownCards;
        String action=pub.lastAction==null?label("dealt").getString():
                actor(pub.lastSeat)+" "+label(pub.lastAction).getString();
        if (game==DOU_DIZHU && cards.length>0) {
            String lead=actor(pub.leader)+" "+label(shownPattern).getString();
            action=pub.lastAction==PLAY?lead:lead+" · "+action;
        }
        if (game==UNO && pub.color>=0 && pub.color<4) {
            int top=cards.length==0?-1:cards[0];
            action+=" · "+(top==53?"+4 ":top%13==12?"+2 ":"")+label(CardFaces.COLORS[pub.color]).getString();
        }
        int y=result?111:34,w=height<300?20:26;
        int step=Math.min(w+1,(width-22-w)/Math.max(1,cards.length-1));
        int right=Math.min(width-5,Math.max(textRenderer.getWidth(action)+16,16+w+step*(cards.length-1)));
        c.fill(5,y,right,y+15+(cards.length==0?0:w*3/2+2),0xda102824);
        c.fill(5,y,7,y+15,0xffe5b968);
        line(c,action,10,y+3,right-12,GOLD);
        for (int i=0;i<cards.length;i++) face(c,cards[i],10+i*step,y+14,w);
    }

    @Override public void render(DrawContext c,int mx,int my,float delta) {
        boolean result=v!=null && v.phase==CardRound.Phase.RESULT;
        pointer();
        if (captured) {
            mx=cursor.x();
            my=cursor.y();
            if (client.player.getVehicle() instanceof CardSeatEntity) {
                client.player.setYaw(client.player.getVehicle().getYaw());
                client.player.setPitch(16);
            }
        }
        if (!table.playing()) c.fill(0,0,width,92,0xb810252a);
        String state=label(v==null?"lobby":v.phase).getString();
        if (v!=null && v.turn>=0) state+="  #"+(v.turn+1)+"   "+label("stake_now",v.price).getString();
        if (v!=null && v.points>=0) state+="   "+label("points",v.points/2.0).getString();
        line(c,label(table.rules.game()).getString()+" · "+state,6,5,width-35,GOLD);
        if (v!=null && v.color>=0 && v.color<4) c.fill(width-27,4,width-6,14,0xff000000|CardFaces.TINT[v.color]);
        long ticks=Math.max(0,table.deadline()-client.world.getTime());
        c.fill(0,17,(int)(width*Math.min(600,ticks)/600),19,ticks<100?0xffee7559:0xff68debe);
        if (!table.playing()) for (int i=0;i<table.rules.seats();i++) {
            UUID id=table.occupant(i);
            PlayerEntity p=id==null?null:client.world.getPlayerByUuid(id);
            String name=table.maidSeat(i)?table.maidName(i):p==null?id==null?"—":"…":p.getName().getString();
            String prefix=(i==seat?"›":"")+(i+1)+(table.ready(i)?"✓":"");
            String score="";
            if (v!=null && i<v.hands.length) {
                if (table.rules.game()==DOU_DIZHU && v.flags[i]==1) prefix+="★";
                if (table.rules.game()==TEXAS_HOLDEM && i==v.button) prefix+="D";
                score=result?(v.net[i]>0?"+":"")+v.net[i]:(v.flags[i]&128)!=0?"×":v.hands[i].length+" / "+v.paid[i];
            }
            int left=5+(i%2)*(width/2),top=23+i/2*12;
            int space=width/2-59;
            if (v!=null && i<v.hands.length && v.hands[i].length!=0) {
                int[] cards=v.hands[i];
                int shown=Math.min(6,cards.length);
                if (cards[0]>=0 || cards[cards.length-1]>=0) {
                    space-=shown*7+2;
                    for (int j=0;j<shown;j++) face(c,cards[j],left+space+2+j*7,top-1,8);
                }
            }
            line(c,prefix+" "+name,left,top,space,v!=null && i==v.turn?GOLD:WHITE);
            line(c,score,left+width/2-57,top,51,result && v.net[i]<0?0xff9386:0x82edbf);
        }
        Text tip=label("help_"+table.rules.game().name().toLowerCase(Locale.ROOT));
        if (!table.playing()) line(c,tip.getString(),6,72,width-12,WHITE);
        if (result && seat>=0 && seat<v.net.length) {
            int deltaChips=v.net[seat];
            String net=(deltaChips>0?"+":"")+deltaChips;
            Text text=label("balance",net,table.itemNet(seat));
            c.fill(width/2-106,93,width/2+106,110,0xff183d39);
            c.drawCenteredTextWithShadow(textRenderer,text,width/2,97,GOLD);
        } else if (table.playing() && v!=null) {
            String detail="";
            if (table.rules.game()==TEXAS_HOLDEM || table.rules.game()==ZHA_JIN_HUA)
                detail=label("pot",Arrays.stream(v.paid).sum()).getString();
            if (seat>=0 && seat<v.flags.length) {
                if (table.rules.game()==ZHA_JIN_HUA) {
                    int call=v.price*((v.flags[seat]&1)==0?1:2);
                    detail+="   "+label("duel_cost",call,call*2).getString();
                }
                if (table.rules.game()==BLACKJACK && v.flags[seat]>0)
                    detail=label("second_hand",v.flags[seat]).getString();
            }
            if (System.nanoTime()<notice) detail=label("no_play").getString();
            line(c,detail,6,22,width-12,GOLD);
        } else if (!table.playing()) {
            Text help=table.rules.wagering()?label("escrow",table.stakeName(),table.rules.multiplier(),
                    CardVault.exposure(CardRound.liability(table.rules,Math.max(0,seat)),table.rules.multiplier())):label("free");
            line(c,help.getString(),6,82,width-12,GOLD);
        }
        if (v!=null) {
            if ((table.playing() || result) && table.display()!=null) recent(c,table.display(),result);
            int h=hover(mx,my);
            sweep(h);
            if (hovered!=h) { hovered=h; liftStart=System.nanoTime(); }
            int lift=(int)(6*CardLayout.smooth((System.nanoTime()-liftStart)/95000000.0));
            boolean arms=captured && count()>0 && client.options.getPerspective().isFirstPerson() && !client.player.isInvisible();
            boolean slim=arms && client.player.getSkinTextures().model().getName().equals("slim");
            double aspect=arms ? (double)client.getWindow().getWidth()/Math.max(1,client.getWindow().getHeight()) : 16.0/9.0;
            if (arms) {
                int mid=count()/2;
                int fanCenterX=(x(0)+x(count()-1)+size())/2;
                int fanBottomY=y(mid)+size()*3/2;
                arm(c,true,CardArmLayout.leftArm(width,height,aspect,fanCenterX,fanBottomY,slim),delta);
            }
            for (int i=0;i<count();i++) {
                int id=order.get(i+offset),y=y(i)-(i==h?lift:0);
                float angle=(2f*i-count()+1)/Math.max(1,count()-1)*.085f;
                int pivotX=x(i)+size()/2,pivotY=y+size()*3/2;
                c.getMatrices().push();
                c.getMatrices().translate(pivotX,pivotY,0);
                c.getMatrices().multiply(RotationAxis.POSITIVE_Z.rotation(i==h?0:angle));
                c.getMatrices().translate(-pivotX,-pivotY,0);
                if (picked.get(id)) c.fill(x(i)-2,y-2,x(i)+size()+2,y+size()*3/2+2,0xffffd364);
                face(c,v.hands[seat][id],x(i),y,size());
                c.getMatrices().pop();
            }
            if (h>=0 && spacing()<size()) face(c,v.hands[seat][order.get(h+offset)],x(h),y(h)-lift,size());
            if (arms) {
                float pick=table.gesture(seat,delta,false);
                float flick=table.gesture(seat,delta,true);
                int hx=h>=0?x(h):0;
                int hy=h>=0?y(h)-lift:0;
                arm(c,false,CardArmLayout.rightArm(width,height,aspect,mx,my,hx,hy,size(),h>=0,pick,flick,slim),delta);
            }
        }
        boolean hot=hovered>=0;
        for (ButtonWidget b:buttons) {
            boolean over=b.active && b.isMouseOver(mx,my);
            hot|=over;
            plaque(c,b,over);
        }
        if (captured) {
            c.getMatrices().push();
            c.getMatrices().translate(mx,my,500);
            int r=hot?4:3;
            for (int i=-r;i<=r;i++) {
                int w=r-Math.abs(i);
                c.fill(-w-1,i+r,w+2,i+r+1,0xff241523);
                c.fill(-w,i+r,w+1,i+r+1,hot?0xffffcc61:0xfff1efe0);
            }
            c.fill(0,2*r+1,1,2*r+4,0xfff7ab56);
            c.getMatrices().pop();
        }
    }
}
