package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.card.BoardHud;
import io.github.hiroaaaa.ballsports.card.CardSeatEntity;
import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import io.github.hiroaaaa.ballsports.card.FolioSyncSnapshot;
import io.github.hiroaaaa.ballsports.card.SeatExitGuard;
import io.github.hiroaaaa.ballsports.core.client.TableTopDownCamera;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.folios.Action;
import io.github.hiroaaaa.ballsports.folios.Card;
import io.github.hiroaaaa.ballsports.folios.ResolverStack;
import io.github.hiroaaaa.ballsports.folios.api.FolioId;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;

/**
 * Lightweight auto-popup interactive screen for Spirit Folios.
 *
 * <p>Opens only when it is the local player's turn or response window and closes immediately
 * once submitted or expired, restoring free first-person look. Supports blank-area left-drag
 * camera rotation, scroll zoom, and {@code U} top-down view switching.</p>
 */
public final class FolioActionScreen extends Screen {
    private static final Action.Kind[] ACTIVE_SKILLS = {
        Action.Kind.CHARGE, Action.Kind.BLAST, Action.Kind.DETONATE,
        Action.Kind.SONIC, Action.Kind.STEAL, Action.Kind.MOVE,
        Action.Kind.BREW, Action.Kind.POISON, Action.Kind.TRADE, Action.Kind.SUPPLY
    };

    private static final class CardHit {
        final int x, y, w, h;
        final FolioSyncSnapshot.CardEntry card;
        final boolean legal;
        final boolean selected;

        CardHit(int x, int y, int w, int h, FolioSyncSnapshot.CardEntry card, boolean legal, boolean selected) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.card = card;
            this.legal = legal;
            this.selected = selected;
        }

        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private final CardTableBlockEntity table;
    private final SeatExitGuard exitGuard = new SeatExitGuard();
    private int revision = -1;
    private int windowOrd = -1;
    private Action.Kind mode;
    private int selectedCard1 = -1;
    private int selectedCard2 = -1;
    private int arrangeTakeCard = -1;
    private BoardHud.Layout lastLayout;
    private final List<CardHit> handHits = new ArrayList<CardHit>();
    private final List<CardHit> previewHits = new ArrayList<CardHit>();
    private int selectableSeatMask;

    public FolioActionScreen(CardTableBlockEntity table) {
        super(Text.translatable("card.ballsports.spirit_folios"));
        this.table = table;
    }

    public net.minecraft.util.math.BlockPos tablePos() {
        return table.getPos();
    }

    private FolioSyncSnapshot.PrivateView currentPrivate() {
        if (client == null || client.player == null) return null;
        return table.foliosPrivate(client.player.getUuid());
    }

    private int mountedSeat() {
        if (client == null || client.player == null || !(client.player.getVehicle() instanceof CardSeatEntity)) return -1;
        CardSeatEntity chair = (CardSeatEntity) client.player.getVehicle();
        return chair.table() == table ? table.seat(client.player.getUuid()) : -1;
    }

    private boolean sneakDown() {
        if (hasShiftDown()) return true;
        InputUtil.Key key = InputUtil.fromTranslationKey(client.options.sneakKey.getBoundKeyTranslationKey());
        return key.getCategory() == InputUtil.Type.KEYSYM && key.getCode() >= 0
                && InputUtil.isKeyPressed(client.getWindow().getHandle(), key.getCode());
    }

    private void resetSelection() {
        mode = null;
        selectedCard1 = -1;
        selectedCard2 = -1;
        arrangeTakeCard = -1;
    }

    @Override
    protected void init() {
        exitGuard.opened(sneakDown());
        FolioSyncSnapshot.PrivateView pv = currentPrivate();
        if (pv == null || !pv.hasWindow()) {
            close();
            return;
        }
        if (revision != table.revision() || windowOrd != pv.windowOrdinal) {
            revision = table.revision();
            windowOrd = pv.windowOrdinal;
            resetSelection();
        }
        buildControls(pv);
    }

    private void buildControls(FolioSyncSnapshot.PrivateView pv) {
        clearChildren();
        selectableSeatMask = 0;
        ResolverStack.Window win = pv.window();
        if (win == null) return;

        int barY = height - 104;
        int subY = barY - 22;

        if (win == ResolverStack.Window.ARRANGE) {
            if (arrangeTakeCard >= 0) {
                List<Action> opts = new ArrayList<Action>();
                for (Action a : pv.legal) {
                    if (a.kind == Action.Kind.ARRANGE && a.card == arrangeTakeCard) {
                        opts.add(a);
                    }
                }
                addOptionRow(opts, subY, pv);
                addRowButton(width / 2 - 42, barY, 84, Text.translatable("folio.ballsports.btn.cancel"), () -> {
                    arrangeTakeCard = -1;
                    clearAndInit();
                });
            }
            return;
        }

        // Sub-choice row when a card or skill needs target / secondary disambiguation
        List<Action> pending = filteredPendingActions(pv);
        if (hasActiveSubSelection()) {
            for (Action a : pending) {
                if (a.target >= 0 && a.target < 4) {
                    selectableSeatMask |= (1 << a.target);
                }
            }
            boolean needsSecondCard = needsMoreCards(pv);
            if (!needsSecondCard && !pending.isEmpty()) {
                addOptionRow(pending, subY, pv);
            }
        }

        // Primary dynamic action / skill bar directly above hand
        List<ButtonWidget> row = new ArrayList<ButtonWidget>();
        if (win == ResolverStack.Window.PLAY) {
            if (pv.hasLegalKind(Action.Kind.CRAFT)) {
                boolean active = mode == Action.Kind.CRAFT;
                Text label = Text.literal(active ? "▶ " : "").append(Text.translatable("folio.ballsports.btn.craft"));
                row.add(makeBtn(label, () -> toggleMode(Action.Kind.CRAFT, pv)));
            }
            for (Action.Kind skill : ACTIVE_SKILLS) {
                if (!pv.hasLegalKind(skill)) continue;
                boolean active = mode == skill;
                Text label = Text.literal(active ? "▶ " : "").append(Text.literal(FolioClient.skillName(skill)));
                row.add(makeBtn(label, () -> toggleMode(skill, pv)));
            }
        } else {
            // Non-card direct response buttons (GUARD, HORDE, REVIVE, rage-PUNCH, PASSIVE detonate)
            for (Action a : pv.legal) {
                if (a.kind == Action.Kind.PASS || a.kind == Action.Kind.PLAY || a.kind == Action.Kind.DISCARD
                        || a.kind == Action.Kind.TELEPORT || a.kind == Action.Kind.OFFER) {
                    continue;
                }
                if (a.kind == Action.Kind.PUNCH && a.card >= 0) {
                    continue;
                }
                row.add(makeBtn(Text.literal(describeAction(a, pv)), () -> submit(a)));
            }
        }

        if (hasActiveSubSelection()) {
            row.add(makeBtn(Text.translatable("folio.ballsports.btn.cancel"), () -> {
                resetSelection();
                clearAndInit();
            }));
        }

        if (pv.hasLegalKind(Action.Kind.PASS)) {
            Action pass = findPass(pv);
            Text passLabel = Text.translatable(win == ResolverStack.Window.PLAY
                    ? "folio.ballsports.btn.end_turn" : "folio.ballsports.btn.pass");
            row.add(makeBtn(passLabel, () -> submit(pass)));
        }

        placeCenteredRow(row, barY);
    }

    private void addOptionRow(List<Action> actions, int y, FolioSyncSnapshot.PrivateView pv) {
        if (actions.isEmpty()) return;
        int limit = Math.min(8, actions.size());
        List<ButtonWidget> row = new ArrayList<ButtonWidget>(limit);
        for (int i = 0; i < limit; i++) {
            final Action a = actions.get(i);
            row.add(makeBtn(Text.literal(describeAction(a, pv)), () -> submit(a)));
        }
        placeCenteredRow(row, y);
    }

    private void addRowButton(int x, int y, int w, Text label, Runnable onPress) {
        addDrawableChild(ButtonWidget.builder(label, b -> onPress.run()).dimensions(x, y, w, 18).build());
    }

    private ButtonWidget makeBtn(Text label, Runnable onPress) {
        int w = Math.max(54, Math.min(136, textRenderer.getWidth(label) + 14));
        return ButtonWidget.builder(Text.literal(textRenderer.trimToWidth(label.getString(), w - 6)),
                b -> onPress.run()).dimensions(0, 0, w, 18).build();
    }

    private void placeCenteredRow(List<ButtonWidget> row, int y) {
        if (row.isEmpty()) return;
        int gap = 4;
        int maxW = Math.max(200, width - 24);
        int totalW = 0;
        for (ButtonWidget b : row) totalW += b.getWidth();
        totalW += gap * (row.size() - 1);
        if (totalW > maxW) {
            int each = Math.max(44, (maxW - gap * (row.size() - 1)) / row.size());
            totalW = 0;
            for (ButtonWidget b : row) {
                b.setWidth(each);
                totalW += each;
            }
            totalW += gap * (row.size() - 1);
        }
        int cx = (width - totalW) / 2;
        for (ButtonWidget b : row) {
            b.setPosition(cx, y);
            addDrawableChild(b);
            cx += b.getWidth() + gap;
        }
    }

    private void toggleMode(Action.Kind next, FolioSyncSnapshot.PrivateView pv) {
        if (mode == next) {
            resetSelection();
            clearAndInit();
            return;
        }
        resetSelection();
        mode = next;
        List<Action> all = filteredPendingActions(pv);
        if (all.size() == 1) {
            submit(all.get(0));
            return;
        }
        clearAndInit();
    }

    private boolean hasActiveSubSelection() {
        return mode != null || selectedCard1 >= 0 || selectedCard2 >= 0;
    }

    private boolean isTwoCardMode() {
        return mode == Action.Kind.CRAFT || mode == Action.Kind.BREW || mode == Action.Kind.POISON;
    }

    private boolean needsMoreCards(FolioSyncSnapshot.PrivateView pv) {
        if (isTwoCardMode()) {
            return selectedCard1 < 0 || selectedCard2 < 0;
        }
        if (mode == Action.Kind.CHARGE || mode == Action.Kind.STEAL || mode == Action.Kind.MOVE) {
            return selectedCard1 < 0;
        }
        if (mode == Action.Kind.SONIC) {
            // Check if any free 3-vibration SONIC action exists; if not, need a discard card
            boolean hasFree = false;
            for (Action a : pv.legal) {
                if (a.kind == Action.Kind.SONIC && a.card < 0) {
                    hasFree = true;
                    break;
                }
            }
            return !hasFree && selectedCard1 < 0;
        }
        return false;
    }

    private List<Action> filteredPendingActions(FolioSyncSnapshot.PrivateView pv) {
        List<Action> out = new ArrayList<Action>();
        if (pv == null) return out;
        if (mode != null) {
            for (Action a : pv.legal) {
                if (a.kind != mode) continue;
                if (isTwoCardMode()) {
                    if (selectedCard1 >= 0 && selectedCard2 >= 0) {
                        boolean pairMatch = (a.card == selectedCard1 && a.other == selectedCard2)
                                || (a.card == selectedCard2 && a.other == selectedCard1);
                        if (!pairMatch) continue;
                    } else if (selectedCard1 >= 0) {
                        if (a.card != selectedCard1 && a.other != selectedCard1) continue;
                    }
                } else if (selectedCard1 >= 0 && a.card != selectedCard1) {
                    continue;
                }
                out.add(a);
            }
            return out;
        }
        if (selectedCard1 >= 0) {
            for (Action a : pv.legal) {
                if (a.kind == Action.Kind.PLAY && a.card == selectedCard1) {
                    out.add(a);
                }
            }
        }
        return out;
    }

    private Set<Integer> legalSelectableCardIds(FolioSyncSnapshot.PrivateView pv) {
        Set<Integer> ids = new LinkedHashSet<Integer>();
        if (pv == null) return ids;
        ResolverStack.Window win = pv.window();
        if (win == ResolverStack.Window.ARRANGE) return ids;

        if (mode != null) {
            for (Action a : pv.legal) {
                if (a.kind != mode) continue;
                if (isTwoCardMode()) {
                    if (selectedCard1 < 0) {
                        if (a.card >= 0) ids.add(a.card);
                        if (a.other >= 0) ids.add(a.other);
                    } else if (selectedCard2 < 0) {
                        if (a.card == selectedCard1 && a.other >= 0) ids.add(a.other);
                        else if (a.other == selectedCard1 && a.card >= 0) ids.add(a.card);
                    }
                } else if (a.card >= 0) {
                    ids.add(a.card);
                }
            }
            return ids;
        }

        for (Action a : pv.legal) {
            if (win == ResolverStack.Window.PLAY) {
                if (a.kind == Action.Kind.PLAY && a.card >= 0) ids.add(a.card);
            } else if (a.card >= 0) {
                ids.add(a.card);
            }
        }
        return ids;
    }

    private void onHandCardClicked(FolioSyncSnapshot.PrivateView pv, int cardInstance) {
        ResolverStack.Window win = pv.window();
        if (win == null || win == ResolverStack.Window.ARRANGE) return;

        if (mode != null) {
            if (isTwoCardMode()) {
                if (selectedCard1 == cardInstance) {
                    selectedCard1 = selectedCard2;
                    selectedCard2 = -1;
                    clearAndInit();
                    return;
                }
                if (selectedCard2 == cardInstance) {
                    selectedCard2 = -1;
                    clearAndInit();
                    return;
                }
                if (selectedCard1 < 0) {
                    selectedCard1 = cardInstance;
                    clearAndInit();
                    return;
                }
                selectedCard2 = cardInstance;
                List<Action> matches = filteredPendingActions(pv);
                if (matches.size() == 1) {
                    submit(matches.get(0));
                } else {
                    clearAndInit();
                }
                return;
            }
            selectedCard1 = (selectedCard1 == cardInstance) ? -1 : cardInstance;
            List<Action> matches = filteredPendingActions(pv);
            if (selectedCard1 >= 0 && matches.size() == 1) {
                submit(matches.get(0));
            } else {
                clearAndInit();
            }
            return;
        }

        // Default mode: direct response or PLAY card
        List<Action> matches = new ArrayList<Action>();
        for (Action a : pv.legal) {
            if (win == ResolverStack.Window.PLAY) {
                if (a.kind == Action.Kind.PLAY && a.card == cardInstance) matches.add(a);
            } else if (a.card == cardInstance) {
                matches.add(a);
            }
        }
        if (matches.isEmpty()) return;
        if (matches.size() == 1) {
            submit(matches.get(0));
            return;
        }
        selectedCard1 = (selectedCard1 == cardInstance) ? -1 : cardInstance;
        clearAndInit();
    }

    private void onPreviewCardClicked(FolioSyncSnapshot.PrivateView pv, int cardInstance) {
        List<Action> matches = new ArrayList<Action>();
        for (Action a : pv.legal) {
            if (a.kind == Action.Kind.ARRANGE && a.card == cardInstance) {
                matches.add(a);
            }
        }
        if (matches.isEmpty()) return;
        if (matches.size() == 1) {
            submit(matches.get(0));
            return;
        }
        arrangeTakeCard = cardInstance;
        clearAndInit();
    }

    private void onSeatCardClicked(FolioSyncSnapshot.PrivateView pv, int seat) {
        if ((selectableSeatMask & (1 << seat)) == 0) return;
        List<Action> pending = filteredPendingActions(pv);
        List<Action> narrowed = new ArrayList<Action>();
        for (Action a : pending) {
            if (a.target == seat) narrowed.add(a);
        }
        if (narrowed.size() == 1) {
            submit(narrowed.get(0));
        }
    }

    private void submit(Action action) {
        if (action == null) return;
        FolioClient.sendAction(table, action);
        resetSelection();
    }

    private static Action findPass(FolioSyncSnapshot.PrivateView pv) {
        for (Action a : pv.legal) {
            if (a.kind == Action.Kind.PASS) return a;
        }
        return null;
    }

    private String describeAction(Action a, FolioSyncSnapshot.PrivateView pv) {
        String targetStr = a.target >= 0 && a.target < 4
                ? ("#" + (a.target + 1) + " " + FolioClient.seatName(table, client, a.target)) : "";
        switch (a.kind) {
            case PLAY: {
                FolioSyncSnapshot.CardEntry entry = findHandCard(pv, a.card);
                if (entry != null && entry.kindId() != null && entry.kindId().equals(Card.ROD)) {
                    if (a.other < 0) {
                        return Text.translatable("folio.ballsports.opt_rod_hand", targetStr).getString();
                    }
                    String item = findPublicCardName(a.target, a.other);
                    return Text.translatable("folio.ballsports.opt_rod_zone", targetStr, item).getString();
                }
                if (entry != null && entry.kindId() != null && entry.kindId().equals(Card.MILK)) {
                    if (a.option == 1) return Text.translatable("folio.ballsports.opt_milk_charge", targetStr).getString();
                    if (a.option == 2) return Text.translatable("folio.ballsports.opt_milk_vib", targetStr).getString();
                    if (a.option == 3) return Text.translatable("folio.ballsports.opt_milk_coin", targetStr).getString();
                    String st = findPublicCardName(a.target, a.other);
                    return Text.translatable("folio.ballsports.opt_milk_status", targetStr, st).getString();
                }
                return targetStr.isEmpty() ? FolioClient.skillName(a.kind) : targetStr;
            }
            case SUPPLY:
                if (a.option == 1) return Text.translatable("folio.ballsports.opt_supply_1").getString();
                if (a.option == 2 && a.other == 1) return Text.translatable("folio.ballsports.opt_supply_2draw").getString();
                if (a.option == 2) return Text.translatable("folio.ballsports.opt_supply_2heal", targetStr).getString();
                return Text.translatable("folio.ballsports.opt_supply_3").getString();
            case SONIC:
                return Text.translatable(a.card < 0 ? "folio.ballsports.opt_sonic_free" : "folio.ballsports.opt_sonic_card",
                        targetStr, a.option).getString();
            case MOVE: {
                String gear = findPublicCardName(a.option, a.other);
                return Text.translatable("folio.ballsports.opt_move", a.option + 1, gear, a.target + 1).getString();
            }
            case ARRANGE: {
                String firstName = findPreviewCardName(pv, a.other);
                int remCount = Math.max(0, pv.preview.size() - 1);
                if (remCount <= 1) {
                    return Text.translatable(a.option >= 1 ? "folio.ballsports.opt_arrange_top" : "folio.ballsports.opt_arrange_bot",
                            firstName).getString();
                }
                String secondName = findOtherPreviewCardName(pv, a.card, a.other);
                if (a.option == 0) {
                    return Text.translatable("folio.ballsports.opt_arrange_bb", firstName, secondName).getString();
                }
                if (a.option == 1) {
                    return Text.translatable("folio.ballsports.opt_arrange_tb", firstName, secondName).getString();
                }
                return Text.translatable("folio.ballsports.opt_arrange_tt", firstName, secondName).getString();
            }
            case GUARD:
            case HORDE:
            case REVIVE:
            case PUNCH:
                return targetStr.isEmpty() ? FolioClient.skillName(a.kind)
                        : (FolioClient.skillName(a.kind) + " → " + targetStr);
            default:
                return targetStr.isEmpty() ? FolioClient.skillName(a.kind) : targetStr;
        }
    }

    private FolioSyncSnapshot.CardEntry findHandCard(FolioSyncSnapshot.PrivateView pv, int instance) {
        for (FolioSyncSnapshot.CardEntry c : pv.hand) {
            if (c.instance == instance) return c;
        }
        return null;
    }

    private String findPreviewCardName(FolioSyncSnapshot.PrivateView pv, int instance) {
        for (FolioSyncSnapshot.CardEntry c : pv.preview) {
            if (c.instance == instance) return FolioClient.cardName(c.kindIndex);
        }
        return "?";
    }

    private String findOtherPreviewCardName(FolioSyncSnapshot.PrivateView pv, int takeId, int firstId) {
        for (FolioSyncSnapshot.CardEntry c : pv.preview) {
            if (c.instance != takeId && c.instance != firstId) return FolioClient.cardName(c.kindIndex);
        }
        return "?";
    }

    private String findPublicCardName(int seat, int instance) {
        FolioSyncSnapshot.PublicView pub = table.foliosPublic;
        if (pub == null || seat < 0 || seat >= 4) return "?";
        for (FolioSyncSnapshot.CardEntry c : pub.seats[seat].gear) {
            if (c.instance == instance) return FolioClient.cardName(c.kindIndex);
        }
        for (FolioSyncSnapshot.CardEntry c : pub.seats[seat].status) {
            if (c.instance == instance) return FolioClient.cardName(c.kindIndex);
        }
        return "?";
    }

    @Override
    public void tick() {
        exitGuard.observeRelease(sneakDown());
        FolioSyncSnapshot.PrivateView pv = currentPrivate();
        if (table.isRemoved() || table.pause.paused() || !table.playing()
                || AirClient.seated(client) != table || pv == null || !pv.hasWindow()) {
            close();
            return;
        }
        if (revision != table.revision() || windowOrd != pv.windowOrdinal) {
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
        TableTopDownCamera.screenClosed();
    }

    @Override
    public boolean keyReleased(int key, int scan, int mods) {
        exitGuard.observeRelease(sneakDown());
        return super.keyReleased(key, scan, mods);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == 340 || keyCode == 344 || client.options.sneakKey.matchesKey(keyCode, scanCode)) {
            if (exitGuard.press(mountedSeat() >= 0, false)) {
                BallSportsServices.PLATFORM.sendToServer(CardTableBlockEntity.ACTION, buf -> {
                    buf.writeBlockPos(table.getPos());
                    buf.writeInt(table.revision());
                    buf.writeByte(24);
                });
                close();
            }
            return true;
        }
        if (TableTopDownCamera.viewKey(client, keyCode, scanCode)) return true;
        if (TableTopDownCamera.isBoardOverhead(client) && TableTopDownCamera.boardKey(client, keyCode, 1)) {
            return true;
        }
        if (keyCode == 256) {
            if (hasActiveSubSelection() || arrangeTakeCard >= 0) {
                resetSelection();
                clearAndInit();
                return true;
            }
            FolioClient.markDismissed(table, currentPrivate());
            close();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) {
            return true;
        }
        FolioSyncSnapshot.PrivateView pv = currentPrivate();
        if (button == 0 && pv != null) {
            for (int i = previewHits.size() - 1; i >= 0; i--) {
                CardHit hit = previewHits.get(i);
                if (hit.contains(mx, my)) {
                    onPreviewCardClicked(pv, hit.card.instance);
                    return true;
                }
            }
            for (int i = handHits.size() - 1; i >= 0; i--) {
                CardHit hit = handHits.get(i);
                if (hit.contains(mx, my)) {
                    if (hit.legal || hit.selected) {
                        onHandCardClicked(pv, hit.card.instance);
                    }
                    return true;
                }
            }
            int seatHit = FolioHudRenderer.seatHitAt(lastLayout, mx, my);
            if (seatHit >= 0 && (selectableSeatMask & (1 << seatHit)) != 0) {
                onSeatCardClicked(pv, seatHit);
                return true;
            }
        }
        if (button == 1 && (hasActiveSubSelection() || arrangeTakeCard >= 0)) {
            resetSelection();
            clearAndInit();
            return true;
        }
        return button == 0 && !hoveredElement(mx, my).isPresent()
                && TableTopDownCamera.beginDrag(client, table.getPos(), TableTopDownCamera.KIND_CARD, true);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (button == 0) TableTopDownCamera.releaseDrag();
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (button == 0 && TableTopDownCamera.drag(client, dx, dy)) return true;
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        if (TableTopDownCamera.onCardRoundScroll(client, table.getPos(), vertical)) return true;
        return super.mouseScrolled(mx, my, horizontal, vertical);
    }

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        FolioSyncSnapshot.PrivateView pv = currentPrivate();
        lastLayout = FolioHudRenderer.drawShared(client, c, table, true, selectableSeatMask, -1);

        handHits.clear();
        previewHits.clear();
        if (pv != null) {
            if (pv.window() == ResolverStack.Window.ARRANGE) {
                renderArrangePreview(c, pv, mx, my);
            } else {
                renderInteractiveHand(c, pv, mx, my);
            }
        }
        super.render(c, mx, my, delta);
    }

    private void renderArrangePreview(DrawContext c, FolioSyncSnapshot.PrivateView pv, int mx, int my) {
        List<FolioSyncSnapshot.CardEntry> preview = pv.preview;
        if (preview.isEmpty()) return;
        int cardW = 66;
        int cardH = 88;
        int gap = 10;
        int totalW = preview.size() * cardW + (preview.size() - 1) * gap;
        int startX = (width - totalW) / 2;
        int baseY = height - 196;

        int panelW = Math.max(220, totalW + 28);
        int px = (width - panelW) / 2;
        c.fill(px - 1, baseY - 22, px + panelW + 1, baseY + cardH + 12, 0xDFDAA952);
        c.fill(px, baseY - 21, px + panelW, baseY + cardH + 11, 0xEA121A2B);
        String prompt = Text.translatable(arrangeTakeCard < 0
                ? "folio.ballsports.arrange_pick" : "folio.ballsports.arrange_order").getString();
        c.drawCenteredTextWithShadow(textRenderer, prompt, width / 2, baseY - 15, 0xFFFFE1A1);

        for (int i = 0; i < preview.size(); i++) {
            FolioSyncSnapshot.CardEntry card = preview.get(i);
            int x = startX + i * (cardW + gap);
            boolean sel = card.instance == arrangeTakeCard;
            boolean hover = mx >= x && mx < x + cardW && my >= baseY && my < baseY + cardH;
            int y = baseY - (sel || hover ? 6 : 0);
            drawProceduralCard(c, x, y, cardW, cardH, card, true, sel, hover);
            previewHits.add(new CardHit(x, y, cardW, cardH, card, true, sel));
        }
    }

    private void renderInteractiveHand(DrawContext c, FolioSyncSnapshot.PrivateView pv, int mx, int my) {
        List<FolioSyncSnapshot.CardEntry> hand = pv.hand;
        if (hand.isEmpty()) return;
        Set<Integer> legalIds = legalSelectableCardIds(pv);
        int n = hand.size();
        int cardW = 54;
        int cardH = 74;
        int maxRowW = Math.max(220, width - 260);
        int step = n <= 1 ? cardW : Math.min(cardW + 4, Math.max(26, (maxRowW - cardW) / (n - 1)));
        int totalW = cardW + (n - 1) * step;
        int startX = (width - totalW) / 2;
        int baseY = height - cardH - 10;

        int hoveredIdx = -1;
        for (int i = n - 1; i >= 0; i--) {
            int x = startX + i * step;
            int hitW = (i == n - 1) ? cardW : Math.min(cardW, step);
            if (mx >= x && mx < x + hitW && my >= baseY - 10 && my < baseY + cardH) {
                hoveredIdx = i;
                break;
            }
        }

        for (int i = 0; i < n; i++) {
            FolioSyncSnapshot.CardEntry card = hand.get(i);
            int x = startX + i * step;
            boolean legal = legalIds.contains(card.instance);
            boolean sel = card.instance == selectedCard1 || card.instance == selectedCard2;
            boolean hover = i == hoveredIdx;
            int lift = sel ? 10 : (hover && legal ? 7 : 0);
            int y = baseY - lift;
            drawProceduralCard(c, x, y, cardW, cardH, card, legal, sel, hover);
            handHits.add(new CardHit(x, y, (i == n - 1) ? cardW : Math.min(cardW, step), cardH, card, legal, sel));
        }

        // Re-draw hovered card on top when overlapping so full title & ore badge remain readable
        if (hoveredIdx >= 0 && step < cardW) {
            FolioSyncSnapshot.CardEntry card = hand.get(hoveredIdx);
            int x = startX + hoveredIdx * step;
            boolean legal = legalIds.contains(card.instance);
            boolean sel = card.instance == selectedCard1 || card.instance == selectedCard2;
            int y = baseY - (sel ? 10 : legal ? 7 : 0);
            drawProceduralCard(c, x, y, cardW, cardH, card, legal, sel, true);
        }
    }

    private void drawProceduralCard(DrawContext c, int x, int y, int w, int h,
                                    FolioSyncSnapshot.CardEntry card, boolean legal, boolean selected, boolean hover) {
        FolioId kind = card.kindId();
        int oreCol = FolioClient.oreColor(card.ore());
        int fill = FolioClient.cardTint(kind);
        int rim = selected ? 0xFFFFE066 : (legal ? (hover ? 0xFF6CF2B8 : (0xFF000000 | oreCol)) : 0xFF3E4A58);
        int bg = legal || selected ? (0xF2000000 | fill) : 0xCC18202B;

        c.fill(x - 1, y - 1, x + w + 1, y + h + 1, rim);
        c.fill(x, y, x + w, y + h, bg);
        // Top ore bar
        c.fill(x + 1, y + 1, x + w - 1, y + 13, legal || selected ? 0x990D1622 : 0x800B1018);
        String oreTag = "◆" + FolioClient.oreShort(card.ore());
        FolioHudRenderer.drawScaledLine(client, c, oreTag, x + 3, y + 3, w - 6, legal || selected ? oreCol : 0x7A8794);

        // Center card name (up to 2 wrapped lines)
        String name = FolioClient.cardName(card.kindIndex);
        List<net.minecraft.text.OrderedText> lines = textRenderer.wrapLines(Text.literal(name), w - 6);
        int textY = y + 22;
        int shown = Math.min(2, lines.size());
        for (int i = 0; i < shown; i++) {
            c.drawCenteredTextWithShadow(textRenderer, lines.get(i), x + w / 2, textY + i * 11,
                    legal || selected ? 0xFFF5FAFF : 0xFF7B8694);
        }

        // Bottom category strip
        String cat = FolioClient.cardCategoryLabel(kind);
        c.fill(x + 1, y + h - 13, x + w - 1, y + h - 1, 0x880B131E);
        FolioHudRenderer.drawScaledLine(client, c, cat, x + 3, y + h - 10, w - 6,
                legal || selected ? 0xBFD7E8 : 0x62707E);
    }
}
