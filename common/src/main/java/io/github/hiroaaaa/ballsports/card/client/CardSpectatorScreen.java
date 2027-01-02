package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.aeroplane.AirBoard;
import io.github.hiroaaaa.ballsports.card.BoardMotion;
import io.github.hiroaaaa.ballsports.card.CardDisplay;
import io.github.hiroaaaa.ballsports.card.CardRound;
import io.github.hiroaaaa.ballsports.card.CardRules;
import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import io.github.hiroaaaa.ballsports.card.FolioSyncSnapshot;
import io.github.hiroaaaa.ballsports.core.client.TableTopDownCamera;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.render.Camera;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import static io.github.hiroaaaa.ballsports.card.CardRules.Game.*;

/**
 * Transparent, strictly read-only spectator overlay screen for all 10 {@link CardTableBlockEntity}
 * games. Displays ONLY public snapshots (never private hands, dealer hole cards, poker hole cards,
 * or Amethyst scry previews), supports blank-area drag camera rotation, {@code U} top-down toggle,
 * Spirit Folios Codex browsing, and clean {@code Esc} / button exit.
 */
public final class CardSpectatorScreen extends Screen {
    private static final int GOLD = 0xFFD887;
    private static final int WHITE = 0xFFF6E7;
    private static final float CARD_SCALE = CardDisplay.HUD_SCALE;

    private final CardTableBlockEntity table;
    private FolioHudRenderer.HudState lastFolioHud;
    private ButtonWidget topDownBtn;
    private boolean lastTopDownState;

    public CardSpectatorScreen(CardTableBlockEntity table) {
        super(Text.translatable("card.ballsports.spectate.title"));
        this.table = table;
    }

    public BlockPos tablePos() {
        return table.getPos();
    }

    @Override
    protected void init() {
        clearChildren();
        lastTopDownState = TableTopDownCamera.isTopDownEnabled();
        String viewKey = lastTopDownState
                ? "card.ballsports.spectate.btn_first_person"
                : "card.ballsports.spectate.btn_topdown";
        String viewKeyName = TableTopDownCamera.keyToggleTopDown != null
                ? TableTopDownCamera.keyToggleTopDown.getBoundKeyLocalizedText().getString()
                : "U";
        Text viewLbl = Text.translatable(viewKey, viewKeyName);
        Text exitLbl = Text.translatable("card.ballsports.spectate.btn_exit");
        Text codexLbl = Text.translatable("folio.ballsports.codex");

        boolean hasCodex = table.folios != null;
        int viewW = Math.max(66, Math.min(116, textRenderer.getWidth(viewLbl) + 14));
        int codexW = hasCodex ? Math.max(48, Math.min(84, textRenderer.getWidth(codexLbl) + 14)) : 0;
        int exitW = Math.max(62, Math.min(98, textRenderer.getWidth(exitLbl) + 14));
        int gap = 4;
        int totalW = viewW + gap + exitW + (hasCodex ? (codexW + gap) : 0);
        int startX = (width - totalW) / 2;
        int btnY = height - 24;

        topDownBtn = addDrawableChild(ButtonWidget.builder(viewLbl, b -> {
            TableTopDownCamera.toggle(client);
            clearAndInit();
        }).dimensions(startX, btnY, viewW, 18).build());

        int curX = startX + viewW + gap;
        if (hasCodex) {
            addDrawableChild(ButtonWidget.builder(codexLbl, b -> FolioClient.openCodex())
                    .dimensions(curX, btnY, codexW, 18).build());
            curX += codexW + gap;
        }
        addDrawableChild(ButtonWidget.builder(exitLbl, b -> CardSpectatorClient.requestExit(client))
                .dimensions(curX, btnY, exitW, 18).build());
    }

    @Override
    public void tick() {
        if (client == null || client.player == null || !CardSpectatorClient.isSpectating(table.getPos())
                || table.isRemoved()) {
            close();
            return;
        }
        if (lastTopDownState != TableTopDownCamera.isTopDownEnabled()) {
            clearAndInit();
        }
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    public void renderBackground(DrawContext c, int mx, int my, float delta) {
    }

    @Override
    public void removed() {
        TableTopDownCamera.releaseDrag();
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == 256) {
            CardSpectatorClient.requestExit(client);
            return true;
        }
        if (TableTopDownCamera.viewKey(client, keyCode, scanCode)) {
            clearAndInit();
            return true;
        }
        if (client != null) {
            boolean command = client.options.commandKey.matchesKey(keyCode, scanCode);
            if (command || client.options.chatKey.matchesKey(keyCode, scanCode)) {
                client.setScreen(new ChatScreen(command ? "/" : ""));
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) {
            return true;
        }
        if (button == 0 && !hoveredElement(mx, my).isPresent()) {
            return TableTopDownCamera.beginDrag(client, table.getPos(), TableTopDownCamera.KIND_CARD, true);
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (button == 0 && TableTopDownCamera.drag(client, dx, dy)) {
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (button == 0) {
            TableTopDownCamera.releaseDrag();
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        if (TableTopDownCamera.onCardRoundScroll(client, table.getPos(), vertical)) {
            return true;
        }
        return super.mouseScrolled(mx, my, horizontal, vertical);
    }

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        if (client == null || client.world == null || client.player == null) {
            return;
        }

        if (io.github.hiroaaaa.ballsports.core.client.TablePauseLabel.hud(c, table.pause.waiting())) {
            drawSpectatorBanner(c);
            super.render(c, mx, my, delta);
            return;
        }

        if (table.folios != null) {
            renderFoliosSpectator(c, mx, my, delta);
        } else if (table.board()) {
            renderBoardSpectator(c);
        } else {
            renderCardSpectator(c, delta);
        }

        drawSpectatorBanner(c);
        super.render(c, mx, my, delta);
    }

    private void drawSpectatorBanner(DrawContext c) {
        String gameName = Text.translatable("card.ballsports."
                + table.rules.game().name().toLowerCase(Locale.ROOT)).getString();
        String pill = Text.translatable("card.ballsports.spectate.badge", gameName).getString();
        String hint = Text.translatable("card.ballsports.spectate.controls_hint").getString();

        int pw = Math.min(width - 20, Math.max(120, textRenderer.getWidth(pill) + 16));
        int px = (width - pw) / 2;
        int py = height - 42;
        c.fill(px - 1, py - 1, px + pw + 1, py + 14, 0xCC4FE3A8);
        c.fill(px, py, px + pw, py + 13, 0xDE0C1A24);
        c.drawCenteredTextWithShadow(textRenderer, textRenderer.trimToWidth(pill, pw - 10),
                width / 2, py + 2, 0xFF9DF8D4);

        float scale = Math.min(0.80F, (width - 16.0F) / Math.max(1, textRenderer.getWidth(hint)));
        c.getMatrices().push();
        c.getMatrices().translate(width * 0.5F, height - 5.5F, 0.0F);
        c.getMatrices().scale(scale, scale, 1.0F);
        c.drawCenteredTextWithShadow(textRenderer, hint, 0, -4, 0xFFB8CAD8);
        c.getMatrices().pop();
    }

    private void renderFoliosSpectator(DrawContext c, int mx, int my, float delta) {
        FolioSyncSnapshot.PublicView pub = table.foliosPublic;
        FolioHudRenderer.PlaqueHit hoveredPlaque = lastFolioHud == null ? null : lastFolioHud.plaqueAt(mx, my, 0.0F);
        FolioWorldProjector.TablePick tablePick = (pub != null && !pub.selecting)
                ? FolioWorldProjector.pickTableElement(client, table, pub, mx, my)
                : FolioWorldProjector.TablePick.NONE;
        int hoveredSeat = hoveredPlaque != null ? hoveredPlaque.seat : tablePick.seat;

        lastFolioHud = FolioHudRenderer.drawShared(client, c, table, true,
                0, -1, false, hoveredSeat, delta);

        // Read-only public hover detail overlay (public gear/status card or public creature stats)
        if (tablePick.card != null) {
            FolioHudRenderer.drawCardDetailOverlay(client, c, width, height, tablePick.card);
        } else if (hoveredSeat >= 0 && pub != null && !pub.selecting) {
            FolioHudRenderer.drawCreatureDetailOverlay(client, c, width, height, table, pub, hoveredSeat);
        }
    }

    private void renderBoardSpectator(DrawContext c) {
        int hover = probeBoardHover();
        new TableHud(client, c, table).draw(hover);
    }

    private int probeBoardHover() {
        if (client == null || client.gameRenderer == null || client.gameRenderer.getCamera() == null) return -1;
        Camera cam = client.gameRenderer.getCamera();
        float angle = (float) AirClient.rotation(table);
        Vec3d o = cam.getPos().subtract(Vec3d.ofBottomCenter(table.getPos())).rotateY(angle);
        Vec3d d = Vec3d.fromPolar(cam.getPitch(), cam.getYaw()).rotateY(angle);
        if (table.air != null && table.air.mask != 0) {
            int active = 0;
            for (int i = 0; i < 4; i++) if (table.air.active(i)) active |= 15 << (4 * i);
            return AirBoard.pick(table.air.planes, active,
                    new double[] { o.x, o.y - BoardMotion.SURFACE + AirBoard.TOP, o.z },
                    new double[] { d.x, d.y, d.z });
        }
        if (d.y >= 0) return -1;
        Vec3d p = o.add(d.multiply((BoardMotion.SURFACE - o.y) / d.y));
        if (table.party != null) {
            for (int i = 0; i < 36; i++) {
                if (Math.hypot(p.x / BoardMotion.SCALE - PartyRenderer.px(i),
                        p.z / BoardMotion.SCALE - PartyRenderer.pz(i)) < 0.112D) return i;
            }
            return -1;
        }
        if (table.mono != null) {
            return BoardMotion.pick(p.x / BoardMotion.SCALE, p.z / BoardMotion.SCALE);
        }
        return -1;
    }

    /** Renders the strictly redacted public view ({@code table.display()}) for all 6 card games. */
    private void renderCardSpectator(DrawContext c, float delta) {
        CardRound.View pub = table.display();
        CardRules.Game game = table.rules.game();
        boolean result = pub != null && pub.phase == CardRound.Phase.RESULT;

        String state = cardLabel(pub == null ? "lobby" : pub.phase).getString();
        if (pub != null && pub.turn >= 0) {
            state += "  #" + (pub.turn + 1) + "   " + cardLabel("stake_now", pub.price).getString();
        }
        if (pub != null && game == ZHA_JIN_HUA) {
            state = cardLabel("lap", pub.lap).getString() + " · " + state;
        }
        c.fill(0, 0, width, 19, 0xC80D1B24);
        drawLine(c, cardLabel(game).getString() + " · " + state, 6, 5, width - 35, GOLD);
        if (pub != null && pub.color >= 0 && pub.color < 4) {
            c.fill(width - 27, 4, width - 6, 14, 0xFF000000 | CardFaces.TINT[pub.color]);
        }
        long ticks = Math.max(0L, table.deadline() - table.pause.time(client.world.getTime()));
        c.fill(0, 17, (int) (width * Math.min(600L, ticks) / 600L), 19, ticks < 100 ? 0xFFEE7559 : 0xFF68DEBE);

        if (pub == null) return;

        int railW = Math.min(146, width / 3);
        if (!result && (game == TEXAS_HOLDEM || game == ZHA_JIN_HUA)) {
            drawLine(c, cardLabel("pot", CardDisplay.pot(pub)).getString(), 6, 22, width - railW - 12, GOLD);
        }

        // Public center board / last trick / dealer upcards / UNO top discard (ZERO concealed hands!)
        drawCardPublicCenter(c, game, pub, railW, result);

        // Right-side seat rail showing public counts & tags (ZERO concealed card faces!)
        if (!result) {
            drawCardSeatRail(c, game, pub, railW);
        } else {
            drawCardPublicResult(c, game, pub);
        }

        drawCardVoiceSubtitle(c, delta, railW);
    }

    private void drawCardPublicCenter(DrawContext c, CardRules.Game game, CardRound.View pub,
                                      int railW, boolean result) {
        int[] cards = CardDisplay.core(game, pub);
        String action = pub.lastAction == null ? cardLabel("dealt").getString()
                : seatActor(pub.lastSeat) + " " + cardLabel(pub.lastAction).getString();
        if (game == DOU_DIZHU && cards.length > 0) {
            String lead = seatActor(pub.leader) + " " + cardLabel(CardDisplay.pattern(cards)).getString();
            action = pub.lastAction == CardRound.Action.PLAY ? lead : lead + " · " + action;
        }
        if (game == BLACKJACK || game == ELEVEN_POINTS) {
            CardDisplay.Score sc = new CardDisplay.Score(table.rules, cards, false);
            String pts = sc.halfPoints / 2 + (sc.halfPoints % 2 == 0 ? "" : ".5");
            action = cardLabel("upcards", sc.status.isEmpty() ? pts : cardLabel(sc.status).getString() + " " + pts).getString();
        }
        if (game == UNO && pub.color >= 0 && pub.color < 4) {
            int top = cards.length == 0 ? -1 : cards[0];
            action = cardLabel(CardFaces.COLORS[pub.color]).getString() + " · "
                    + cardLabel(pub.direction > 0 ? "cw" : "ccw").getString()
                    + " · " + (top == 53 ? "+4 " : top % 13 == 12 ? "+2 " : "") + action;
        }

        int limit = result ? width - 10 : width - railW - 6;
        int y = result ? 24 : 34;
        if (game == DOU_DIZHU && pub.bottom.length > 0) {
            int top = result ? 24 : 22;
            String title = cardLabel("bottom").getString();
            int left = 10 + textRenderer.getWidth(title) + 5;
            int sz = Math.round(16 * CARD_SCALE);
            int stride = Math.min(Math.round(17 * CARD_SCALE), (limit - left - sz) / Math.max(1, pub.bottom.length - 1));
            drawLine(c, title, 10, top + 6, left - 12, GOLD);
            for (int i = 0; i < pub.bottom.length; i++) {
                drawCardFace(c, game, pub.bottom[i], left + i * stride, top, sz);
            }
            y = top + 27;
        }

        int w = Math.round((height < 300 ? 22 : 28) * CARD_SCALE);
        int step = Math.min(w + 1, (limit - 16 - w) / Math.max(1, cards.length - 1));
        int right = Math.min(limit, Math.max(textRenderer.getWidth(action) + 16, 16 + w + step * Math.max(0, cards.length - 1)));
        c.fill(5, y, right, y + 15 + (cards.length == 0 ? 0 : w * 3 / 2 + 2), 0xDA102824);
        c.fill(5, y, 7, y + 15, 0xFFE5B968);
        drawLine(c, action, 10, y + 3, right - 12, GOLD);
        for (int i = 0; i < cards.length; i++) {
            int cx = 10 + i * step;
            if (game == TEXAS_HOLDEM && cards[i] < 0) {
                c.fill(cx, y + 14, cx + w, y + 14 + w * 3 / 2, 0xFFC49E62);
                c.fill(cx + 1, y + 15, cx + w - 1, y + 13 + w * 3 / 2, 0xFF174039);
                c.drawCenteredTextWithShadow(textRenderer, "◇", cx + w / 2, y + 10 + w * 3 / 4, GOLD);
            } else {
                drawCardFace(c, game, cards[i], cx, y + 14, w);
            }
        }
    }

    private void drawCardSeatRail(DrawContext c, CardRules.Game game, CardRound.View pub, int railW) {
        int x = width - railW;
        int step = Math.min(25, (height - 80) / Math.max(1, pub.hands.length));
        int speaking = table.rules.voices() && client.world != null
                ? table.voiceSubtitle().speakerSeat(client.world.getTime()) : -1;
        for (int i = 0; i < pub.hands.length; i++) {
            if (table.occupant(i) == null && !table.virtualAiSeat(i) && !table.lastRoundVirtualAiSeat(i)) continue;
            int y = 22 + i * step;
            boolean turn = i == pub.turn;
            boolean talk = i == speaking;
            c.fill(x, y, width - 4, y + step - 1, turn ? 0xE0523921 : talk ? 0xD81F3F3A : 0xC0102824);
            c.fill(x, y, x + 2, y + step - 1, turn ? 0xFFF4BE61 : talk ? 0xFFFFD86B : 0xFF4A847B);
            drawLine(c, seatActor(i), x + 5, y + 2, railW - 42, turn ? GOLD : WHITE);
            String count = "×" + CardDisplay.count(pub, i);
            int right = width - 8 - textRenderer.getWidth(count);
            c.drawTextWithShadow(textRenderer, count, right, y + step / 2 - 4, turn ? GOLD : 0x82EDBF);
            if (right > x + railW - Math.round(29 * CARD_SCALE)) {
                drawCardFace(c, game, CardRound.BACK,
                        right - Math.round(10 * CARD_SCALE), y + step / 2 - 6, Math.round(8 * CARD_SCALE));
            }
            String st = cardSeatStatus(game, pub, i);
            drawLine(c, st, x + 5, y + step - 11, railW - 42, pub.vulnerable == i ? 0xFF8067 : GOLD);
        }
    }

    private void drawCardPublicResult(DrawContext c, CardRules.Game game, CardRound.View pub) {
        int rows = pub.hands.length;
        int panelW = Math.min(width - 20, 260);
        int rowH = 18;
        int panelH = 18 + rows * rowH + 6;
        int px = (width - panelW) / 2;
        int py = Math.max(88, (height - panelH) / 2);
        c.fill(px - 1, py - 1, px + panelW + 1, py + panelH + 1, 0xE0DAA952);
        c.fill(px, py, px + panelW, py + panelH, 0xE60F1E28);
        c.drawCenteredTextWithShadow(textRenderer, cardLabel("result").getString(), px + panelW / 2, py + 4, GOLD);
        for (int i = 0; i < rows; i++) {
            int ry = py + 18 + i * rowH;
            drawLine(c, seatActor(i), px + 8, ry + 4, panelW / 2 - 12, WHITE);
            int[] cards = pub.hands[i];
            int cx = px + panelW / 2;
            if (cards.length > 0 && cards[0] >= 0) {
                int shown = Math.min(5, cards.length);
                for (int j = 0; j < shown; j++) {
                    drawCardFace(c, game, cards[j], cx + j * 12, ry + 1, 10);
                }
            }
            String score = (pub.net[i] > 0 ? "+" : "") + pub.net[i];
            int sw = textRenderer.getWidth(score);
            c.drawTextWithShadow(textRenderer, score, px + panelW - sw - 8, ry + 4,
                    pub.net[i] < 0 ? 0xFFFF9386 : 0xFF82EDBF);
        }
    }

    private void drawCardVoiceSubtitle(DrawContext c, float delta, int railW) {
        if (!table.rules.voices() || client.world == null) return;
        io.github.hiroaaaa.ballsports.card.CardVoiceSubtitle sub = table.voiceSubtitle();
        float alpha = sub.alpha(client.world.getTime(), delta);
        int a = Math.round(alpha * 255.0F);
        if (a < 8 || sub.voice() == null) return;
        Text lineText = Text.translatable("card.ballsports.voice_ui_format",
                Text.literal(sub.speaker()).formatted(net.minecraft.util.Formatting.GOLD),
                Text.translatable(sub.voice().translationKey()).formatted(net.minecraft.util.Formatting.WHITE));
        int maxW = Math.min(256, Math.max(128, width - railW - 28));
        List<OrderedText> wrapped = textRenderer.wrapLines(lineText, maxW - 14);
        if (wrapped.isEmpty()) return;
        int lines = Math.min(2, wrapped.size());
        int longest = 0;
        for (int i = 0; i < lines; i++) longest = Math.max(longest, textRenderer.getWidth(wrapped.get(i)));
        int boxW = Math.min(maxW, Math.max(96, longest + 16));
        int boxH = 6 + lines * 10 + 4;
        int boxTop = Math.max(36, height - 56 - boxH);
        int boxX = Math.max(6, (width - railW - boxW) / 2);
        c.fill(boxX - 1, boxTop - 1, boxX + boxW + 1, boxTop + boxH + 1, (Math.min(255, Math.round(a * 0.92F)) << 24) | 0xDAA952);
        c.fill(boxX, boxTop, boxX + boxW, boxTop + boxH, (Math.min(255, Math.round(a * 0.84F)) << 24) | 0x0E1F1E);
        c.fill(boxX, boxTop, boxX + 2, boxTop + boxH, (a << 24) | 0xFFD86B);
        for (int i = 0; i < lines; i++) {
            c.drawTextWithShadow(textRenderer, wrapped.get(i), boxX + 7, boxTop + 5 + i * 10, (a << 24) | 0xFFF6E7);
        }
    }

    private String seatActor(int i) {
        if (i < 0 || i >= table.rules.seats()) return "";
        UUID id = table.occupant(i);
        PlayerEntity p = id == null || client.world == null ? null : client.world.getPlayerByUuid(id);
        String name = table.virtualAiSeat(i) || table.lastRoundVirtualAiSeat(i)
                ? Text.translatable("ballsports.virtual_ai.name", i + 1).getString()
                : table.maidSeat(i) ? table.maidName(i) : (p == null ? "" : p.getName().getString());
        return "#" + (i + 1) + " " + textRenderer.trimToWidth(name, 54);
    }

    private String cardSeatStatus(CardRules.Game game, CardRound.View pub, int i) {
        int flags = pub.flags[i];
        if ((flags & 128) != 0) return cardLabel("fold").getString();
        switch (game) {
            case DOU_DIZHU:
                return pub.phase == CardRound.Phase.AUCTION ? "" : cardLabel(flags == 1 ? "lord" : "farmer").getString();
            case ELEVEN_POINTS:
            case BLACKJACK:
                if (i == 0) return cardLabel("bank").getString();
                if ((flags & CardRound.BUST) != 0) return cardLabel("bust").getString();
                if ((flags & CardRound.STOOD) != 0) return cardLabel("stood").getString();
                return flags == 0 ? "" : cardLabel("split").getString() + " " + (flags & 3);
            case UNO:
                return pub.vulnerable == i ? "UNO!" : pub.hands[i].length == 1 ? "UNO" : "";
            case TEXAS_HOLDEM:
                return flags == 1 ? cardLabel("all_in").getString() : i == pub.button ? "D" : "";
            default:
                return cardLabel((flags & 1) == 0 ? "blind_play" : "seen").getString();
        }
    }

    private void drawCardFace(DrawContext c, CardRules.Game game, int id, int x, int y, int w) {
        c.drawTexture(BallSportsMod.id("textures/card/" + CardFaces.path(game, id) + ".png"),
                x, y, w, w * 3 / 2, 0, 0, 96, 144, 96, 144);
    }

    private void drawLine(DrawContext c, String text, int x, int y, int w, int color) {
        c.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(text, w), x, y, color);
    }

    private static Text cardLabel(Object key, Object... args) {
        return Text.translatable("card.ballsports." + key.toString().toLowerCase(Locale.ROOT), args);
    }
}
