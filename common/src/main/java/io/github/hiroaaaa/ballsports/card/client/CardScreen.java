package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.card.CardLayout;
import io.github.hiroaaaa.ballsports.card.CardRules;
import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import java.util.Locale;
import java.util.ArrayList;
import java.util.List;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.BlockPos;
import java.util.UUID;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;

public final class CardScreen extends Screen {
    private final CardTableBlockEntity table;
    private int x, y, revision;
    private boolean moving, more, panel, confirm;
    private static final java.io.File CONFIG=new java.io.File(MinecraftClient.getInstance().runDirectory,"config/ballsports-card-pointer.txt");
    static double sensitivity=loadSensitivity();

    private static double loadSensitivity() {
        try (java.io.BufferedReader reader=java.nio.file.Files.newBufferedReader(CONFIG.toPath())) {
            return Math.max(50,Math.min(200,Integer.parseInt(reader.readLine())))/100.;
        } catch (java.io.IOException | NumberFormatException ignored) { return 1; }
    }

    @Override public void removed() {
        try {
            java.nio.file.Files.createDirectories(CONFIG.toPath().getParent());
            java.nio.file.Files.write(CONFIG.toPath(),java.util.Collections.singletonList(String.valueOf(Math.round(sensitivity*100))));
        } catch (java.io.IOException failure) {
            io.github.hiroaaaa.ballsports.BallSportsMod.LOGGER.warn("Cannot save card cursor sensitivity",failure);
        }
    }
    private final List<UUID> ids=new ArrayList<>();
    private final List<String> labels=new ArrayList<>();
    private int selected,page;

    static void registerRoster() {
        BallSportsServices.client().registerS2C(CardTableBlockEntity.ROSTER,buf->{
            BlockPos pos=buf.readBlockPos();
            int count=buf.readVarInt();
            List<UUID> ids=new ArrayList<>();
            List<String> names=new ArrayList<>();
            for (int i=0;i<count;i++) {
                ids.add(buf.readUuid());
                String name=buf.readString();
                names.add(MaidPingPongDifficulty.byId(buf.readByte()).label().getString()+" · "+name);
            }
            MinecraftClient mc=MinecraftClient.getInstance();
            mc.execute(()->{
                if (!(mc.currentScreen instanceof CardScreen)) return;
                CardScreen screen=(CardScreen)mc.currentScreen;
                if (!screen.table.getPos().equals(pos)) return;
                screen.ids.clear();
                screen.labels.clear();
                screen.ids.addAll(ids);
                screen.labels.addAll(names);
                screen.selected=screen.page=0;
                screen.clearAndInit();
            });
        });
    }

    private void manage(int action,int seat) {
        BallSportsServices.PLATFORM.sendToServer(CardTableBlockEntity.ACTION,buf->{
            buf.writeBlockPos(table.getPos());
            buf.writeInt(revision);
            buf.writeByte(action);
            if (action==29 || action==30) buf.writeByte(seat);
            if (action==29) buf.writeUuid(ids.get(selected));
        });
    }

    private void control(int left,int top,int width,String text,Runnable run,boolean active) {
        addDrawableChild(ButtonWidget.builder(Text.literal(textRenderer.trimToWidth(text,width-6)),b->run.run())
                .dimensions(x+left,y+top,width,17).build()).active=active;
    }

    private void roster() {
        control(9,26,106,label("scan").getString(),()->manage(28,0),true);
        control(117,26,22,"‹",()->{ page--; clearAndInit(); },page>0);
        control(141,26,22,"›",()->{ page++; clearAndInit(); },(page+1)*8<ids.size());
        for (int i=0;i<8;i++) {
            int entry=page*8+i,seat=i;
            if (entry<ids.size()) control(9,47+i*19,154,(selected==entry?"▶ ":"")+labels.get(entry),
                    ()->{ selected=entry; clearAndInit(); },true);
            if (i>=table.rules.seats()) continue;
            boolean bound=table.maidSeat(i),empty=table.occupant(i)==null;
            String name=bound?MaidPingPongDifficulty.byId(table.tier(i)).label().getString()+" · "+table.maidName(i)
                    :label(empty?"vacant":"human").getString();
            control(169,47+i*19,132,"#"+(i+1)+(bound?" × ":" + ")+name,
                    ()->manage(bound?30:29,seat),bound || empty && !ids.isEmpty());
        }
        control(169,26,132,label("back").getString(),()->{ panel=false; clearAndInit(); },true);
    }

    public CardScreen(CardTableBlockEntity table) {
        super(label("title"));
        this.table = table;
    }

    private static Text label(String key, Object... args) {
        return Text.translatable("card.ballsports." + key, args);
    }

    private void button(int left, int top, int width, Text text, int action, boolean enabled) {
        addDrawableChild(ButtonWidget.builder(text, button -> {
            BallSportsServices.PLATFORM.sendToServer(CardTableBlockEntity.ACTION, buf -> {
                buf.writeBlockPos(table.getPos());
                buf.writeInt(revision);
                buf.writeByte(action);
            });
        }).dimensions(x+left, y+top, width, 18).build()).active = enabled;
    }

    @Override protected void init() {
        x = (width-310)/2;
        y = (height-226)/2;
        if (revision!=table.revision()) confirm=false;
        revision = table.revision();
        moving = table.progress(0)<1;
        if (panel) { roster(); return; }
        boolean edit = !table.locked();
        CardRules rules = table.rules;
        button(9,26,170,label(rules.game().name().toLowerCase(Locale.ROOT)),0,edit && !moving);
        button(187,26,22,Text.literal("−"),1,edit && !moving);
        button(279,26,22,Text.literal("+"),2,edit && !moving);
        int i=0;
        boolean pages=rules.game().options().length>3;
        if (!pages) more=false;
        if (pages) addDrawableChild(ButtonWidget.builder(Text.literal(more?"‹":"›"), b -> {
            more=!more;
            clearAndInit();
        }).dimensions(x+157,y+51,22,58).build());
        for (CardRules.Rule option : rules.game().options()) {
            int value = rules.value(option);
            Text display = option.toggle() ? label(value==1 ? "on" : "off") : Text.literal(Integer.toString(value));
            if (more==(i>=3)) button(9,51+i%3*20,pages?145:170,label(option.name().toLowerCase(Locale.ROOT),display),
                    i<3?3+i:17+i,edit);
            i++;
        }
        button(9,117,112,label("bets",label(rules.wagering() ? "on" : "off")),6,edit);
        button(125,117,54,Text.literal("×"+rules.multiplier()),7,edit);
        for (i=0;i<9;i++) button(9+i*19,154,18,Text.empty(),10+i,edit && !client.player.getInventory().getStack(i).isEmpty());
        boolean mine=false;
        for (i=0;i<rules.seats();i++) mine |= table.ready(i) && client.player.getUuid().equals(table.occupant(i));
        if (table.playing() || table.display()!=null || table.locked() && !mine) {
            control(9,180,170,label(confirm?"confirm_stop":"stop").getString(),()->{
                if (confirm) { manage(19,0); confirm=false; }
                else { confirm=true; clearAndInit(); }
            },true);
        } else button(9,180,170,label(mine ? "cancel" : "deposit"),8,rules.wagering() && !moving);
        addDrawableChild(new net.minecraft.client.gui.widget.SliderWidget(x+9,y+202,170,17,
                label("pointer",Math.round(sensitivity*100)),(sensitivity-.5)/1.5) {
            @Override protected void updateMessage() { setMessage(label("pointer",Math.round(sensitivity*100))); }
            @Override protected void applyValue() { sensitivity=Math.round(50+150*value)/100.; }
        });
        control(187,180,74,label("maid").getString(),()->{ panel=true; clearAndInit(); manage(28,0); },true);
        addDrawableChild(ButtonWidget.builder(Text.translatable("gui.done"), b -> close())
                .dimensions(x+263,y+180,38,18).build());
    }

    @Override public void tick() {
        if (table.isRemoved() || client.player.squaredDistanceTo(table.getPos().getX()+.5,
                table.getPos().getY()+.5,table.getPos().getZ()+.5)>36) close();
        else if (revision!=table.revision() || moving!=(table.progress(0)<1)) clearAndInit();
    }

    @Override public boolean shouldPause() { return false; }
    @Override public void renderBackground(DrawContext c, int mx, int my, float delta) {
        c.fill(x,y,x+310,y+226,0xffdaa952);
        c.fill(x+1,y+1,x+309,y+225,0xff142326);
        c.fill(x+5,y+5,x+305,y+22,0xff205345);
        c.fill(x+185,y+49,x+303,y+175,0xff203638);
    }

    @Override public void render(DrawContext c, int mx, int my, float delta) {
        super.render(c,mx,my,delta);
        c.drawCenteredTextWithShadow(textRenderer,title,x+155,y+10,0xffe1a1);
        if (panel) {
            if (ids.isEmpty()) c.drawTextWithShadow(textRenderer,label("empty_scan"),x+10,y+55,0xffdd97);
            c.drawCenteredTextWithShadow(textRenderer,label("seat_help"),x+155,y+207,0xe7cf99);
            return;
        }
        c.drawCenteredTextWithShadow(textRenderer,label("seats",table.rules.seats()),x+244,y+31,0xffffff);
        c.drawTextWithShadow(textRenderer,textRenderer.trimToWidth(label("stake",table.stakeName()).getString(),168),x+10,y+140,0xffdd97);
        for (int i=0;i<9;i++) {
            c.drawItem(client.player.getInventory().getStack(i),x+10+i*19,y+155);
        }
        for (int i=0;i<table.rules.seats();i++) {
            UUID id=table.occupant(i);
            PlayerEntity p=id==null ? null : client.world.getPlayerByUuid(id);
            Text name = table.maidSeat(i) ? Text.literal(table.maidName(i)) : p==null ? label(id==null ? "vacant" : "paid") : p.getName();
            boolean dealer = i==0 && table.rules.layout()==CardLayout.DEALER;
            Text line = Text.literal((i+1)+"  ").append(dealer ? label("dealer") : Text.empty()).append(name);
            c.drawTextWithShadow(textRenderer,textRenderer.trimToWidth(line.getString(),108),x+190,y+55+i*15,
                    dealer ? 0xffdd97 : id==null ? 0xaac1bc : 0x92edb5);
        }
        c.drawCenteredTextWithShadow(textRenderer,label(table.rules.wagering()?"maid_escrow":"cursor_help"),x+244,y+207,0xe7cf99);
    }
}
