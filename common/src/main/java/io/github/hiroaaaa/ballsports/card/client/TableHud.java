package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.aeroplane.AirGame;
import io.github.hiroaaaa.ballsports.card.*;
import io.github.hiroaaaa.ballsports.card.BoardHud.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;
import static io.github.hiroaaaa.ballsports.card.BoardIcon.*;
import static io.github.hiroaaaa.ballsports.card.StarlightParty.*;
import static io.github.hiroaaaa.ballsports.card.client.PartyClient.msg;

final class TableHud {
    private static final int GOLD=0xffd262,WHITE=0xf5faff,MINT=0x83edcb;
    private static final int[] GROUP_COLOR={0x995e42,0x82dbff,0xeb6aba,0xff9233,0xe53943,0xf4dc39,0x49c882,0x586bea};
    private final MinecraftClient mc;
    private final DrawContext c;
    private final CardTableBlockEntity t;
    private final AirGame air;
    private final Monopoly m;
    private final StarlightParty p;
    private final Layout layout;
    private final int turn,mask,me;
    private final double now;
    private static int hovered=-1;
    private static long entered;
    static void reset() { hovered=-1; entered=0; }
    private int alpha=255;

    TableHud(MinecraftClient mc,DrawContext c,CardTableBlockEntity t) {
        this.mc=mc; this.c=c; this.t=t;
        air=t.air; m=t.mono; p=t.party;
        turn=p!=null?p.turn:m!=null?m.turn:air.turn;
        mask=p!=null?p.mask:m!=null?m.mask:air.mask;
        me=t.seat(mc.player.getUuid());
        layout=new Layout(mc.getWindow().getScaledWidth(),mc.getWindow().getScaledHeight());
        now=t.pause.time(mc.world.getTime())+(t.pause.paused()?0:mc.getRenderTickCounter().getTickDelta(false));
    }
    static void icon(DrawContext c,BoardIcon id,int x,int y) {
        c.drawTexture(BallSportsMod.id(id.path()),x,y,16,16,0,0,16,16,16,16);
    }
    private static String tr(String key,Object... args) { return Text.translatable("board.ballsports."+key,args).getString(); }
    private static String estateText(String key,Object... args) { return Text.translatable("mono.ballsports."+key,args).getString(); }
    private String name(int i) {
        if (t.virtualAiSeat(i)) return Text.translatable("ballsports.virtual_ai.name",i+1).getString();
        if (t.maidSeat(i)) return t.maidName(i);
        PlayerEntity player=t.occupant(i)==null?null:mc.world.getPlayerByUuid(t.occupant(i));
        return player==null?Text.translatable("ballsports.virtual_ai.name",i+1).getString():player.getName().getString();
    }
    private void panel(Rect r,int edge) {
        c.fill(r.x,r.y,r.x+r.w,r.y+r.h,0xc0000000|edge);
        c.fill(r.x+1,r.y+1,r.x+r.w-1,r.y+r.h-1,0xf1111d30);
    }
    private void line(String s,int x,int y,int w,int color) {
        float k=Math.min(1,w/(float)Math.max(1,mc.textRenderer.getWidth(s)));
        c.getMatrices().push();
        c.getMatrices().translate(x,y,0);
        c.getMatrices().scale(k,k,1);
        c.drawTextWithShadow(mc.textRenderer,s,0,0,(alpha<<24)|color);
        c.getMatrices().pop();
    }
    private void badge(BoardIcon id,String s,int x,int y,int w,int color) {
        icon(c,id,x,y);
        line(s,x+18,y+4,w-18,color);
    }
    private void big(int n,int x,int y) {
        c.getMatrices().push();
        c.getMatrices().translate(x,y,0);
        c.getMatrices().scale(1.35f,1.35f,1);
        line(""+n,0,0,48,GOLD);
        c.getMatrices().pop();
    }
    private String compactHint = "";

    void draw(int hover) {
        compactHint = "";
        c.getMatrices().push();
        c.getMatrices().scale(layout.scale,layout.scale,1);
        if (mask==0) {
            line(p!=null?msg("idle"):Text.translatable("air.ballsports.idle").getString(),layout.top.x,10,320,GOLD);
            if (me >= 0) {
                compactHint = io.github.hiroaaaa.ballsports.core.client.TableKeyHintBar.menuHintSegment()
                        + " · " + io.github.hiroaaaa.ballsports.core.client.TableKeyHintBar.viewHintSegment();
            }
        } else {
            for (int i=0;i<4;i++) if ((mask>>i&1)!=0 || m!=null && t.occupant(i)!=null) seat(i);
            header();
            if (hover!=hovered) { hovered=hover; entered=System.nanoTime(); }
            if (hover>=0 && !mini()) detail(hover);
            events();
        }
        c.getMatrices().pop();
        if (!compactHint.isEmpty() && !CardSpectatorClient.isSpectating(t.getPos())) {
            int sw = mc.getWindow().getScaledWidth();
            int sh = mc.getWindow().getScaledHeight();
            boolean hl = io.github.hiroaaaa.ballsports.core.client.TableTopDownCamera.boardView(mc)
                    || io.github.hiroaaaa.ballsports.core.client.TableTopDownCamera.isZoomed();
            io.github.hiroaaaa.ballsports.core.client.TableKeyHintBar.render(c, mc.textRenderer, sw, sh, compactHint, hl);
        }
    }
    private boolean mini() { return p!=null && p.phase>=INTRO && p.phase<=RETURN; }
    private void seat(int i) {
        Rect r=layout.seats[i];
        boolean active=i==turn && t.playing() && !mini();
        panel(r,active?GOLD:0x6384a2);
        int x=r.x+4,y=r.y+2;
        int color=air!=null?air.color(i):i;
        boolean hasAi=t.aiSeat(i);
        boolean mOut=m!=null && ((mask>>i&1)==0 || m.phase==Monopoly.OUT && i==turn);
        boolean mJail=m!=null && !mOut && m.jail[i]>0;
        boolean hasRightIcon=p!=null || mOut || mJail;
        String rawName=(active?"▶ ":"")+(i+1)+" "+name(i);
        int nameW=BoardHud.seatNameTextWidth(hasAi,hasRightIcon);
        String shownName=BoardHud.truncate(rawName,nameW,mc.textRenderer::getWidth);
        icon(c,air!=null?plane(color):token(i),x,y);
        c.drawTextWithShadow(mc.textRenderer,shownName,x+BoardHud.TEXT_OFFSET,y+4,(alpha<<24)|(active?GOLD:WHITE));
        if (hasAi) badge(AI,""+(1+t.rules.maidTier())+(active?"...".substring(0,(int)(now/5%4)):""),
                x+(hasRightIcon?BoardHud.AI_BADGE_WITH_RIGHT_X:BoardHud.AI_BADGE_NO_RIGHT_X),y,BoardHud.AI_BADGE_WIDTH,MINT);
        if (p!=null) {
            line("#"+(p.rank(i)+1),x+BoardHud.RIGHT_ICON_OFFSET,y+4,15,GOLD);
            icon(c,BoardIcon.STAR,x,y+18);
            big(p.stars[i],x+19,y+20);
            badge(COIN,""+p.coins[i],x+67,y+18,70,WHITE);
            for (int j=0;j<3;j++) {
                int id=p.bag[3*i+j],left=x+j*22;
                c.fill(left,y+36,left+18,y+54,0xff060e1b);
                if (id!=0) icon(c,item(id),left+1,y+37);
            }
            if (p.shield[i]>0) icon(c,BoardIcon.SHIELD,x+73,y+37);
            if (p.phase==WON && p.bonus[i]!=0) line(msg("bonus"+p.bonus[i]),x+92,y+40,48,GOLD);
        } else if (m!=null) {
            int lots=0,houses=0,hotels=0;
            for (int j=0;j<32;j++) if (m.owner[j]==i) {
                lots++;
                if (m.houses[j]==5) hotels++; else houses+=m.houses[j];
            }
            if (mOut) icon(c,BANKRUPT,x+BoardHud.RIGHT_ICON_OFFSET,y);
            else if (mJail) icon(c,JAIL,x+BoardHud.RIGHT_ICON_OFFSET,y);
            icon(c,COIN,x,y+18);
            big(m.cash[i],x+18,y+20);
            badge(HOUSE,""+houses,x+80,y+18,32,MINT);
            badge(HOTEL,""+hotels,x+112,y+18,29,WHITE);
            line(tr("assets",lots,m.assets(i)),x,y+40,102,WHITE);
            badge(PASS,""+m.passes[i],x+105,y+36,35,MINT);
        } else {
            int count=0;
            for (int j=0;j<4;j++) {
                boolean done=air.planes[4*color+j]==56;
                if (done) count++;
                line("●",x+43+j*11,y+24,10,done?GOLD:0x516982);
            }
            badge(FINISH,count+"/4",x,y+20,42,WHITE);
            if (i==turn && air.sixes>0) badge(FLAME,"6 ×"+air.sixes,x+91,y+20,49,GOLD);
        }
    }
    private void header() {
        Rect r=layout.top;
        int x=r.x+5,y=r.y+3;
        boolean sprint=p!=null && p.limit-p.round<3 || m!=null && m.rentMultiplier()>1;
        panel(r,sprint?0xff6537:GOLD);
        String keys = io.github.hiroaaaa.ballsports.core.client.TableKeyHintBar.menuHintSegment()
                + " · " + (io.github.hiroaaaa.ballsports.core.client.TableTopDownCamera.boardView(mc)
                ? tr("keys")
                : (io.github.hiroaaaa.ballsports.core.client.TableKeyHintBar.viewHintSegment()
                        + " · " + io.github.hiroaaaa.ballsports.core.client.TableKeyHintBar.zoomHintSegment()));
        if (mini()) {
            PartyArena a=p.arena;
            int seconds=p.phase==INTRO?Math.max(0,(129-p.age)/20):(a.duration()-a.time+19)/20;
            badge(GAMEPAD,msg("game"+a.game),x,y,127,GOLD);
            int live=0;
            for (int i=0;i<4;i++) if (p.has(i) && a.out[i]==0) live++;
            badge(HOURGLASS,seconds+"s · "+live+"/"+Integer.bitCount(mask),x+131,y,77,WHITE);
            c.fill(x+210,y+6,x+308,y+10,0xff36405a);
            c.fill(x+210,y+6,x+210+98*Math.max(0,a.duration()-a.time)/a.duration(),y+10,0xff66edbe);
            for (int i=0;i<4;i++) if (p.has(i)) {
                boolean ffa=a.ffa(),bossGame=PartyArena.isBoss(a.game);
                String team=ffa?"":msg((bossGame?"role":"team")+a.team[i]);
                String extraTag=a.game==PartyArena.HAMMER && i!=a.boss && a.out[i]==0?"♥"+a.hp[i]+" ":
                        (a.game==PartyArena.RELAY && a.carry[i]>0 || a.game==PartyArena.CROWN && a.beamTarget==i)?"★":"";
                String score=p.phase==PRIZE?"#"+(1+a.place(i))+" +"+a.reward[i]:(a.out[i]!=0?"× ":extraTag)+a.score[i];
                badge(ffa?token(i):a.team[i]==0?RED:BLUE,"#"+(i+1)+" "+team+" "+score,x+78*i,y+19,76,PartyRenderer.COLORS[i]);
            }
            if (p.phase==INTRO) introBanner(a);
            int scheme=me>=0?a.controlScheme(me):0;
            String moveKey=msg("move"+scheme);
            String actKey=msg("act"+a.game+(a.game==PartyArena.BOSS && me==a.boss?"b":a.game==PartyArena.HAMMER && me==a.boss?"b":""));
            String coolText=me>=0?(a.cool[me]>0?msg("cool_short",a.cool[me]):msg("ready")):"";
            keys=me>=0?msg("keys_bar",moveKey,actKey,coolText):msg("hint"+a.game);
        } else {
            String game=Text.translatable("guide.ballsports."+(p!=null?"party":m!=null?"mono":"air")+".title").getString();
            int round=p!=null?p.round:m!=null?m.round:air.round,limit=p!=null?p.limit:m!=null?m.limit:0;
            if (p!=null) {
                badge(BoardIcon.STAR,game,x,y,104,GOLD);
                line(tr("round",round+(limit>0?"/"+limit:""))+" · "+name(turn),x+108,y+4,134,sprint?0xff9350:WHITE);
                badge(BoardIcon.STAR,tr("star_cost",p.currentStarCost()),x+246,y,64,GOLD);
            } else {
                badge(m!=null?HOUSE:plane(air.color(turn)),game,x,y,130,GOLD);
                String roundLabel=tr("round",round+(limit>0?"/"+limit:""));
                if (m!=null && m.rentMultiplier()>1) roundLabel+=" · "+estateText("mult",m.rentMultiplier());
                else roundLabel+=" · "+name(turn);
                line(roundLabel,x+134,y+4,174,sprint?0xff9350:WHITE);
            }
            String state;
            if (p!=null) {
                switch (p.phase) {
                    case DICE: state=tr("dice",p.d1+(p.d2>0?"+"+p.d2:"")); break;
                    case WALK: state=tr("move",p.d1+(p.d2>0?"+"+p.d2:""),p.steps); break;
                    case LAND: state=p.event>0?msg("luck"+p.event):effect(TILES.charAt(p.pos[turn])); break;
                    case BUY: state=msg("phase4",p.currentStarCost()); break;
                    case StarlightParty.STAR: state=tr("star"); break;
                    case WON: state=msg("won"); break;
                    default: state=msg("phase"+p.phase);
                }
                if (me==turn && p.phase==ROLL && p.used==0 && p.bag[turn*3]!=0) keys+="  "+tr("items");
                if (me==turn && (p.phase==SHOP || p.phase==REPLACE || p.phase==ROLL && p.used==0 && p.bag[turn*3]!=0 && AirClient.showItems)) items();
            } else if (m!=null) {
                state=EstateScreen.status(m).getString()+(m.phase==Monopoly.DRAW?" "+estateText("card"+m.card):"");
                if (me==turn && m.duration()==0 && m.active()) keys+="  "+tr("manage");
            } else {
                String key=air.phase==AirGame.WON?"won":air.phase==AirGame.PASS?
                        (air.sixes==3 && (air.options&AirGame.PENALTY)!=0?"penalty":"pass"):
                        air.phase==AirGame.DICE?"rolling":air.phase==AirGame.FLIGHT?"moving":
                        me!=turn?"other":air.phase==AirGame.ROLL?"roll":"pick";
                state=Text.translatable("air.ballsports."+key,Text.translatable("air.ballsports.color"+air.color(turn)),air.die).getString();
            }
            if (me>=0 && me==turn && t.playing() && (p!=null?p.phase:m!=null?m.phase:air.phase)==ROLL) keys+="  "+tr("roll");
            if (p!=null && (p.phase==BUY || p.phase==EXACT || p.phase==STEAL))
                badge(p.phase==BUY?BoardIcon.STAR:p.phase==EXACT?PRECISION:BoardIcon.FLUTE,state,x,y+18,308,WHITE);
            else line(state,x,y+23,308,WHITE);
        }
        Rect k=layout.keys;
        if (mini() && me>=0) {
            int barW=48,gap=6;
            int textW=Math.min(k.w-barW-gap-8,mc.textRenderer.getWidth(keys));
            int startX=k.x+(k.w-(textW+gap+barW))/2;
            line(keys,startX,k.y+5,k.w-barW-gap-8,WHITE);
            int bx=startX+textW+gap,by=k.y+7;
            int maxC=Math.max(1,p.arena.maxCooldown(me)),cur=Math.max(0,p.arena.cool[me]);
            int fill=(barW-2)*(maxC-Math.min(maxC,cur))/maxC;
            c.fill(bx,by,bx+barW,by+6,0xd0182438);
            c.fill(bx+1,by+1,bx+barW-1,by+5,0xff0a101d);
            c.fill(bx+1,by+1,bx+1+fill,by+5,cur==0?0xff53e8ab:0xff66c8ff);
        } else {
            compactHint = keys;
        }
    }
    private void introBanner(PartyArena a) {
        Rect b=layout.board;
        int bw=Math.min(312,b.w-8),bh=a.ffa()?46:60;
        int bx=b.x+(b.w-bw)/2,by=b.y+6;
        c.fill(bx,by,bx+bw,by+bh,0xe6101b2e);
        c.fill(bx,by,bx+bw,by+2,GOLD);
        c.fill(bx,by+bh-2,bx+bw,by+bh,GOLD);
        String mode=msg(a.ffa()?"mode_ffa":PartyArena.isBoss(a.game)?"mode_boss":"mode_team");
        String title=msg("game"+a.game)+" · "+mode;
        int tw=Math.min(bw-12,mc.textRenderer.getWidth(title));
        line(title,bx+(bw-tw)/2,by+7,bw-12,GOLD);
        int textY=by+21;
        if (!a.ffa()) {
            String lineInfo;
            int col=WHITE;
            if (me>=0 && p.has(me)) {
                if (PartyArena.isBoss(a.game)) {
                    lineInfo=msg("your_role",msg("role"+a.team[me]));
                    col=a.team[me]==0?GOLD:0x65bcff;
                } else {
                    int mate=-1;
                    for (int j=0;j<4;j++) if (j!=me && p.has(j) && a.team[j]==a.team[me]) mate=j;
                    String mateStr=mate>=0?" #"+(mate+1):"";
                    lineInfo=msg("your_team",msg("team"+a.team[me]),mateStr);
                    col=PartyRenderer.COLORS[a.team[me]];
                }
            } else {
                lineInfo=msg(PartyArena.isBoss(a.game)?"mode_boss":"mode_team");
            }
            int iw=Math.min(bw-12,mc.textRenderer.getWidth(lineInfo));
            line(lineInfo,bx+(bw-iw)/2,textY,bw-12,col);
            textY+=14;
        }
        String hint=msg("hint"+a.game);
        int hw=Math.min(bw-12,mc.textRenderer.getWidth(hint));
        line(hint,bx+(bw-hw)/2,textY,bw-12,WHITE);
    }
    private void items() {
        Rect r=layout.actions;
        boolean shop=p.phase==SHOP;
        panel(r,GOLD);
        int x=r.x+5,y=r.y+4;
        line(p.phase==ROLL?tr("slots"):msg("phase"+p.phase),x,y+3,138,GOLD);
        for (int i=0;i<(shop?5:3);i++) {
            int id=shop?i+1:p.bag[turn*3+i];
            if (id>0) badge(item(id),"["+(i+1)+"] "+msg("item"+id)+(shop?" $"+PRICE[id]:""),x,y+19+i*20,138,
                    shop && PRICE[id]>p.coins[turn]?0xff8181:WHITE);
        }
        if (p.phase==REPLACE && p.pending>0) badge(item(p.pending),tr("new",msg("item"+p.pending)),x,y+86,138,MINT);
    }
    private String effect(char type) {
        return type=='B' || type=='R'?(type=='B'?"+":"-")+(p.limit-p.round<3?6:3):tr("tile"+type);
    }
    private void detail(int i) {
        Rect r=layout.hover;
        c.getMatrices().push();
        c.getMatrices().translate(-4*(1-BoardMotion.ease((System.nanoTime()-entered)/150000000.)),0,0);
        panel(r,0x7292aa);
        int x=r.x+4,y=r.y+4;
        if (m!=null) {
            int group=Monopoly.GROUP[i],owner=m.owner[i];
            if (group>=0 && group<8) c.fill(r.x,r.y,r.x+r.w,r.y+3,0xff000000|GROUP_COLOR[group]);
            badge(estate(i),estateText("tile"+i)+(group>=0?" $"+m.price(i):""),x,y,140,GOLD);
            if (group>=0) {
                int n=0,total=0;
                for (int j=0;j<32;j++) if (Monopoly.GROUP[j]==group) {
                    int seat=m.owner[j];
                    if (owner>=0 && owner==seat) n++;
                    line(seat<0?"○":"●"+(seat+1),x+65+total*13,y+22,12,seat<0?WHITE:PartyRenderer.COLORS[seat]);
                    total++;
                }
                badge(owner<0?COIN:token(owner),owner<0?"—":name(owner),x,y+18,63,WHITE);
                line(n+"/"+total,x+118,y+22,22,MINT);
                int mult=m.rentMultiplier(),v=m.price(i)/10*mult;
                if (group<8) {
                    line(tr("rent",v,v*2,v*Monopoly.HOUSE_RENT_MULT[5]),x,y+39,140,WHITE);
                    line(tr("houses",v*Monopoly.HOUSE_RENT_MULT[1],v*Monopoly.HOUSE_RENT_MULT[2],
                            v*Monopoly.HOUSE_RENT_MULT[3],v*Monopoly.HOUSE_RENT_MULT[4]),x,y+52,140,MINT);
                } else line(group==8?"1–4 · $"+(25*mult)+"/"+(50*mult)+"/"+(100*mult)+"/"+(200*mult):tr("utility")+(mult>1?" ×"+mult:""),x,y+42,140,WHITE);
                badge(m.loan[i]!=0?LOCK:m.houses[i]==5?HOTEL:HOUSE,estateText(m.loan[i]!=0?"pledged":"clear")+" · "+m.houses[i],x,y+65,140,GOLD);
            } else line(group==-1?tr("corner"+i):tr("special"+(-group)),x,y+26,140,WHITE);
        } else if (p!=null) {
            char type=TILES.charAt(i);
            badge(i==p.star?BoardIcon.STAR:type=='L'?FATE:type=='S'?GAMEPAD:type=='D'?BoardIcon.FLUTE:type=='C'?CHANCE:COIN,
                    type=='B' || type=='R'?tr("tile"+type):msg("tile"+type),x,y,140,GOLD);
            line(effect(type),x,y+24,140,WHITE);
            if (i==p.star) badge(BoardIcon.STAR,tr("star_tile_price",p.currentStarCost()),x,y+47,140,GOLD);
            else badge(BoardIcon.STAR,tr("distance",distance(i,p.star)),x,y+47,140,MINT);
        } else {
            badge(plane(i/4),Text.translatable("air.ballsports.color"+(i/4)).getString()+" · "+air.planes[i]+"/56",x,y,140,GOLD);
            AirGame.Route route=air.phase==AirGame.PICK && air.color(turn)==i/4?air.route(i,air.die):null;
            if (route!=null) {
                badge(FINISH,tr("target",route.end,Integer.bitCount(route.hits)),x,y+22,140,WHITE);
                line((route.fly?tr("fly")+" ":"")+tr("jumps",Math.max(0,route.count-air.die-(route.fly?1:0))),x,y+47,140,MINT);
            }
        }
        c.getMatrices().pop();
    }
    private BoardIcon symbol(Entry e) {
        switch (e.event) {
            case RENT: case SELL: return COIN;
            case BUILD: return m!=null && m.houses[e.value]==5?HOTEL:HOUSE;
            case CLAIM: return estate(e.value);
            case LOAN: return LOCK;
            case REDEEM: return PASS;
            case ITEM: return item(e.value);
            case HIT: case FLY: case HOP: return FINISH;
            case STEAL: return BoardIcon.FLUTE;
            case STAR: return BoardIcon.STAR;
            case SPRINT: return FLAME;
            case JAIL: case TRIPLE: return JAIL;
            case DRAW: return e.value<6?CHANCE:FATE;
            case OUT: return BANKRUPT;
            default: return CHAMPION;
        }
    }
    private void events() {
        int y=layout.feed.y;
        Entry notice=null;
        for (Entry e:t.feed.entries) {
            alpha=(int)(255*e.opacity(now));
            if (alpha<5) continue;
            if (e.event.major() && now-e.time<30) notice=e;
            String value=""+e.value;
            switch (e.event) {
                case BUILD: case SELL: case CLAIM: case LOAN: case REDEEM: value=estateText("tile"+e.value); break;
                case ITEM: value=msg("item"+e.value); break;
                case DRAW: value=estateText("card"+e.value); break;
                case STAR: value=""+(e.value>0?e.value:p!=null?p.currentStarCost():StarlightParty.BASE_STAR_COST); break;
                default: break;
            }
            int x=layout.feed.x;
            c.fill(x,y,x+148,y+19,(alpha*3/4<<24)|0x0b172b);
            com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1,1,1,alpha/255f);
            icon(c,symbol(e),x+2,y+1);
            com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1,1,1,1);
            String entryText=m!=null && e.event==Event.SPRINT?estateText("inflation",e.value):name(e.seat)+" · "+tr(e.event.name(),value);
            line(entryText,x+22,y+5,122,WHITE);
            y+=21;
        }
        alpha=255;
        if (notice!=null) {
            Rect r=layout.notice;
            double age=now-notice.time;
            int inset=(int)(30*(1-BoardMotion.ease(Math.min(age,30-age)/6)));
            c.fill(r.x+inset,r.y,r.x+r.w-inset,r.y+r.h,0xef392239);
            c.fill(r.x+inset,r.y+18,r.x+r.w-inset,r.y+20,0xffffca60);
            String noticeText=m!=null && notice.event==Event.SPRINT?estateText("inflation",notice.value):
                    name(notice.seat)+" · "+tr(notice.event.name(),notice.event==Event.DRAW?
                    estateText("card"+notice.value):notice.event==Event.STAR?
                    ""+(notice.value>0?notice.value:p!=null?p.currentStarCost():StarlightParty.BASE_STAR_COST):"");
            badge(symbol(notice),noticeText,r.x+34,r.y+1,185,GOLD);
        }
    }
}
