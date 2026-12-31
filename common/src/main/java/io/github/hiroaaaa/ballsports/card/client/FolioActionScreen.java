package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.card.CardArmLayout;
import io.github.hiroaaaa.ballsports.card.CardDisplay;
import io.github.hiroaaaa.ballsports.card.CardPointer;
import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import io.github.hiroaaaa.ballsports.card.FolioSyncSnapshot;
import io.github.hiroaaaa.ballsports.card.SeatExitGuard;
import io.github.hiroaaaa.ballsports.core.client.TableSeatAccess;
import io.github.hiroaaaa.ballsports.core.client.TableTopDownCamera;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.folios.Action;
import io.github.hiroaaaa.ballsports.folios.Card;
import io.github.hiroaaaa.ballsports.folios.MatchConfig;
import io.github.hiroaaaa.ballsports.folios.ResolverStack;
import io.github.hiroaaaa.ballsports.folios.api.FolioId;
import io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiCrosshairController;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.Vec3d;

/**
 * Phase 3B interactive Spirit Folios screen featuring:
 * <ul>
 *   <li>Creature draft modal with 3B ornate portrait frames &amp; vanilla hearts;</li>
 *   <li>Enlarged (+28%) spring-damped curved hand fan with hover zoom/lift &amp; neighbor parting;</li>
 *   <li>Drag-to-play release zone (for self/gear/AOE cards) and glowing magnetic Bezier aiming
 *       arrow (for targeted cards/skills) snapping to both overhead floating plaques and 3D tabletop
 *       Sanguosha hero cards;</li>
 *   <li>Full click-to-select/click-target compatibility, right-click cancel, blank-area left-drag
 *       camera rotation, {@code U} top-down precision targeting, and top-layer ({@code z = 450})
 *       hover detail popups for hand cards, overhead plaques, and 3D hero/gear/status cards.</li>
 * </ul>
 */
public final class FolioActionScreen extends Screen {
    private static final Action.Kind[] ACTIVE_SKILLS = {
        Action.Kind.XP_ENCHANT,
        Action.Kind.CHARGE, Action.Kind.BLAST, Action.Kind.DETONATE,
        Action.Kind.SONIC, Action.Kind.STEAL, Action.Kind.MOVE,
        Action.Kind.BREW, Action.Kind.POISON, Action.Kind.TRADE, Action.Kind.SUPPLY
    };
    private static final float CARD_SCALE = CardDisplay.HUD_SCALE;
    private static final Identifier HEART_CONTAINER = Identifier.ofVanilla("hud/heart/container");
    private static final Identifier HEART_FULL = Identifier.ofVanilla("hud/heart/full");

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

    private static final class CardSpring {
        float x, y, angle, scale;
        boolean initialized;

        void step(float tx, float ty, float tAngle, float tScale, float alpha) {
            if (!initialized) {
                x = tx;
                y = ty;
                angle = tAngle;
                scale = tScale;
                initialized = true;
                return;
            }
            x += (tx - x) * alpha;
            y += (ty - y) * alpha;
            angle += (tAngle - angle) * alpha;
            scale += (tScale - scale) * alpha;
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
    private int targetFilterSeat = -1;
    private int arrangeTakeCard = -1;
    private int fanOffset;

    // Spring-damped hand state
    private final Map<Integer, CardSpring> springs = new HashMap<Integer, CardSpring>();
    private long lastFrameNanos;

    // Drag-to-play & glowing Bezier arrow state
    private int pressCardId = -1;
    private double pressStartX, pressStartY;
    private double lastMouseX, lastMouseY;
    private float dragVelX;
    private boolean dragActive;
    private int dragCardId = -1;
    private int dragSnappedSeat = -1;

    private FolioHudRenderer.HudState lastHud;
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
        targetFilterSeat = -1;
        arrangeTakeCard = -1;
        cancelDrag();
    }

    private void cancelDrag() {
        pressCardId = -1;
        dragActive = false;
        dragCardId = -1;
        dragSnappedSeat = -1;
        dragVelX = 0.0F;
    }

    // --- Enlarged Phase 3B fan layout geometry (shared with FolioHudRenderer) ---
    private int cardW() {
        return FolioHudRenderer.fanCardW(height);
    }

    private int cardH() {
        return FolioHudRenderer.fanCardH(height);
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

    private int fanTopApprox() {
        return height - 18 - cardH();
    }

    private int actionBarY() {
        return Math.max(54, fanTopApprox() - Math.round(18 * CARD_SCALE) - 22);
    }

    @Override
    protected void init() {
        exitGuard.opened(sneakDown());
        FolioSyncSnapshot.PrivateView pv = currentPrivate();
        if (pv == null || !pv.hasWindow()) {
            close();
            return;
        }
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
        int w = Math.max(54, Math.min(138, textRenderer.getWidth(label) + 14));
        return ButtonWidget.builder(Text.literal(textRenderer.trimToWidth(label.getString(), w - 6)),
                b -> onPress.run()).dimensions(0, 0, w, 18).build();
    }

    private void placeCenteredRow(List<ButtonWidget> row, int y) {
        if (row.isEmpty()) return;
        int gap = 4;
        int minLeft = 12;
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
        int idealLeft = FolioHudRenderer.fanCenterX(width) - totalW / 2;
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

    private List<Action> actionsForCard(FolioSyncSnapshot.PrivateView pv, int cardId) {
        List<Action> out = new ArrayList<Action>();
        if (pv == null || cardId < 0) return out;
        ResolverStack.Window win = pv.window();
        for (Action a : pv.legal) {
            if (mode != null) {
                if (a.kind != mode) continue;
                if (a.card == cardId || (isTwoCardMode() && a.other == cardId)) {
                    out.add(a);
                }
            } else if (win == ResolverStack.Window.PLAY) {
                if (a.kind == Action.Kind.PLAY && a.card == cardId) out.add(a);
            } else if (a.card == cardId) {
                out.add(a);
            }
        }
        return out;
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
                if (targetFilterSeat >= 0 && a.target != targetFilterSeat) continue;
                out.add(a);
            }
            return out;
        }
        if (selectedCard1 >= 0) {
            for (Action a : pv.legal) {
                if (win == ResolverStack.Window.PLAY) {
                    if (a.kind == Action.Kind.PLAY && a.card == selectedCard1) {
                        if (targetFilterSeat < 0 || a.target == targetFilterSeat) out.add(a);
                    }
                } else if (a.card == selectedCard1) {
                    if (targetFilterSeat < 0 || a.target == targetFilterSeat) out.add(a);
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

    /** True when a dragged card has no external seat target (self-buff, gear, AOE TNT, discard, block). */
    private boolean isSelfOrNonTargeted(FolioSyncSnapshot.PrivateView pv, List<Action> actions) {
        if (actions == null || actions.isEmpty()) return true;
        if (actions.size() == 1) {
            Action a = actions.get(0);
            if (a.target < 0 || a.target == pv.viewerSeat) return true;
            if (pv.window() == ResolverStack.Window.DISCARD || pv.window() == ResolverStack.Window.BLOCK
                    || pv.window() == ResolverStack.Window.TELEPORT || pv.window() == ResolverStack.Window.OFFER) {
                return true;
            }
        }
        boolean anyOtherSeat = false;
        for (Action a : actions) {
            if (a.target >= 0 && a.target != pv.viewerSeat) {
                anyOtherSeat = true;
                break;
            }
        }
        return !anyOtherSeat && actions.size() == 1;
    }

    private int targetMaskOf(List<Action> actions) {
        int mask = 0;
        for (Action a : actions) {
            if (a.target >= 0 && a.target < 4) {
                mask |= (1 << a.target);
            }
        }
        return mask;
    }

    private boolean isOffensiveIntent(FolioSyncSnapshot.PrivateView pv, int cardId, Action.Kind activeMode) {
        if (activeMode != null) {
            return activeMode != Action.Kind.BREW && activeMode != Action.Kind.GUARD
                    && activeMode != Action.Kind.SUPPLY && activeMode != Action.Kind.CRAFT
                    && activeMode != Action.Kind.XP_ENCHANT;
        }
        FolioSyncSnapshot.CardEntry entry = findHandCard(pv, cardId);
        if (entry == null || entry.kindId() == null) return true;
        FolioId k = entry.kindId();
        return !k.equals(Card.HEALING) && !k.equals(Card.APPLE) && !k.equals(Card.MILK);
    }

    private void onHandCardClicked(FolioSyncSnapshot.PrivateView pv, int cardInstance) {
        ResolverStack.Window win = pv.window();
        if (win == null || win == ResolverStack.Window.ARRANGE) return;
        targetFilterSeat = -1;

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

        List<Action> matches = actionsForCard(pv, cardInstance);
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

    private void onSeatTargeted(FolioSyncSnapshot.PrivateView pv, int seat) {
        if (seat < 0 || seat >= 4 || (selectableSeatMask & (1 << seat)) == 0) return;
        List<Action> pending = filteredPendingActions(pv);
        List<Action> narrowed = new ArrayList<Action>();
        for (Action a : pending) {
            if (a.target == seat) narrowed.add(a);
        }
        if (narrowed.size() == 1) {
            submit(narrowed.get(0), pv.stateSeq);
        } else if (narrowed.size() > 1) {
            targetFilterSeat = seat;
            clearAndInit();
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
            case XP_ENCHANT:
                return FolioClient.xpEnchantName(a.option);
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
        if (pv == null || instance < 0) return null;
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
        FolioClient.clearAimHighlight();
        TableTopDownCamera.screenClosed();
        cancelDrag();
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
            if (dragActive) {
                cancelDrag();
                return true;
            }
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
            return fanCardY(idx, n, sel) - 10;
        });
    }

    /** Finds a valid target seat under (mx, my) from either overhead floating plaques or 3D tabletop hero/seat zones. */
    private int findTargetSeatAt(double mx, double my, int validMask, float plaquePad) {
        if (validMask == 0) return -1;
        if (lastHud != null) {
            FolioHudRenderer.PlaqueHit pHit = lastHud.plaqueAt(mx, my, plaquePad);
            if (pHit != null && (validMask & (1 << pHit.seat)) != 0) {
                return pHit.seat;
            }
        }
        FolioWorldProjector.TablePick tPick = FolioWorldProjector.pickTableElement(
                client, table, table.foliosPublic, mx, my);
        if (tPick.seat >= 0 && (validMask & (1 << tPick.seat)) != 0) {
            return tPick.seat;
        }
        return -1;
    }

    /** Resolves screen-space magnetic snap destination (overhead plaque center or projected 3D hero card center). */
    private float[] resolveSnapPoint(double mx, double my, int seat, int validMask) {
        if (seat < 0 || (validMask & (1 << seat)) == 0) {
            return new float[] { (float) mx, (float) my };
        }
        // If cursor is directly on the overhead plaque, snap to plaque center
        if (lastHud != null) {
            FolioHudRenderer.PlaqueHit pHit = lastHud.plaqueAt(mx, my, 14.0F);
            if (pHit != null && pHit.seat == seat) {
                return new float[] { pHit.centerX, pHit.centerY };
            }
        }
        // Otherwise snap cleanly to the projected 3D Sanguosha Hero Card center!
        Vec3d heroWorld = FolioWorldProjector.seatHeroCardWorldPos(table, seat);
        FolioWorldProjector.ScreenPos sp = FolioWorldProjector.project(client, heroWorld, width, height);
        if (sp.visible) {
            return new float[] { sp.sx, sp.sy };
        }
        if (lastHud != null) {
            FolioHudRenderer.PlaqueHit fallback = lastHud.plaqueForSeat(seat);
            if (fallback != null) {
                return new float[] { fallback.centerX, fallback.centerY };
            }
        }
        return new float[] { (float) mx, (float) my };
    }

    private boolean isInReleaseZone(double mx, double my) {
        int thresholdY = fanTopApprox() - 14;
        return my < thresholdY && my > 48 && mx > width * 0.14 && mx < width * 0.86;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        lastMouseX = mx;
        lastMouseY = my;
        if (super.mouseClicked(mx, my, button)) {
            cancelDrag();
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
                if (dragActive) {
                    cancelDrag();
                    return true;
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
                        // Arm press: quick click triggers click-flow; moving >6px smoothly initiates drag-to-play / Bezier arrow!
                        pressCardId = entry.instance;
                        pressStartX = mx;
                        pressStartY = my;
                        dragActive = false;
                        dragCardId = -1;
                        return true;
                    }
                    return true;
                }
                // Click on overhead floating plaque OR 3D tabletop hero card / personal zone to target
                if (selectableSeatMask != 0) {
                    int targetSeat = findTargetSeatAt(mx, my, selectableSeatMask, 4.0F);
                    if (targetSeat >= 0) {
                        onSeatTargeted(pv, targetSeat);
                        return true;
                    }
                }
                // Click on illuminated release area when a single non-targeted card is lifted
                if (selectedCard1 >= 0 && mode == null && isInReleaseZone(mx, my)) {
                    List<Action> pending = filteredPendingActions(pv);
                    if (pending.size() == 1 && isSelfOrNonTargeted(pv, pending)) {
                        submit(pending.get(0), pv.stateSeq);
                        return true;
                    }
                }
            }
        }
        return button == 0 && !hoveredElement(mx, my).isPresent()
                && TableTopDownCamera.beginDrag(client, table.getPos(), TableTopDownCamera.KIND_CARD, true);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        dragVelX = MathHelper.clamp((float) dx, -18.0F, 18.0F);
        lastMouseX = mx;
        lastMouseY = my;
        if (button == 0 && pressCardId >= 0) {
            if (!dragActive && Math.hypot(mx - pressStartX, my - pressStartY) > 6.0D) {
                FolioSyncSnapshot.PrivateView pv = currentPrivate();
                if (pv != null && !pv.selecting && mode == null && !actionsForCard(pv, pressCardId).isEmpty()) {
                    dragActive = true;
                    dragCardId = pressCardId;
                    selectedCard1 = -1;
                    targetFilterSeat = -1;
                }
            }
            return true;
        }
        if (button == 0 && TableTopDownCamera.drag(client, dx, dy)) return true;
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        lastMouseX = mx;
        lastMouseY = my;
        if (button == 0) {
            TableTopDownCamera.releaseDrag();
            FolioSyncSnapshot.PrivateView pv = currentPrivate();
            if (dragActive && dragCardId >= 0 && pv != null) {
                int cardId = dragCardId;
                List<Action> actions = actionsForCard(pv, cardId);
                boolean selfOrAoe = isSelfOrNonTargeted(pv, actions);
                cancelDrag();
                if (selfOrAoe) {
                    if (isInReleaseZone(mx, my) && actions.size() == 1) {
                        submit(actions.get(0), pv.stateSeq);
                    }
                } else {
                    int validMask = targetMaskOf(actions);
                    int snapped = findTargetSeatAt(mx, my, validMask, 14.0F);
                    if (snapped >= 0) {
                        List<Action> narrowed = new ArrayList<Action>();
                        for (Action a : actions) {
                            if (a.target == snapped) narrowed.add(a);
                        }
                        if (narrowed.size() == 1) {
                            submit(narrowed.get(0), pv.stateSeq);
                        } else if (narrowed.size() > 1) {
                            selectedCard1 = cardId;
                            targetFilterSeat = snapped;
                            clearAndInit();
                        }
                    }
                }
                return true;
            }
            if (pressCardId >= 0 && pv != null) {
                int clicked = pressCardId;
                cancelDrag();
                onHandCardClicked(pv, clicked);
                return true;
            }
            cancelDrag();
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        FolioSyncSnapshot.PrivateView pv = currentPrivate();
        if (pv != null && !pv.selecting && !pv.hand.isEmpty() && my >= fanTopApprox() - 28) {
            int n = fanCount(pv.hand.size());
            if (pv.hand.size() > n) {
                fanOffset = Math.max(0, Math.min(pv.hand.size() - n, fanOffset - (int) Math.signum(vertical) * 2));
                return true;
            }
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
                targetFilterSeat = -1;
                clearAndInit();
                return true;
            }
        }
        if (TableTopDownCamera.onCardRoundScroll(client, table.getPos(), vertical)) return true;
        return super.mouseScrolled(mx, my, horizontal, vertical);
    }

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        lastMouseX = mx;
        lastMouseY = my;
        long nowNanos = System.nanoTime();
        float dt = lastFrameNanos == 0L ? 0.016F
                : MathHelper.clamp((float) ((nowNanos - lastFrameNanos) * 1.0e-9D), 0.001F, 0.05F);
        lastFrameNanos = nowNanos;
        dragVelX *= (float) Math.exp(-dt * 12.0D);

        FolioSyncSnapshot.PrivateView pv = currentPrivate();
        FolioSyncSnapshot.PublicView pub = table.foliosPublic;

        // Compute active target highlight state (either from drag or click selection)
        int activeTargetMask = selectableSeatMask;
        boolean activeOffensive = isOffensiveIntent(pv, selectedCard1, mode);
        boolean dragIsTargeted = false;
        boolean dragIsSelfAoe = false;
        List<Action> dragActions = null;
        if (dragActive && dragCardId >= 0 && pv != null) {
            dragActions = actionsForCard(pv, dragCardId);
            dragIsSelfAoe = isSelfOrNonTargeted(pv, dragActions);
            dragIsTargeted = !dragIsSelfAoe && !dragActions.isEmpty();
            if (dragIsTargeted) {
                activeTargetMask = targetMaskOf(dragActions);
                activeOffensive = isOffensiveIntent(pv, dragCardId, null);
            } else {
                activeTargetMask = 0;
            }
        }

        // Pre-probe hovered plaque & 3D table element for synchronized 2D + 3D highlight & hover detail
        FolioHudRenderer.PlaqueHit hoveredPlaque = lastHud == null ? null : lastHud.plaqueAt(mx, my, 0.0F);
        FolioWorldProjector.TablePick tablePick = (pv != null && !pv.selecting)
                ? FolioWorldProjector.pickTableElement(client, table, pub, mx, my)
                : FolioWorldProjector.TablePick.NONE;

        int hoveredSeat = hoveredPlaque != null ? hoveredPlaque.seat : tablePick.seat;
        dragSnappedSeat = dragIsTargeted ? findTargetSeatAt(mx, my, activeTargetMask, 14.0F) : -1;

        FolioClient.updateAimHighlight(table.getPos(), activeTargetMask, activeOffensive,
                dragSnappedSeat, hoveredSeat);

        // Draw shared HUD (streamlined top header, event feed, overhead MC-heart plaques, self capsule, key hints)
        lastHud = FolioHudRenderer.drawShared(client, c, table, true,
                activeTargetMask, dragSnappedSeat, activeOffensive, hoveredSeat, delta);

        previewHits.clear();
        draftHits.clear();
        FolioSyncSnapshot.CardEntry hoveredCard = null;

        if (pv != null) {
            if (pv.selecting) {
                renderDraftPanel(c, pv, mx, my);
            } else if (pv.window() == ResolverStack.Window.ARRANGE) {
                hoveredCard = renderArrangePreview(c, pv, mx, my);
            } else {
                // Soft center release zone halo when dragging a self/gear/AOE card (or lifting one)
                boolean showReleaseZone = (dragActive && dragIsSelfAoe)
                        || (!dragActive && selectedCard1 >= 0 && mode == null
                            && isSelfOrNonTargeted(pv, filteredPendingActions(pv))
                            && filteredPendingActions(pv).size() == 1);
                if (showReleaseZone) {
                    renderReleaseZone(c, mx, my, dragActive && isInReleaseZone(mx, my));
                }

                hoveredCard = renderSpringFan(c, pv, mx, my, delta, dt, dragIsTargeted, dragIsSelfAoe);

                // Glowing Bezier aiming arrow for dragged targeted cards
                if (dragActive && dragIsTargeted && my < fanTopApprox() + 8) {
                    renderDockedDragAndBezier(c, pv, mx, my, activeTargetMask, activeOffensive);
                }
            }
        }

        super.render(c, mx, my, delta);

        // Top-layer bottom-right detail overlay (z = 450, strictly above right picking arm & widgets)
        if (!dragActive) {
            if (hoveredCard != null) {
                FolioHudRenderer.drawCardDetailOverlay(client, c, width, height, hoveredCard);
            } else if (tablePick.card != null) {
                FolioHudRenderer.drawCardDetailOverlay(client, c, width, height, tablePick.card);
            } else if (hoveredSeat >= 0 && pub != null && !pub.selecting) {
                FolioHudRenderer.drawCreatureDetailOverlay(client, c, width, height, table, pub, hoveredSeat);
            }
        }
    }

    private void renderReleaseZone(DrawContext c, int mx, int my, boolean activeHover) {
        int rw = Math.min(200, Math.max(126, width / 3));
        int rh = 34;
        int rx = width / 2 - rw / 2;
        int ry = Math.max(54, actionBarY() - rh - 18);
        double pulse = 0.5D + 0.5D * Math.sin(System.nanoTime() * 6.0e-9D);
        int edge = activeHover ? 0xFF7EFFC4 : FolioHudRenderer.blendRgb(0x3CA882, 0x8EF7CC, pulse) | 0xDD000000;
        int fill = activeHover ? 0x881A5C48 : 0x55122830;
        c.fill(rx - 1, ry - 1, rx + rw + 1, ry + rh + 1, edge);
        c.fill(rx, ry, rx + rw, ry + rh, fill);
        String msg = Text.translatable(activeHover
                ? "folio.ballsports.drag.release_now" : "folio.ballsports.drag.release_zone").getString();
        c.drawCenteredTextWithShadow(textRenderer, msg, rx + rw / 2, ry + rh / 2 - 4,
                activeHover ? 0xFFFFFFFF : 0xFFCFFFE6);
    }

    private void renderDockedDragAndBezier(DrawContext c, FolioSyncSnapshot.PrivateView pv,
                                           int mx, int my, int validMask, boolean offensive) {
        FolioSyncSnapshot.CardEntry dragged = findHandCard(pv, dragCardId);
        if (dragged == null) return;
        int cw = cardW();
        int ch = cardH();
        float dockScale = 1.12F;
        int dw = Math.round(cw * dockScale);
        int dh = Math.round(ch * dockScale);
        int dockX = width / 2 - dw / 2;
        int dockY = height - dh - 14;

        // Flush & lift above fan / arms
        c.draw();
        c.getMatrices().push();
        c.getMatrices().translate(0.0F, 0.0F, 260.0F);
        FolioHudRenderer.drawFolioCard(client, c, dockX, dockY, dw, dh, dragged, true, true, true);

        float startX = dockX + dw * 0.5F;
        float startY = dockY + 4.0F;
        float[] end = resolveSnapPoint(mx, my, dragSnappedSeat, validMask);
        drawGlowingBezierArrow(c, startX, startY, end[0], end[1], offensive, dragSnappedSeat >= 0);
        c.getMatrices().pop();
    }

    /** Renders a glowing quadratic Bezier aiming curve with flowing light orbs &amp; directional arrowhead. */
    private void drawGlowingBezierArrow(DrawContext c, float x0, float y0, float x2, float y2,
                                        boolean offensive, boolean snapped) {
        float dist = (float) Math.hypot(x2 - x0, y2 - y0);
        float x1 = (x0 + x2) * 0.5F;
        float y1 = Math.min(y0, y2) - Math.min(115.0F, 48.0F + dist * 0.16F);

        int outerRgb = offensive ? (snapped ? 0xFF5638 : 0xE64238) : (snapped ? 0x52FFAE : 0x36C88C);
        int coreRgb = offensive ? 0xFFE484 : 0xC6FFE8;
        int steps = 28;

        float prevX = x0;
        float prevY = y0;
        for (int i = 1; i <= steps; i++) {
            float t = i / (float) steps;
            float u = 1.0F - t;
            float px = u * u * x0 + 2.0F * u * t * x1 + t * t * x2;
            float py = u * u * y0 + 2.0F * u * t * y1 + t * t * y2;
            int radOuter = snapped ? 4 : 3;
            int radCore = snapped ? 2 : 1;
            int ix = Math.round(px);
            int iy = Math.round(py);
            c.fill(ix - radOuter, iy - radOuter, ix + radOuter, iy + radOuter, 0x88000000 | outerRgb);
            c.fill(ix - radCore, iy - radCore, ix + radCore, iy + radCore, 0xFF000000 | coreRgb);
            if (i == steps - 1) {
                prevX = px;
                prevY = py;
            }
        }

        // Animated flowing energy orbs marching from card tip to target
        float phase = (float) ((System.nanoTime() * 1.4e-9D) % 1.0D);
        int orbs = 6;
        for (int k = 0; k < orbs; k++) {
            float t = (k / (float) orbs + phase) % 1.0F;
            float u = 1.0F - t;
            float ox = u * u * x0 + 2.0F * u * t * x1 + t * t * x2;
            float oy = u * u * y0 + 2.0F * u * t * y1 + t * t * y2;
            int r = snapped ? 4 : 3;
            int ix = Math.round(ox);
            int iy = Math.round(oy);
            c.fill(ix - r - 1, iy - r - 1, ix + r + 1, iy + r + 1, 0x99000000 | outerRgb);
            c.fill(ix - r + 1, iy - r + 1, ix + r - 1, iy + r - 1, 0xFFFFFFFF);
        }

        // Directional arrowhead aligned with end tangent
        float angle = (float) Math.atan2(y2 - prevY, x2 - prevX);
        c.getMatrices().push();
        c.getMatrices().translate(x2, y2, 0.0F);
        c.getMatrices().multiply(RotationAxis.POSITIVE_Z.rotation(angle));
        int headLen = snapped ? 13 : 11;
        for (int s = 0; s <= headLen; s++) {
            int halfW = Math.max(1, (s * 7) / headLen);
            c.fill(-s - 1, -halfW - 1, -s + 1, halfW + 1, 0xCC000000 | outerRgb);
            if (s < headLen - 2) {
                int innerW = Math.max(0, halfW - 2);
                c.fill(-s, -innerW, -s + 1, innerW + 1, 0xFF000000 | coreRgb);
            }
        }
        c.getMatrices().pop();

        // Pulsing lock-on reticle when magnetically snapped onto a valid target
        if (snapped) {
            double pulse = 0.5D + 0.5D * Math.sin(System.nanoTime() * 10.0e-9D);
            int r = 11 + (int) Math.round(pulse * 4.0D);
            int cx = Math.round(x2);
            int cy = Math.round(y2);
            int ringCol = 0xEE000000 | coreRgb;
            c.fill(cx - r, cy - r, cx + r, cy - r + 2, ringCol);
            c.fill(cx - r, cy + r - 2, cx + r, cy + r, ringCol);
            c.fill(cx - r, cy - r, cx - r + 2, cy + r, ringCol);
            c.fill(cx + r - 2, cy - r, cx + r, cy + r, ringCol);
        }
    }

    private void renderDraftPanel(DrawContext c, FolioSyncSnapshot.PrivateView pv, int mx, int my) {
        int count = pv.draftCandidates.length;
        if (count <= 0) return;
        int gap = count >= 4 ? 8 : 12;
        int cardW = Math.min(152, Math.max(100, (width - 42 - (count - 1) * gap) / count));
        int cardH = 166;
        int totalW = count * cardW + (count - 1) * gap;
        int panelW = Math.max(248, totalW + 24);
        int panelH = cardH + 54;
        int px = (width - panelW) / 2;
        int py = Math.max(50, (height - panelH) / 2 + 6);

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
            int rim = taken ? 0xAA4A5460 : hover ? 0xFFFFE16B : 0xFF9C8448;
            int bg = taken ? 0xD011161C : hover ? 0xF41E3442 : 0xEC14222F;
            c.fill(cx - 1, cardY - 1, cx + cardW + 1, cardY + cardH + 1, rim);
            c.fill(cx, cardY, cx + cardW, cardY + cardH, bg);

            // Top band: 3B creature portrait thumbnail + name + MC vanilla hearts + role
            int portW = 30;
            int portH = 45;
            Identifier portrait = FolioCardTextures.creature(trait, team);
            c.drawTexture(portrait, cx + 6, cardY + 6, portW, portH, 0, 0,
                    FolioCardTextures.TEX_W, FolioCardTextures.TEX_H,
                    FolioCardTextures.TEX_W, FolioCardTextures.TEX_H);
            if (taken) {
                c.fill(cx + 6, cardY + 6, cx + 6 + portW, cardY + 6 + portH, 0x990A0D12);
            }

            int tx = cx + 41;
            int tw = cardW - 46;
            FolioHudRenderer.drawScaledLine(client, c, FolioClient.traitName(trait), tx, cardY + 8, tw,
                    taken ? 0x7A8490 : 0xFFE8A6);
            // Vanilla hearts for creature max HP
            int hp = Math.max(1, Math.min(6, trait.health));
            int hStep = hp >= 5 ? 8 : 9;
            for (int h = 0; h < hp; h++) {
                c.getMatrices().push();
                c.getMatrices().translate(tx + h * hStep, cardY + 21, 0.0F);
                c.getMatrices().scale(0.85F, 0.85F, 1.0F);
                c.drawGuiTexture(HEART_CONTAINER, 0, 0, 9, 9);
                if (!taken) c.drawGuiTexture(HEART_FULL, 0, 0, 9, 9);
                c.getMatrices().pop();
            }
            String role = FolioClient.traitRole(trait);
            FolioHudRenderer.drawScaledLine(client, c, role, tx, cardY + 36, tw,
                    taken ? 0x6A7880 : 0x83EDCB);

            c.fill(cx + 6, cardY + 55, cx + cardW - 6, cardY + 56, 0x66DAA952);

            String desc = FolioClient.traitDesc(trait);
            float descScale = count >= 4 ? 0.82F : 0.92F;
            int wrapW = Math.max(40, Math.round((cardW - 12) / descScale));
            List<OrderedText> lines = textRenderer.wrapLines(Text.literal(desc), wrapW);
            int maxLines = 7;
            int stepY = 10;
            int shownLines = Math.min(maxLines, lines.size());
            for (int l = 0; l < shownLines; l++) {
                c.getMatrices().push();
                c.getMatrices().translate(cx + 6, cardY + 60 + l * stepY, 0.0F);
                c.getMatrices().scale(descScale, descScale, 1.0F);
                c.drawTextWithShadow(textRenderer, lines.get(l), 0, 0, taken ? 0xFF6B7682 : 0xFFE6F0FA);
                c.getMatrices().pop();
            }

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
        int cw = 72;
        int ch = 108;
        int gap = 12;
        int totalW = preview.size() * cw + (preview.size() - 1) * gap;
        int startX = (width - totalW) / 2;
        int baseY = Math.max(66, actionBarY() - ch - 26);

        int panelW = Math.max(240, totalW + 28);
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
            int y = baseY - (sel || hover ? 8 : 0);
            FolioHudRenderer.drawFolioCard(client, c, x, y, cw, ch, card, true, sel, hover);
            previewHits.add(new HitBox(x, y, cw, ch, card.instance));
        }
        return hovered;
    }

    private FolioSyncSnapshot.CardEntry renderSpringFan(DrawContext c, FolioSyncSnapshot.PrivateView pv,
                                                        int mx, int my, float delta, float dt,
                                                        boolean dragIsTargeted, boolean dragIsSelfAoe) {
        List<FolioSyncSnapshot.CardEntry> hand = pv.hand;
        int n = fanCount(hand.size());
        if (n <= 0) return null;

        Set<Integer> legalIds = legalSelectableCardIds(pv);
        int cw = cardW();
        int ch = cardH();
        int step = fanSpacing(n);
        int left = fanLeftX(n);
        float alpha = 1.0F - (float) Math.exp(-dt * 18.0D);

        int h = dragActive ? -1 : hitFanIndex(pv, mx, my);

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

        // Update spring targets & draw non-hovered cards first
        for (int i = 0; i < n; i++) {
            FolioSyncSnapshot.CardEntry card = hand.get(i + fanOffset);
            boolean isDragged = dragActive && card.instance == dragCardId;
            boolean legal = legalIds.contains(card.instance);
            boolean sel = card.instance == selectedCard1 || card.instance == selectedCard2;

            float tx = left + i * step;
            float ty = fanCardY(i, n, sel);
            float tAngle = (2.0F * i - n + 1) / Math.max(1, n - 1) * 0.080F;
            float tScale = 1.0F;

            if (h >= 0) {
                if (i == h) {
                    ty -= 18.0F;
                    tAngle = 0.0F;
                    tScale = 1.18F;
                } else {
                    // Subtle neighbor parting away from hovered card to eliminate misclicks
                    int dist = Math.abs(i - h);
                    if (dist <= 2) {
                        float push = (14.0F / (1.0F + 0.65F * (dist - 1)));
                        tx += i < h ? -push : push;
                    }
                }
            }

            if (isDragged && dragIsSelfAoe) {
                tx = mx - cw * 0.5F;
                ty = my - ch * 0.5F;
                tAngle = MathHelper.clamp(dragVelX * 0.018F, -0.22F, 0.22F);
                tScale = 1.10F;
            }

            CardSpring sp = springs.get(card.instance);
            if (sp == null) {
                sp = new CardSpring();
                springs.put(card.instance, sp);
            }
            sp.step(tx, ty, tAngle, tScale, isDragged && dragIsSelfAoe ? Math.min(1.0F, alpha * 1.4F) : alpha);

            // Skip hovered card and dragged card from base pass so they draw strictly foreground
            if (i == h || isDragged) {
                continue;
            }
            drawSprungCard(c, sp, cw, ch, card, legal, sel, false);
        }

        // Foreground pass for hovered card (smoothly enlarged upright above neighbors)
        FolioSyncSnapshot.CardEntry hoveredEntry = null;
        if (h >= 0 && h + fanOffset < hand.size()) {
            hoveredEntry = hand.get(h + fanOffset);
            CardSpring sp = springs.get(hoveredEntry.instance);
            if (sp != null) {
                boolean legal = legalIds.contains(hoveredEntry.instance);
                boolean sel = hoveredEntry.instance == selectedCard1 || hoveredEntry.instance == selectedCard2;
                c.getMatrices().push();
                c.getMatrices().translate(0.0F, 0.0F, 120.0F);
                drawSprungCard(c, sp, cw, ch, hoveredEntry, legal, sel, true);
                c.getMatrices().pop();
            }
        }

        // Foreground pass for dragged self/AOE card following cursor
        if (dragActive && dragIsSelfAoe) {
            FolioSyncSnapshot.CardEntry dragged = findHandCard(pv, dragCardId);
            CardSpring sp = dragged == null ? null : springs.get(dragged.instance);
            if (dragged != null && sp != null) {
                c.getMatrices().push();
                c.getMatrices().translate(0.0F, 0.0F, 240.0F);
                drawSprungCard(c, sp, cw, ch, dragged, true, true, true);
                c.getMatrices().pop();
            }
        }

        if (arms) {
            int seat = mountedSeat();
            float pick = seat >= 0 ? table.gesture(seat, delta, false) : 0.0F;
            float flick = seat >= 0 ? table.gesture(seat, delta, true) : 0.0F;
            int hx = h >= 0 ? left + h * step : 0;
            int hy = h >= 0 ? fanCardY(h, n, false) - 16 : 0;
            RoundScreen.drawFirstPersonArm(client, c, false,
                    CardArmLayout.rightArm(width, height, aspect, mx, my, hx, hy, cw, h >= 0, pick, flick, slim), delta);
        }
        return hoveredEntry;
    }

    private void drawSprungCard(DrawContext c, CardSpring sp, int cw, int ch,
                                FolioSyncSnapshot.CardEntry card,
                                boolean legal, boolean sel, boolean hover) {
        float pivotX = sp.x + cw * 0.5F;
        float pivotY = sp.y + ch;
        c.getMatrices().push();
        c.getMatrices().translate(pivotX, pivotY, 0.0F);
        c.getMatrices().multiply(RotationAxis.POSITIVE_Z.rotation(sp.angle));
        c.getMatrices().scale(sp.scale, sp.scale, 1.0F);
        c.getMatrices().translate(-cw * 0.5F, -ch, 0.0F);
        FolioHudRenderer.drawFolioCard(client, c, 0, 0, cw, ch, card, legal, sel, hover);
        c.getMatrices().pop();
    }
}
