package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.core.client.TableSeatAccess;
import io.github.hiroaaaa.ballsports.card.BoardHud;
import io.github.hiroaaaa.ballsports.card.CardArmLayout;
import io.github.hiroaaaa.ballsports.card.CardDisplay;
import io.github.hiroaaaa.ballsports.card.CardLayout;
import io.github.hiroaaaa.ballsports.card.CardPointer;
import io.github.hiroaaaa.ballsports.card.CardSeatEntity;
import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import io.github.hiroaaaa.ballsports.card.FolioSyncSnapshot;
import io.github.hiroaaaa.ballsports.card.SeatExitGuard;
import io.github.hiroaaaa.ballsports.core.client.TableTopDownCamera;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.folios.Action;
import io.github.hiroaaaa.ballsports.folios.Card;
import io.github.hiroaaaa.ballsports.folios.MatchConfig;
import io.github.hiroaaaa.ballsports.folios.ResolverStack;
import io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiCrosshairController;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.math.RotationAxis;

/**
 * Interactive Spirit Folios screen covering both:
 * <ul>
 *   <li>Post-start creature draft ({@code SELECTING}) — pick 1 of 2 disjoint starter creatures;</li>
 *   <li>Active turn / response windows — UNO-style first-person curved fan cards + first-person arms,
 *       hover lift/zoom, scroll/click/right-click play, target seat clicking, blank-area left-drag
 *       camera rotation, {@code U} top-down toggle, and {@code M} table settings shortcut.</li>
 * </ul>
 */
public final class FolioActionScreen extends Screen {
    private static final Action.Kind[] ACTIVE_SKILLS = {
        Action.Kind.CHARGE, Action.Kind.BLAST, Action.Kind.DETONATE,
        Action.Kind.SONIC, Action.Kind.STEAL, Action.Kind.MOVE,
        Action.Kind.BREW, Action.Kind.POISON, Action.Kind.TRADE, Action.Kind.SUPPLY
    };
    private static final float CARD_SCALE = CardDisplay.HUD_SCALE;

    private static final class HitBox {
        final int x, y, w, h;
        final int id;

        HitBox(int x, int y, int w, int h, int id) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.id = id;
        }

        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private final CardTableBlockEntity table;
    private final SeatExitGuard exitGuard = new SeatExitGuard();
    private int lastStateSeq = -1;
    private int lastWindowOrd = -99;
    private boolean lastSelecting;
    private Action.Kind mode;
    private int selectedCard1 = -1;
    private int selectedCard2 = -1;
    private int arrangeTakeCard = -1;
    private int fanOffset;
    private int hoveredFanIdx = -1;
    private long hoverLiftStart;
    private BoardHud.Layout lastLayout;
    private final List<HitBox> previewHits = new ArrayList<HitBox>();
    private final List<HitBox> draftHits = new ArrayList<HitBox>();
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
        return TableSeatAccess.current(client) == table ? table.seat(client.player.getUuid()) : -1;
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

    // --- UNO-matched fan layout geometry (shared with FolioHudRenderer) ---
    private int cardW() {
        return FolioHudRenderer.fanCardW(height);
    }

    private int cardH() {
        return FolioHudRenderer.fanCardH(height);
    }

    private int fanBreadth() {
        return FolioHudRenderer.fanBreadth(width);
    }

    private int fanCount(int handSize) {
        return FolioHudRenderer.fanCount(width, height, handSize);
    }

    private int fanSpacing(int count) {
        return FolioHudRenderer.fanSpacing(width, height, count);
    }

    private int fanLeftX(int count) {
        return FolioHudRenderer.fanLeftX(width, height, count);
    }

    private int fanCardY(int idx, int count, boolean selected) {
        return FolioHudRenderer.fanCardY(height, idx, count, true, selected);
    }

    private int actionBarY() {
        // Floats cleanly above the enlarged lifted UNO fan without overlapping hand cards or top header.
        return Math.max(54, height - 48 - cardH() - Math.round(14 * CARD_SCALE) - 22);
    }

    @Override
    protected void init() {
        exitGuard.opened(sneakDown());
        FolioSyncSnapshot.PrivateView pv = currentPrivate();
        if (pv == null || !pv.hasWindow()) {
            close();
            return;
        }
        // Only reset player selection when the actual Folio stateSeq or window transitions
        // (never on unrelated CardTableBlockEntity.revision() bumps!).
        if (lastStateSeq != pv.stateSeq || lastWindowOrd != pv.windowOrdinal || lastSelecting != pv.selecting) {
            lastStateSeq = pv.stateSeq;
            lastWindowOrd = pv.windowOrdinal;
            lastSelecting = pv.selecting;
            resetSelection();
        }
        int maxOff = Math.max(0, pv.hand.size() - fanCount(pv.hand.size()));
        if (fanOffset > maxOff) fanOffset = maxOff;
        buildControls(pv);
    }

    private void buildControls(FolioSyncSnapshot.PrivateView pv) {
        clearChildren();
        selectableSeatMask = 0;
        if (pv.selecting) {
            return;
        }
        ResolverStack.Window win = pv.window();
        if (win == null) return;

        int barY = actionBarY();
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

        // Sub-choice row when a card or skill needs target/secondary disambiguation
        List<Action> pending = filteredPendingActions(pv);
        Action singlePending = null;
        if (hasActiveSubSelection()) {
            for (Action a : pending) {
                if (a.target >= 0 && a.target < 4) {
                    selectableSeatMask |= (1 << a.target);
                }
            }
            boolean needsSecondCard = needsMoreCards(pv);
            if (!needsSecondCard && pending.size() == 1) {
                singlePending = pending.get(0);
            } else if (!needsSecondCard && pending.size() > 1) {
                addOptionRow(pending, subY, pv);
            }
        }

        // Primary dynamic action / skill bar directly above the lifted fan
        List<ButtonWidget> row = new ArrayList<ButtonWidget>();
        if (singlePending != null) {
            final Action confirm = singlePending;
            String playLabel = Text.translatable("folio.ballsports.btn.confirm_play").getString();
            row.add(makeBtn(Text.literal("▶ " + playLabel), () -> submit(confirm, pv.stateSeq)));
        }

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
            for (Action a : pv.legal) {
                if (a.kind == Action.Kind.PASS || a.kind == Action.Kind.PLAY || a.kind == Action.Kind.DISCARD
                        || a.kind == Action.Kind.TELEPORT || a.kind == Action.Kind.OFFER) {
                    continue;
                }
                if (a.kind == Action.Kind.PUNCH && a.card >= 0) {
                    continue;
                }
                final Action direct = a;
                row.add(makeBtn(Text.literal(describeAction(direct, pv)), () -> submit(direct, pv.stateSeq)));
            }
        }

        if (hasActiveSubSelection()) {
            row.add(makeBtn(Text.translatable("folio.ballsports.btn.cancel"), () -> {
                resetSelection();
                clearAndInit();
            }));
        }

        if (pv.hasLegalKind(Action.Kind.PASS)) {
            final Action pass = findPass(pv);
            Text passLabel = Text.translatable(win == ResolverStack.Window.PLAY
                    ? "folio.ballsports.btn.end_turn" : "folio.ballsports.btn.pass");
            row.add(makeBtn(passLabel, () -> submit(pass, pv.stateSeq)));
        }

        placeCenteredRow(row, barY);
    }

    private void addOptionRow(List<Action> actions, int y, FolioSyncSnapshot.PrivateView pv) {
        if (actions.isEmpty()) return;
        int limit = Math.min(8, actions.size());
        List<ButtonWidget> row = new ArrayList<ButtonWidget>(limit);
        for (int i = 0; i < limit; i++) {
            final Action a = actions.get(i);
            row.add(makeBtn(Text.literal(describeAction(a, pv)), () -> submit(a, pv.stateSeq)));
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
        float hudScale = new BoardHud.Layout(width, height).scale;
        int minLeft = Math.max(12, Math.round(154 * hudScale));
        int maxRight = width - 12;
        int availW = Math.max(160, maxRight - minLeft);
        int totalW = 0;
        for (ButtonWidget b : row) totalW += b.getWidth();
        totalW += gap * (row.size() - 1);
        if (totalW > availW) {
            int each = Math.max(42, (availW - gap * (row.size() - 1)) / row.size());
            totalW = 0;
            for (ButtonWidget b : row) {
                b.setWidth(each);
                totalW += each;
            }
            totalW += gap * (row.size() - 1);
        }
        int idealLeft = fanBreadth() / 2 - totalW / 2;
        int cx = Math.max(minLeft, Math.min(maxRight - totalW, idealLeft));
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
        if (all.size() == 1 && !needsMoreCards(pv)) {
            submit(all.get(0), pv.stateSeq);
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
        ResolverStack.Window win = pv.window();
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
                if (win == ResolverStack.Window.PLAY) {
                    if (a.kind == Action.Kind.PLAY && a.card == selectedCard1) out.add(a);
                } else if (a.card == selectedCard1) {
                    out.add(a);
                }
            }
        }
        return out;
    }

    private Set<Integer> legalSelectableCardIds(FolioSyncSnapshot.PrivateView pv) {
        Set<Integer> ids = new LinkedHashSet<Integer>();
        if (pv == null || pv.selecting) return ids;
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
                    submit(matches.get(0), pv.stateSeq);
                } else {
                    clearAndInit();
                }
                return;
            }
            if (selectedCard1 == cardInstance) {
                List<Action> matches = filteredPendingActions(pv);
                if (matches.size() == 1) {
                    submit(matches.get(0), pv.stateSeq);
                    return;
                }
                selectedCard1 = -1;
            } else {
                selectedCard1 = cardInstance;
            }
            clearAndInit();
            return;
        }

        // UNO-style selection: first click lifts & previews card (showing Confirm or Target choices);
        // clicking the already-lifted single-action card a second time (or right-click) immediately plays it!
        List<Action> matches = new ArrayList<Action>();
        for (Action a : pv.legal) {
            if (win == ResolverStack.Window.PLAY) {
                if (a.kind == Action.Kind.PLAY && a.card == cardInstance) matches.add(a);
            } else if (a.card == cardInstance) {
                matches.add(a);
            }
        }
        if (matches.isEmpty()) return;
        if (selectedCard1 == cardInstance && matches.size() == 1) {
            submit(matches.get(0), pv.stateSeq);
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
            submit(matches.get(0), pv.stateSeq);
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
            submit(narrowed.get(0), pv.stateSeq);
        }
    }

    private void submit(Action action, int stateSeq) {
        if (action == null) return;
        FolioClient.sendAction(table, stateSeq, action);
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
        if (lastStateSeq != pv.stateSeq || lastWindowOrd != pv.windowOrdinal || lastSelecting != pv.selecting) {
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
        if (XiangqiCrosshairController.keyOpenMenu != null
                && XiangqiCrosshairController.keyOpenMenu.matchesKey(keyCode, scanCode)) {
            client.setScreen(new CardScreen(table));
            return true;
        }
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

    private int hitFanIndex(FolioSyncSnapshot.PrivateView pv, double mx, double my) {
        if (pv == null || pv.selecting || pv.hand.isEmpty() || pv.window() == ResolverStack.Window.ARRANGE) {
            return -1;
        }
        int n = fanCount(pv.hand.size());
        if (n <= 0) return -1;
        int left = fanLeftX(n);
        int step = fanSpacing(n);
        int cw = cardW();
        return CardPointer.hit(mx, my, n, left, step, cw, idx -> {
            FolioSyncSnapshot.CardEntry entry = pv.hand.get(idx + fanOffset);
            boolean sel = entry.instance == selectedCard1 || entry.instance == selectedCard2;
            return fanCardY(idx, n, sel);
        });
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) {
            return true;
        }
        FolioSyncSnapshot.PrivateView pv = currentPrivate();
        if (pv != null && pv.selecting) {
            if (button == 0) {
                for (int i = draftHits.size() - 1; i >= 0; i--) {
                    HitBox box = draftHits.get(i);
                    if (box.contains(mx, my)) {
                        FolioClient.sendDraft(table, pv.stateSeq, box.id);
                        return true;
                    }
                }
            }
            return button == 0 && !hoveredElement(mx, my).isPresent()
                    && TableTopDownCamera.beginDrag(client, table.getPos(), TableTopDownCamera.KIND_CARD, true);
        }

        if (pv != null) {
            if (button == 1) {
                // UNO right-click shortcut: immediately play selected single-action card, or cancel selection.
                if (hasActiveSubSelection() && !needsMoreCards(pv)) {
                    List<Action> pending = filteredPendingActions(pv);
                    if (pending.size() == 1) {
                        submit(pending.get(0), pv.stateSeq);
                        return true;
                    }
                }
                if (hasActiveSubSelection() || arrangeTakeCard >= 0) {
                    resetSelection();
                    clearAndInit();
                    return true;
                }
                return true;
            }
            if (button == 0) {
                for (int i = previewHits.size() - 1; i >= 0; i--) {
                    HitBox hit = previewHits.get(i);
                    if (hit.contains(mx, my)) {
                        onPreviewCardClicked(pv, hit.id);
                        return true;
                    }
                }
                int fanHit = hitFanIndex(pv, mx, my);
                if (fanHit >= 0 && fanHit + fanOffset < pv.hand.size()) {
                    FolioSyncSnapshot.CardEntry entry = pv.hand.get(fanHit + fanOffset);
                    Set<Integer> legalIds = legalSelectableCardIds(pv);
                    if (legalIds.contains(entry.instance) || entry.instance == selectedCard1 || entry.instance == selectedCard2) {
                        onHandCardClicked(pv, entry.instance);
                    }
                    return true;
                }
                int seatHit = FolioHudRenderer.seatHitAt(lastLayout, mx, my);
                if (seatHit >= 0 && (selectableSeatMask & (1 << seatHit)) != 0) {
                    onSeatCardClicked(pv, seatHit);
                    return true;
                }
            }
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
        FolioSyncSnapshot.PrivateView pv = currentPrivate();
        if (pv != null && !pv.selecting && !pv.hand.isEmpty()
                && mx <= fanBreadth() + 28 && my >= height - 48 - cardH() - 28) {
            int n = fanCount(pv.hand.size());
            if (pv.hand.size() > n) {
                fanOffset = Math.max(0, Math.min(pv.hand.size() - n, fanOffset - (int) Math.signum(vertical) * 2));
                return true;
            }
            // Cycle selection through legal hand cards with the scroll wheel (UNO tactile ergonomics)
            List<Integer> legalOrder = new ArrayList<Integer>();
            Set<Integer> legalIds = legalSelectableCardIds(pv);
            for (FolioSyncSnapshot.CardEntry entry : pv.hand) {
                if (legalIds.contains(entry.instance)) legalOrder.add(entry.instance);
            }
            if (!legalOrder.isEmpty()) {
                int idx = legalOrder.indexOf(selectedCard1);
                int dir = vertical > 0 ? -1 : 1;
                int nextIdx = idx < 0 ? 0 : (idx + dir + legalOrder.size()) % legalOrder.size();
                selectedCard1 = legalOrder.get(nextIdx);
                clearAndInit();
                return true;
            }
        }
        if (TableTopDownCamera.onCardRoundScroll(client, table.getPos(), vertical)) return true;
        return super.mouseScrolled(mx, my, horizontal, vertical);
    }

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        FolioSyncSnapshot.PrivateView pv = currentPrivate();
        lastLayout = FolioHudRenderer.drawShared(client, c, table, true, selectableSeatMask, -1, delta);

        previewHits.clear();
        draftHits.clear();
        FolioSyncSnapshot.CardEntry hoveredCard = null;
        if (pv != null) {
            if (pv.selecting) {
                renderDraftPanel(c, pv, mx, my);
            } else if (pv.window() == ResolverStack.Window.ARRANGE) {
                hoveredCard = renderArrangePreview(c, pv, mx, my);
            } else {
                hoveredCard = renderUnoInteractiveFan(c, pv, mx, my, delta);
            }
        }
        super.render(c, mx, my, delta);
        // Rendered strictly LAST (after right picking arm and buttons) at top Z so it is NEVER occluded.
        if (hoveredCard != null) {
            FolioHudRenderer.drawCardDetailOverlay(client, c, width, height, hoveredCard);
        }
    }

    private void renderDraftPanel(DrawContext c, FolioSyncSnapshot.PrivateView pv, int mx, int my) {
        int count = pv.draftCandidates.length;
        if (count <= 0) return;
        int gap = count >= 4 ? 8 : 12;
        int cardW = Math.min(148, Math.max(96, (width - 42 - (count - 1) * gap) / count));
        int cardH = 146;
        int totalW = count * cardW + (count - 1) * gap;
        int panelW = Math.max(240, totalW + 24);
        int panelH = cardH + 54;
        int px = (width - panelW) / 2;
        int py = Math.max(54, (height - panelH) / 2 + 8);

        c.fill(px - 1, py - 1, px + panelW + 1, py + panelH + 1, 0xE6DAA952);
        c.fill(px, py, px + panelW, py + panelH, 0xEE0F1B26);
        c.fill(px, py, px + panelW, py + 22, 0xFF1A3A3A);
        String title = Text.translatable("folio.ballsports.draft.modal_title_n", count).getString();
        c.drawCenteredTextWithShadow(textRenderer, title, width / 2, py + 7, 0xFFFFE1A1);

        int team = (pv.viewerSeat == 0 || pv.viewerSeat == 3) ? 0 : 1;
        String teamBanner = Text.translatable(team == 0
                ? "folio.ballsports.draft.team_red" : "folio.ballsports.draft.team_blue").getString();
        c.drawCenteredTextWithShadow(textRenderer, teamBanner, width / 2, py + 26,
                team == 0 ? 0xFFFF8686 : 0xFF7CB8FF);

        MatchConfig.Trait[] allTraits = MatchConfig.Trait.values();
        int startX = (width - totalW) / 2;
        int cardY = py + 40;
        for (int i = 0; i < count; i++) {
            int ord = pv.draftCandidates[i];
            if (ord < 0 || ord >= allTraits.length) continue;
            MatchConfig.Trait trait = allTraits[ord];
            boolean taken = (pv.draftTakenMask & (1 << ord)) != 0;
            int cx = startX + i * (cardW + gap);
            boolean hover = !taken && mx >= cx && mx < cx + cardW && my >= cardY && my < cardY + cardH;
            int rim = taken ? 0xAA4A5460 : hover ? 0xFFFFE16B : 0xFF8C7A4C;
            int bg = taken ? 0xD011161C : hover ? 0xF41E3442 : 0xEC14222F;
            c.fill(cx - 1, cardY - 1, cx + cardW + 1, cardY + cardH + 1, rim);
            c.fill(cx, cardY, cx + cardW, cardY + cardH, bg);
            // Header stripe
            c.fill(cx, cardY, cx + cardW, cardY + 24, taken ? 0xFF1A2028 : hover ? 0xFF284B52 : 0xFF1C303D);
            String name = FolioClient.traitName(trait);
            String hp = "♥ " + trait.health;
            int hpW = textRenderer.getWidth(hp);
            FolioHudRenderer.drawScaledLine(client, c, name, cx + 6, cardY + 8, Math.max(24, cardW - hpW - 16),
                    taken ? 0x7A8490 : 0xFFE8A6);
            c.drawTextWithShadow(textRenderer, hp, cx + cardW - hpW - 6, cardY + 8,
                    taken ? 0xFF7A6666 : 0xFFFF7D7D);

            // Role pill
            String role = FolioClient.traitRole(trait);
            c.fill(cx + 5, cardY + 29, cx + cardW - 5, cardY + 43, 0x9910202C);
            FolioHudRenderer.drawScaledLine(client, c, role, cx + 8, cardY + 32, cardW - 16,
                    taken ? 0x6A7880 : 0x83EDCB);

            // Core skill description wrapped cleanly
            String desc = FolioClient.traitDesc(trait);
            float descScale = count >= 4 ? 0.85F : 1.0F;
            int wrapW = Math.max(40, Math.round((cardW - 12) / descScale));
            List<OrderedText> lines = textRenderer.wrapLines(Text.literal(desc), wrapW);
            int maxLines = count >= 4 ? 7 : 6;
            int stepY = count >= 4 ? 10 : 11;
            int shownLines = Math.min(maxLines, lines.size());
            for (int l = 0; l < shownLines; l++) {
                c.getMatrices().push();
                c.getMatrices().translate(cx + 6, cardY + 48 + l * stepY, 0.0F);
                c.getMatrices().scale(descScale, descScale, 1.0F);
                c.drawTextWithShadow(textRenderer, lines.get(l), 0, 0, taken ? 0xFF6B7682 : 0xFFE6F0FA);
                c.getMatrices().pop();
            }

            // Bottom confirm / taken bar
            c.fill(cx + 5, cardY + cardH - 21, cx + cardW - 5, cardY + cardH - 5,
                    taken ? 0xFF472529 : hover ? 0xFF2E7D5C : 0xFF1C473C);
            String pickText = Text.translatable(taken
                    ? "folio.ballsports.draft.taken" : "folio.ballsports.draft.click_pick").getString();
            c.drawCenteredTextWithShadow(textRenderer, textRenderer.trimToWidth(pickText, cardW - 12),
                    cx + cardW / 2, cardY + cardH - 17,
                    taken ? 0xFFFF9A9A : hover ? 0xFFFFFFFF : 0xFFCFE8DE);

            if (!taken) {
                draftHits.add(new HitBox(cx, cardY, cardW, cardH, ord));
            }
        }
    }

    private FolioSyncSnapshot.CardEntry renderArrangePreview(DrawContext c, FolioSyncSnapshot.PrivateView pv, int mx, int my) {
        List<FolioSyncSnapshot.CardEntry> preview = pv.preview;
        if (preview.isEmpty()) return null;
        int cw = 64;
        int ch = 96;
        int gap = 10;
        int totalW = preview.size() * cw + (preview.size() - 1) * gap;
        int startX = (width - totalW) / 2;
        int baseY = Math.max(66, actionBarY() - ch - 30);

        int panelW = Math.max(220, totalW + 28);
        int px = (width - panelW) / 2;
        c.fill(px - 1, baseY - 22, px + panelW + 1, baseY + ch + 12, 0xDFDAA952);
        c.fill(px, baseY - 21, px + panelW, baseY + ch + 11, 0xEA121A2B);
        String prompt = Text.translatable(arrangeTakeCard < 0
                ? "folio.ballsports.arrange_pick" : "folio.ballsports.arrange_order").getString();
        c.drawCenteredTextWithShadow(textRenderer, prompt, width / 2, baseY - 15, 0xFFFFE1A1);

        FolioSyncSnapshot.CardEntry hovered = null;
        for (int i = 0; i < preview.size(); i++) {
            FolioSyncSnapshot.CardEntry card = preview.get(i);
            int x = startX + i * (cw + gap);
            boolean sel = card.instance == arrangeTakeCard;
            boolean hover = mx >= x && mx < x + cw && my >= baseY && my < baseY + ch;
            if (hover) hovered = card;
            int y = baseY - (sel || hover ? 6 : 0);
            FolioHudRenderer.drawFolioCard(client, c, x, y, cw, ch, card, true, sel, hover);
            previewHits.add(new HitBox(x, y, cw, ch, card.instance));
        }
        return hovered;
    }

    private FolioSyncSnapshot.CardEntry renderUnoInteractiveFan(DrawContext c, FolioSyncSnapshot.PrivateView pv,
                                                              int mx, int my, float delta) {
        List<FolioSyncSnapshot.CardEntry> hand = pv.hand;
        int n = fanCount(hand.size());
        if (n <= 0) return null;

        Set<Integer> legalIds = legalSelectableCardIds(pv);
        int cw = cardW();
        int ch = cardH();
        int step = fanSpacing(n);
        int left = fanLeftX(n);

        int h = hitFanIndex(pv, mx, my);
        if (hoveredFanIdx != h) {
            hoveredFanIdx = h;
            hoverLiftStart = System.nanoTime();
        }
        int lift = (int) (8 * CardLayout.smooth((System.nanoTime() - hoverLiftStart) / 95000000.0));

        boolean arms = client.player != null && client.options.getPerspective().isFirstPerson()
                && !client.player.isInvisible() && !TableTopDownCamera.isTopDownOrBlending();
        boolean slim = arms && client.player.getSkinTextures().model().getName().equals("slim");
        double aspect = arms
                ? (double) client.getWindow().getWidth() / Math.max(1, client.getWindow().getHeight())
                : 16.0 / 9.0;

        if (arms) {
            int mid = n / 2;
            int fanCenterX = left + ((n - 1) * step + cw) / 2;
            int fanBottomY = fanCardY(mid, n, false) + ch;
            RoundScreen.drawFirstPersonArm(client, c, true,
                    CardArmLayout.leftArm(width, height, aspect, fanCenterX, fanBottomY, slim), delta);
        }

        for (int i = 0; i < n; i++) {
            FolioSyncSnapshot.CardEntry card = hand.get(i + fanOffset);
            boolean legal = legalIds.contains(card.instance);
            boolean sel = card.instance == selectedCard1 || card.instance == selectedCard2;
            int x = left + i * step;
            int y = fanCardY(i, n, sel) - (i == h ? lift : 0);
            float angle = (2f * i - n + 1) / Math.max(1, n - 1) * 0.085f;
            int pivotX = x + cw / 2;
            int pivotY = y + ch;
            c.getMatrices().push();
            c.getMatrices().translate(pivotX, pivotY, 0.0F);
            c.getMatrices().multiply(RotationAxis.POSITIVE_Z.rotation(i == h ? 0.0F : angle));
            c.getMatrices().translate(-pivotX, -pivotY, 0.0F);
            FolioHudRenderer.drawFolioCard(client, c, x, y, cw, ch, card, legal, sel, i == h);
            c.getMatrices().pop();
        }

        FolioSyncSnapshot.CardEntry hoveredEntry = null;
        if (h >= 0 && h + fanOffset < hand.size()) {
            hoveredEntry = hand.get(h + fanOffset);
            // Re-draw hovered card upright on top when overlapping so title & ore remain crystal clear
            if (step < cw) {
                boolean legal = legalIds.contains(hoveredEntry.instance);
                boolean sel = hoveredEntry.instance == selectedCard1 || hoveredEntry.instance == selectedCard2;
                int x = left + h * step;
                int y = fanCardY(h, n, sel) - lift;
                FolioHudRenderer.drawFolioCard(client, c, x, y, cw, ch, hoveredEntry, legal, sel, true);
            }
        }

        if (arms) {
            int seat = mountedSeat();
            float pick = seat >= 0 ? table.gesture(seat, delta, false) : 0.0F;
            float flick = seat >= 0 ? table.gesture(seat, delta, true) : 0.0F;
            int hx = h >= 0 ? left + h * step : 0;
            int hy = h >= 0 ? fanCardY(h, n, false) - lift : 0;
            RoundScreen.drawFirstPersonArm(client, c, false,
                    CardArmLayout.rightArm(width, height, aspect, mx, my, hx, hy, cw, h >= 0, pick, flick, slim), delta);
        }
        return hoveredEntry;
    }
}
