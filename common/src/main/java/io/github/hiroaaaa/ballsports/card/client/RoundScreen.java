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
    private View v;
    private int seat=-1,version=-1,amount,offset;
    private boolean sorted;
    private Action popup;
    private long animation,notice;
    private static final int GOLD=0xffd887, WHITE=0xfff6e7;

    public static void register() {
        CardScreen.registerRoster();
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
            if (code>=32) { b.writeInt(value); b.writeIntArray(cards); }
        });
    }
    private void button(Text text,Runnable press) {
        buttons.add(ButtonWidget.builder(text,b -> press.run()).dimensions(0,0,50,17).build());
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
            for (Action a:Action.values()) if (v.allows(a)) button(label(a),()->choose(a));
            if (v.allows(BET) || v.allows(RAISE) || v.allows(BID)) {
                int step=table.rules.game()==BLACKJACK?2:1;
                button(Text.literal("− "+amount),()->{amount=Math.max(v.min,amount-step);clearAndInit();});
                button(Text.literal("+ "+step),()->{amount=Math.min(v.max,amount+step);clearAndInit();});
                button(Text.literal("×2"),()->{amount=Math.min(v.max,amount*2);clearAndInit();});
                button(Text.literal("↑ "+v.max),()->{amount=v.max;clearAndInit();});
            }
            if (table.rules.game()==DOU_DIZHU || table.rules.game()==UNO) {
                button(label("sort"),()->{sorted=!sorted;clearAndInit();});
                if (v.allows(PLAY) && table.rules.game()==DOU_DIZHU) button(label("suggest"),()->{
                    picked.clear();
                    if (v.hint.length==0) notice=System.nanoTime()+1300000000L;
                    for (int i:v.hint) picked.set(i);
                });
            }
        }
        button(label("leave"),()->{send(24,0);close();});
    }

    @Override protected void init() {
        View incoming=table.hand();
        if (version!=table.revision() || incoming!=v) {
            if (incoming!=null && (v==null || !Arrays.equals(v.board,incoming.board))) animation=System.nanoTime();
            version=table.revision();
            v=incoming;
            seat=table.seat(client.player.getUuid());
            picked.clear();
            popup=null;
            offset=0;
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
        buttons.clear();
        controls();
        int cols=Math.min(5,Math.max(1,buttons.size())),w=Math.min(78,(width-8)/cols);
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
        else if (version!=table.revision() || table.hand()!=v) clearAndInit();
    }
    @Override public boolean shouldPause() { return false; }
    @Override public boolean keyPressed(int key,int scan,int mods) {
        boolean command=client.options.commandKey.matchesKey(key,scan);
        if (command || client.options.chatKey.matchesKey(key,scan)) {
            client.setScreen(new ChatScreen(command?"/":""));
            return true;
        }
        return super.keyPressed(key,scan,mods);
    }
    @Override public void renderBackground(DrawContext c,int x,int y,float delta) {}
    private int size() { return Math.min(52,Math.max(26,(height-170)*2/3)); }
    private int capacity() { return Math.max(1,(width-size()-14)/7+1); }
    private int count() { return Math.min(capacity(),order.size()); }
    private int spacing() { return Math.min(size()+2,(width-size()-14)/Math.max(1,count()-1)); }
    private int x(int i) { return (width-size()-(count()-1)*spacing())/2+i*spacing(); }
    private int y(int i) {
        double f=(2.0*i-count()+1)/Math.max(1,count()-1);
        return height-51-size()*3/2+(int)(7*f*f)-(picked.get(order.get(offset+i))?9:0);
    }
    private int hover(double mx,double my) {
        for (int i=count()-1;i>=0;i--) if (mx>=x(i) && mx<x(i)+size() && my>=y(i)-3 && my<y(i)+size()*3/2) return i;
        return -1;
    }
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical) {
        offset=Math.max(0,Math.min(order.size()-count(),offset-(int)Math.signum(vertical)*3));
        return true;
    }
    @Override public boolean mouseClicked(double mx,double my,int button) {
        int h=hover(mx,my);
        if (button==0 && popup==null && h>=0 && v.allows(PLAY)) {
            int i=order.get(h+offset);
            boolean was=picked.get(i);
            if (table.rules.game()==UNO) picked.clear();
            picked.set(i,!was);
            return true;
        }
        return super.mouseClicked(mx,my,button);
    }
    private void face(DrawContext c,int id,int x,int y,int w) {
        c.drawTexture(BallSportsMod.id("textures/card/"+CardFaces.path(table.rules.game(),id)+".png"),
                x,y,w,w*3/2,0,0,96,144,96,144);
    }
    private void line(DrawContext c,String text,int x,int y,int w,int color) {
        c.drawTextWithShadow(textRenderer,textRenderer.trimToWidth(text,w),x,y,color);
    }
    @Override public void render(DrawContext c,int mx,int my,float delta) {
        boolean result=v!=null && v.phase==CardRound.Phase.RESULT;
        c.fill(0,0,width,92,0xdc10252a);
        c.fill(0,height-42,width,height,0xdf10252a);
        String state=label(v==null?"lobby":v.phase).getString();
        if (v!=null && v.turn>=0) state+="  #"+(v.turn+1)+"   "+label("stake_now",v.price).getString();
        if (v!=null && v.points>=0) state+="   "+label("points",v.points/2.0).getString();
        line(c,label(table.rules.game()).getString()+" · "+state,6,5,width-35,GOLD);
        if (v!=null && v.color>=0 && v.color<4) c.fill(width-27,4,width-6,14,0xff000000|CardFaces.TINT[v.color]);
        long ticks=Math.max(0,table.deadline()-client.world.getTime());
        c.fill(0,17,(int)(width*Math.min(600,ticks)/600),19,ticks<100?0xffee7559:0xff68debe);
        for (int i=0;i<table.rules.seats();i++) {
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
        line(c,tip.getString(),6,72,width-12,WHITE);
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
            line(c,detail,6,82,width-12,GOLD);
        } else if (!table.playing()) {
            Text help=table.rules.wagering()?label("escrow",table.stakeName(),table.rules.multiplier(),
                    CardRound.liability(table.rules,Math.max(0,seat))*table.rules.multiplier()):label("free");
            line(c,help.getString(),6,82,width-12,GOLD);
        }
        if (v!=null) {
            int[] row=v.board.length==0?v.bottom:v.board;
            int w=Math.min(30,Math.max(10,(height-160-size()*3/2)*2/3));
            int step=Math.min(w+2,(width-w-12)/Math.max(1,row.length-1));
            int slide=(int)(18*Math.max(0,1-(System.nanoTime()-animation)/200000000.0));
            if (!result || height>=270) for (int i=0;i<row.length;i++) face(c,row[i],(width-w-step*(row.length-1))/2+i*step,(result?111:94)+slide,w);
            int h=hover(mx,my);
            for (int i=0;i<count();i++) {
                int id=order.get(i+offset),y=y(i)-(i==h?3:0);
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
            if (h>=0 && spacing()<size()) face(c,v.hands[seat][order.get(h+offset)],x(h),y(h)-3,size());
        }
        super.render(c,mx,my,delta);
    }
}
