package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import io.github.hiroaaaa.ballsports.card.Monopoly;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import static io.github.hiroaaaa.ballsports.card.Monopoly.*;

final class EstateScreen extends Screen {
    private final CardTableBlockEntity table;
    private final Monopoly g;
    private int index;
    private static Text text(String key,Object... args) { return Text.translatable("mono.ballsports."+key,args); }
    EstateScreen(CardTableBlockEntity t,int hover) {
        super(text("manage"));
        table=t;
        g=t.mono;
        index=hover<0?g.pos[g.turn]:hover;
        if (g.owner[index]!=g.turn) cycle(1);
    }
    private void cycle(int step) {
        for (int j=0;j<32;j++) {
            index=(index+step)&31;
            if (g.owner[index]==g.turn) break;
        }
    }
    private void button(int x,int y,int w,Text label,int code,boolean enabled) {
        addDrawableChild(ButtonWidget.builder(label,b->{
            if (code<0) { cycle(code==-1?-1:1); clearAndInit(); }
            else { AirClient.send(table,code); close(); }
        }).dimensions(x,y,w,17).build()).active=enabled;
    }
    @Override protected void init() {
        int y=height-22,i=g.pos[g.turn];
        if (g.phase==BUY) {
            button(5,y,100,text("buy",g.price(i)),CLAIM,g.cash[g.turn]>=g.price(i));
            button(107,y,60,text("skip"),SKIP,true);
        } else if (g.phase==ROLL) {
            button(5,y,65,text("roll"),THROW,true);
            if (g.jail[g.turn]>0) {
                button(72,y,64,text("pay"),PAY,g.cash[g.turn]>=50);
                button(138,y,80,text("pass"),PASS,g.passes[g.turn]>0);
            }
        }
        if (g.owner[index]!=g.turn) return;
        button(5,20,22,Text.literal("<"),-1,true);
        button(116,20,22,Text.literal(">"),-2,true);
        int[] ops={BUILD,SELL,LOAN,REDEEM};
        for (int j=0;j<4;j++) {
            int op=ops[j],value=j==0?g.cost(index):j==1?g.cost(index)/2:j==2?g.price(index)/2:g.price(index)*55/100;
            button(5,39+18*j,133,text("act"+j,value),op+index,g.legal(op+index) && (g.phase!=DEBT || j==1 || j==2));
        }
    }
    @Override public void tick() {
        if (AirClient.seated(client)!=table || table.mono!=g || !g.active() || g.duration()!=0) close();
    }
    @Override public boolean shouldPause() { return false; }
    @Override public void renderBackground(DrawContext c,int x,int y,float delta) {}
    @Override public void render(DrawContext c,int x,int y,float delta) {
        super.render(c,x,y,delta);
        if (g.owner[index]==g.turn) c.drawCenteredTextWithShadow(textRenderer,text("tile"+index),71,24,0xffdfa0);
        c.drawTextWithShadow(textRenderer,status(g),5,height-36,0xffffff);
    }
    private static Text status(Monopoly g) {
        return text("phase"+g.phase,g.turn+1,g.cash[g.turn],g.owed,text("tile"+g.pos[g.turn]),g.d1,g.d2);
    }
    static void hud(MinecraftClient mc,DrawContext c,CardTableBlockEntity t,int x) {
        Monopoly g=t.mono;
        c.drawCenteredTextWithShadow(mc.textRenderer,g.mask==0?Text.translatable("air.ballsports.idle"):status(g),x,9,0xffedc0);
        int i=AirClient.property(t);
        if (i>=0 && GROUP[i]>=0) c.drawCenteredTextWithShadow(mc.textRenderer,
                text("info",text("tile"+i),g.owner[i]<0?"–":"#"+(g.owner[i]+1),g.houses[i],
                        g.rent(i,g.d1+g.d2),text(g.loan[i]==0?"clear":"pledged"),g.price(i)),x,24,0xffffff);
        if (g.phase==DRAW) c.drawCenteredTextWithShadow(mc.textRenderer,text("card"+g.card),x,41,0xffde84);
        long elapsed=mc.world.getTime()-g.changed;
        if (g.mask!=0 && elapsed>=0 && elapsed<22 && g.amount!=0)
            c.drawCenteredTextWithShadow(mc.textRenderer,Text.literal("#"+(g.turn+1)+" "+(g.amount>0?"+":"")+g.amount+
                    (g.recipient<0?"":"   #"+(g.recipient+1)+" +"+(-g.amount))),x,56,0xffde84);
    }
}
