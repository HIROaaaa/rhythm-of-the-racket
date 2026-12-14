package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.card.CardLayout;
import io.github.hiroaaaa.ballsports.card.CardRules;
import io.github.hiroaaaa.ballsports.card.CardSettingsMenu;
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
    private final CardSettingsMenu menu = new CardSettingsMenu();
    private int x, y, revision, pendingSeats, pendingTicks;
    private boolean moving, more, panel, confirm;
    private CardRules.Game pendingGame;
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

    private CardRules.Game displayGame() {
        return pendingGame != null ? pendingGame : table.rules.game();
    }

    private int displaySeats() {
        return pendingSeats > 0 ? pendingSeats : table.rules.seats();
    }

    private boolean canEditStructure() {
        return !table.locked() && !moving;
    }

    private void sendDirect(int action, int value) {
        BallSportsServices.PLATFORM.sendToServer(CardTableBlockEntity.ACTION, buf -> {
            buf.writeBlockPos(table.getPos());
            buf.writeInt(revision);
            buf.writeByte(action);
            buf.writeByte(value);
        });
    }

    private void applyGameChoice(CardRules.Game chosen, int clampedSeats) {
        pendingGame = chosen;
        pendingSeats = clampedSeats;
        pendingTicks = 20;
        more = false;
        if (chosen != table.rules.game()) {
            sendDirect(CardTableBlockEntity.ACTION_SET_GAME, chosen.ordinal());
        }
        clearAndInit();
    }

    private void applySeatChoice(int chosenSeats) {
        pendingGame = displayGame();
        pendingSeats = chosenSeats;
        pendingTicks = 20;
        if (chosenSeats != table.rules.seats()) {
            sendDirect(CardTableBlockEntity.ACTION_SET_SEATS, chosenSeats);
        }
        clearAndInit();
    }

    @Override protected void init() {
        x = (width-310)/2;
        y = (height-226)/2;
        if (revision!=table.revision()) {
            confirm=false;
            pendingGame=null;
            pendingSeats=0;
            pendingTicks=0;
        }
        revision = table.revision();
        moving = table.progress(0)<1;
        if (panel) { menu.close(); roster(); return; }
        boolean edit = !table.locked();
        boolean structureEditable = canEditStructure();
        if (!structureEditable) menu.close();
        CardRules rules = table.rules;
        CardRules.Game activeGame = displayGame();
        int activeSeats = displaySeats();
        CardSettingsMenu.Rect modeRect = CardSettingsMenu.gameButtonRect(x, y);
        String modeLabel = CardSettingsMenu.triggerLabel(
                label(activeGame.name().toLowerCase(Locale.ROOT)).getString(),
                menu.active() == CardSettingsMenu.Kind.GAME);
        addDrawableChild(ButtonWidget.builder(
                Text.literal(textRenderer.trimToWidth(modeLabel, modeRect.w - 6)),
                b -> { menu.toggle(CardSettingsMenu.Kind.GAME, canEditStructure()); clearAndInit(); })
                .dimensions(modeRect.x, modeRect.y, modeRect.w, modeRect.h).build()).active = structureEditable;
        CardSettingsMenu.Rect seatRect = CardSettingsMenu.seatButtonRect(x, y);
        String seatLabel = CardSettingsMenu.triggerLabel(
                label("seats", activeSeats).getString(),
                menu.active() == CardSettingsMenu.Kind.SEATS);
        addDrawableChild(ButtonWidget.builder(
                Text.literal(textRenderer.trimToWidth(seatLabel, seatRect.w - 6)),
                b -> { menu.toggle(CardSettingsMenu.Kind.SEATS, canEditStructure()); clearAndInit(); })
                .dimensions(seatRect.x, seatRect.y, seatRect.w, seatRect.h).build()).active = structureEditable;
        int i=0;
        boolean pages=activeGame.options().length>3;
        if (!pages) more=false;
        if (pages) addDrawableChild(ButtonWidget.builder(Text.literal(more?"‹":"›"), b -> {
            more=!more;
            clearAndInit();
        }).dimensions(x+157,y+51,22,58).build());
        boolean optionsEditable = edit && (pendingGame == null || pendingGame == rules.game());
        for (CardRules.Rule option : activeGame.options()) {
            int value = rules.value(option);
            Text display = option.toggle() ? label(value==1 ? "on" : "off") : Text.literal(Integer.toString(value));
            if (more==(i>=3)) button(9,51+i%3*20,pages?145:170,label(option.name().toLowerCase(Locale.ROOT),display),
                    i<3?3+i:17+i,optionsEditable);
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
        button(187,49,114,label("spectators",label(rules.spectators()?"on":"off")),CardRules.SPECTATORS,edit);
        button(214,5,87,label("sounds",label(rules.sounds()?"on":"off")),CardRules.SOUNDS,true);
        button(187,202,114,label("speed",label("speed_"+rules.speed().name().toLowerCase(Locale.ROOT))),
                CardRules.SPEED,true);
        control(187,180,74,label("maid").getString(),()->{ panel=true; clearAndInit(); manage(28,0); },true);
        addDrawableChild(ButtonWidget.builder(Text.translatable("gui.done"), b -> close())
                .dimensions(x+263,y+180,38,18).build());
    }

    @Override public void tick() {
        if (table.isRemoved() || client.player.squaredDistanceTo(table.getPos().getX()+.5,
                table.getPos().getY()+.5,table.getPos().getZ()+.5)>36) close();
        else {
            if (pendingTicks > 0 && --pendingTicks == 0) {
                pendingGame = null;
                pendingSeats = 0;
                clearAndInit();
                return;
            }
            if (!panel && menu.isOpen() && !canEditStructure()) {
                menu.close();
                clearAndInit();
                return;
            }
            if (revision!=table.revision() || moving!=(table.progress(0)<1)) clearAndInit();
        }
    }

    @Override public boolean mouseClicked(double mx, double my, int button) {
        if (!panel && menu.isOpen()) {
            CardSettingsMenu.Selection sel = menu.handleClick(
                    mx, my, button, x, y, displayGame(), displaySeats(), canEditStructure());
            if (sel.outcome == CardSettingsMenu.Outcome.SELECT_GAME) {
                applyGameChoice(sel.game, sel.seats);
            } else if (sel.outcome == CardSettingsMenu.Outcome.SELECT_SEATS) {
                applySeatChoice(sel.seats);
            } else if (sel.outcome == CardSettingsMenu.Outcome.CONSUMED_CLOSE
                    || sel.outcome == CardSettingsMenu.Outcome.CONSUMED_SWITCH) {
                clearAndInit();
            }
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override public boolean mouseReleased(double mx, double my, int button) {
        if (!panel && menu.isOpen()) return true;
        return super.mouseReleased(mx, my, button);
    }

    @Override public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (!panel && menu.isOpen()) return true;
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        if (!panel && menu.isOpen()) return true;
        return super.mouseScrolled(mx, my, horizontal, vertical);
    }

    @Override public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == 256 && !panel && menu.onEscape()) {
            clearAndInit();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override public boolean shouldPause() { return false; }
    @Override public void renderBackground(DrawContext c, int mx, int my, float delta) {
        c.fill(x,y,x+310,y+226,0xffdaa952);
        c.fill(x+1,y+1,x+309,y+225,0xff142326);
        c.fill(x+5,y+5,x+305,y+22,0xff205345);
        c.fill(x+185,y+49,x+303,y+175,0xff203638);
    }

    private void renderSubmenu(DrawContext c, int mx, int my) {
        CardRules.Game activeGame = displayGame();
        int activeSeats = displaySeats();
        CardSettingsMenu.Rect box = menu.panelRect(x, y, activeGame);
        CardSettingsMenu.Rect closeBox = menu.closeButtonRect(x, y, activeGame);
        c.getMatrices().push();
        c.getMatrices().translate(0, 0, 300);
        c.fill(x + 1, y + 22, x + 309, y + 225, 0x880a1416);
        c.fill(box.x - 1, box.y - 1, box.x + box.w + 1, box.y + box.h + 1, 0xffdaa952);
        c.fill(box.x, box.y, box.x + box.w, box.y + box.h, 0xff122023);
        c.fill(box.x, box.y, box.x + box.w, box.y + CardSettingsMenu.HEADER_HEIGHT, 0xff205345);
        c.fill(box.x, box.y + CardSettingsMenu.HEADER_HEIGHT, box.x + box.w,
                box.y + CardSettingsMenu.HEADER_HEIGHT + 1, 0xffdaa952);
        c.drawTextWithShadow(textRenderer,
                label(menu.active() == CardSettingsMenu.Kind.GAME ? "choose_game" : "choose_seats"),
                box.x + 5, box.y + 4, 0xffffe1a1);
        boolean closeHover = closeBox.contains(mx, my);
        if (closeHover) {
            c.fill(closeBox.x, closeBox.y, closeBox.x + closeBox.w, closeBox.y + closeBox.h, 0xff7d3430);
        }
        c.drawCenteredTextWithShadow(textRenderer, Text.literal("×"),
                closeBox.x + closeBox.w / 2, closeBox.y + 3, closeHover ? 0xffffffff : 0xffe7cf99);
        int hovered = menu.hoveredRow(mx, my, x, y, activeGame);
        if (menu.active() == CardSettingsMenu.Kind.GAME) {
            List<CardRules.Game> games = CardSettingsMenu.gameOptions();
            for (int i = 0; i < games.size(); i++) {
                CardRules.Game g = games.get(i);
                CardSettingsMenu.Rect r = menu.rowRect(x, y, activeGame, i);
                boolean current = g == activeGame;
                boolean hover = i == hovered;
                c.fill(r.x, r.y, r.x + r.w, r.y + r.h,
                        current ? 0xff265e4d : hover ? 0xff244542 : 0xff182c30);
                if (current) {
                    c.fill(r.x, r.y, r.x + 2, r.y + r.h, 0xffdaa952);
                }
                String range = CardSettingsMenu.seatRangeLabel(g);
                int rangeW = textRenderer.getWidth(range);
                String name = (current ? "▶ " : "") + label(g.name().toLowerCase(Locale.ROOT)).getString();
                String clipped = textRenderer.trimToWidth(name, Math.max(20, r.w - rangeW - 14));
                c.drawTextWithShadow(textRenderer, clipped, r.x + 5, r.y + 5,
                        current ? 0xffffe1a1 : hover ? 0xffffffff : 0xffd7e8e3);
                c.drawTextWithShadow(textRenderer, range, r.x + r.w - rangeW - 5, r.y + 5,
                        current ? 0xffe7cf99 : 0xff94b5ae);
            }
        } else {
            int[] seatsList = CardSettingsMenu.seatOptions(activeGame);
            for (int i = 0; i < seatsList.length; i++) {
                int count = seatsList[i];
                CardSettingsMenu.Rect r = menu.rowRect(x, y, activeGame, i);
                boolean current = count == activeSeats;
                boolean hover = i == hovered;
                c.fill(r.x, r.y, r.x + r.w, r.y + r.h,
                        current ? 0xff265e4d : hover ? 0xff244542 : 0xff182c30);
                if (current) {
                    c.fill(r.x, r.y, r.x + 2, r.y + r.h, 0xffdaa952);
                }
                String text = (current ? "▶ " : "") + label("seats", count).getString();
                c.drawCenteredTextWithShadow(textRenderer, textRenderer.trimToWidth(text, r.w - 8),
                        r.x + r.w / 2, r.y + 4, current ? 0xffffe1a1 : hover ? 0xffffffff : 0xffd7e8e3);
            }
        }
        c.getMatrices().pop();
    }

    @Override public void render(DrawContext c, int mx, int my, float delta) {
        boolean modal = !panel && menu.isOpen();
        super.render(c, modal ? -1 : mx, modal ? -1 : my, delta);
        c.drawCenteredTextWithShadow(textRenderer,title,x+(panel?155:109),y+10,0xffe1a1);
        if (panel) {
            if (ids.isEmpty()) c.drawTextWithShadow(textRenderer,label("empty_scan"),x+10,y+55,0xffdd97);
            c.drawCenteredTextWithShadow(textRenderer,label("seat_help"),x+155,y+207,0xe7cf99);
            return;
        }
        c.drawTextWithShadow(textRenderer,textRenderer.trimToWidth(label("stake",table.stakeName()).getString(),168),x+10,y+140,0xffdd97);
        for (int i=0;i<9;i++) {
            c.drawItem(client.player.getInventory().getStack(i),x+10+i*19,y+155);
        }
        CardRules.Game activeGame = displayGame();
        int activeSeats = displaySeats();
        boolean isDealer = activeGame.layout(activeSeats) == CardLayout.DEALER;
        for (int i=0;i<activeSeats;i++) {
            UUID id=table.occupant(i);
            PlayerEntity p=id==null ? null : client.world.getPlayerByUuid(id);
            Text name = table.maidSeat(i) ? Text.literal(table.maidName(i)) : p==null ? label(id==null ? "vacant" : "paid") : p.getName();
            boolean dealer = i==0 && isDealer;
            Text line = Text.literal((i+1)+"  ").append(dealer ? label("dealer") : Text.empty()).append(name);
            c.drawTextWithShadow(textRenderer,textRenderer.trimToWidth(line.getString(),108),x+190,y+71+i*13,
                    dealer ? 0xffdd97 : id==null ? 0xaac1bc : 0x92edb5);
        }
        if (!modal && mx>=x+187 && mx<x+301 && my>=y+49 && my<y+67)
            c.drawTooltip(textRenderer,label("spectator_help"),mx,my);
        if (!modal && mx>=x+9 && mx<x+179 && my>=y+202 && my<y+220)
            c.drawTooltip(textRenderer,label(table.rules.wagering()?"maid_escrow":"cursor_help"),mx,my);
        if (modal) {
            renderSubmenu(c, mx, my);
        } else if (!canEditStructure() && (CardSettingsMenu.gameButtonRect(x, y).contains(mx, my)
                || CardSettingsMenu.seatButtonRect(x, y).contains(mx, my))) {
            c.drawTooltip(textRenderer, label(table.locked() ? "locked_change" : "morphing"), mx, my);
        }
    }
}
