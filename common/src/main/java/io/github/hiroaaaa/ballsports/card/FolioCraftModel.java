package io.github.hiroaaaa.ballsports.card;

import io.github.hiroaaaa.ballsports.folios.Action;
import io.github.hiroaaaa.ballsports.folios.Card;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Pure Java 8 state machine and recipe resolver for the Spirit Folios workbench craft modal.
 *
 * <p>Holds the two client-side material slots during the visual crafting phase ({@link Phase#PANEL})
 * and the confirmed pair during target selection ({@link Phase#TARGETING}). Never mutates server
 * state until {@link #resolveTarget(FolioSyncSnapshot.PrivateView, int)} yields a single atomic
 * server-legal {@link Action.Kind#CRAFT} action; {@link #cancel()} is always lossless.</p>
 */
public final class FolioCraftModel {
    public enum Phase {
        CLOSED,
        PANEL,
        TARGETING
    }

    private Phase phase = Phase.CLOSED;
    private int slot1 = -1;
    private int slot2 = -1;

    public Phase phase() {
        return phase;
    }

    public boolean isOpen() {
        return phase != Phase.CLOSED;
    }

    public boolean isPanelOpen() {
        return phase == Phase.PANEL;
    }

    public boolean isTargeting() {
        return phase == Phase.TARGETING;
    }

    public int slot1() {
        return slot1;
    }

    public int slot2() {
        return slot2;
    }

    public int slotCard(int slotIndex) {
        if (slotIndex == 0) return slot1;
        if (slotIndex == 1) return slot2;
        return -1;
    }

    public boolean containsCard(int cardId) {
        return cardId >= 0 && (slot1 == cardId || slot2 == cardId);
    }

    public int slotOf(int cardId) {
        if (cardId < 0) return -1;
        if (slot1 == cardId) return 0;
        if (slot2 == cardId) return 1;
        return -1;
    }

    public boolean isBothFilled() {
        return slot1 >= 0 && slot2 >= 0;
    }

    public boolean hasExactlyOneFilled() {
        return (slot1 >= 0) ^ (slot2 >= 0);
    }

    public int singleFilledCard() {
        if (slot1 >= 0 && slot2 < 0) return slot1;
        if (slot2 >= 0 && slot1 < 0) return slot2;
        return -1;
    }

    public void open() {
        phase = Phase.PANEL;
        slot1 = -1;
        slot2 = -1;
    }

    /** Lossless reset returning any slotted cards to hand without sending any server action. */
    public void cancel() {
        phase = Phase.CLOSED;
        slot1 = -1;
        slot2 = -1;
    }

    /** Keeps slotted card IDs synchronized with the authoritative private view. */
    public void sanitize(FolioSyncSnapshot.PrivateView pv) {
        if (phase == Phase.CLOSED) return;
        if (pv == null || pv.selecting || !pv.hasLegalKind(Action.Kind.CRAFT)) {
            cancel();
            return;
        }
        if (slot1 >= 0 && findHandCard(pv, slot1) == null) {
            slot1 = -1;
        }
        if (slot2 >= 0 && findHandCard(pv, slot2) == null) {
            slot2 = -1;
        }
        if (phase == Phase.TARGETING && previewOre(pv) == null) {
            cancel();
        }
    }

    /**
     * Places a hand card into slot 0 or slot 1 during {@link Phase#PANEL}.
     * Any hand card is accepted so players can visually see invalid-pair feedback before confirming.
     */
    public boolean putCard(FolioSyncSnapshot.PrivateView pv, int slotIndex, int cardId) {
        if (phase != Phase.PANEL || (slotIndex != 0 && slotIndex != 1) || pv == null || cardId < 0) {
            return false;
        }
        if (findHandCard(pv, cardId) == null) {
            return false;
        }
        if (slotIndex == 0) {
            if (slot2 == cardId) {
                slot2 = slot1;
            }
            slot1 = cardId;
        } else {
            if (slot1 == cardId) {
                slot1 = slot2;
            }
            slot2 = cardId;
        }
        return true;
    }

    /** Places a hand card into the first empty slot (0 before 1), returning true if placed. */
    public boolean putCardAuto(FolioSyncSnapshot.PrivateView pv, int cardId) {
        if (phase != Phase.PANEL || containsCard(cardId)) {
            return false;
        }
        if (slot1 < 0) return putCard(pv, 0, cardId);
        if (slot2 < 0) return putCard(pv, 1, cardId);
        return false;
    }

    /** Removes and returns the card ID from slot 0 or slot 1 (-1 if empty). */
    public int removeSlot(int slotIndex) {
        if (phase != Phase.PANEL) return -1;
        if (slotIndex == 0) {
            int old = slot1;
            slot1 = -1;
            return old;
        }
        if (slotIndex == 1) {
            int old = slot2;
            slot2 = -1;
            return old;
        }
        return -1;
    }

    /**
     * Returns all legal {@link Action.Kind#CRAFT} actions matching the current pair {@code {slot1, slot2}}
     * (order-independent). Empty if either slot is empty or the pair cannot legally craft.
     */
    public List<Action> matchingActions(FolioSyncSnapshot.PrivateView pv) {
        if (pv == null || slot1 < 0 || slot2 < 0 || slot1 == slot2) {
            return Collections.<Action>emptyList();
        }
        List<Action> out = new ArrayList<Action>(4);
        for (int i = 0; i < pv.legal.size(); i++) {
            Action a = pv.legal.get(i);
            if (a.kind != Action.Kind.CRAFT) continue;
            if ((a.card == slot1 && a.other == slot2) || (a.card == slot2 && a.other == slot1)) {
                out.add(a);
            }
        }
        return out;
    }

    /** Returns the crafted ore if the two slotted cards form a server-legal craft recipe, else {@code null}. */
    public Card.Ore previewOre(FolioSyncSnapshot.PrivateView pv) {
        if (pv == null || !isBothFilled()) return null;
        if (matchingActions(pv).isEmpty()) return null;
        FolioSyncSnapshot.CardEntry c1 = findHandCard(pv, slot1);
        FolioSyncSnapshot.CardEntry c2 = findHandCard(pv, slot2);
        if (c1 == null || c2 == null || c1.ore() != c2.ore()) return null;
        return c1.ore();
    }

    public boolean isValidPair(FolioSyncSnapshot.PrivateView pv) {
        return previewOre(pv) != null;
    }

    public boolean isInvalidPair(FolioSyncSnapshot.PrivateView pv) {
        return isBothFilled() && previewOre(pv) == null;
    }

    /**
     * When one slot is filled, returns every other hand card ID that forms a legal craft recipe
     * with the slotted card so the hand fan can illuminate valid pairings immediately.
     */
    public Set<Integer> compatiblePairIds(FolioSyncSnapshot.PrivateView pv) {
        if (pv == null || phase != Phase.PANEL || !hasExactlyOneFilled()) {
            return Collections.<Integer>emptySet();
        }
        int anchor = singleFilledCard();
        Set<Integer> partners = new LinkedHashSet<Integer>();
        for (int i = 0; i < pv.legal.size(); i++) {
            Action a = pv.legal.get(i);
            if (a.kind != Action.Kind.CRAFT) continue;
            if (a.card == anchor && a.other >= 0 && a.other != anchor) {
                partners.add(a.other);
            } else if (a.other == anchor && a.card >= 0 && a.card != anchor) {
                partners.add(a.card);
            }
        }
        return partners;
    }

    /** Returns every hand card ID that participates in at least one legal craft pair. */
    public Set<Integer> craftableCardIds(FolioSyncSnapshot.PrivateView pv) {
        if (pv == null) return Collections.<Integer>emptySet();
        Set<Integer> ids = new LinkedHashSet<Integer>();
        for (int i = 0; i < pv.legal.size(); i++) {
            Action a = pv.legal.get(i);
            if (a.kind != Action.Kind.CRAFT) continue;
            if (a.card >= 0) ids.add(a.card);
            if (a.other >= 0) ids.add(a.other);
        }
        return ids;
    }

    /** Bitmask of legal target seats (bits 0..3) for the current pair. */
    public int legalTargetMask(FolioSyncSnapshot.PrivateView pv) {
        int mask = 0;
        List<Action> matches = matchingActions(pv);
        for (int i = 0; i < matches.size(); i++) {
            int t = matches.get(i).target;
            if (t >= 0 && t < 4) {
                mask |= (1 << t);
            }
        }
        return mask;
    }

    /**
     * All four ore craft recipes (Emerald draw 2, Redstone overclock, Lapis pierce, Amethyst scry)
     * are beneficial support/utility effects rendered with emerald-green targeting visuals.
     */
    public boolean isOffensiveCraft(Card.Ore ore) {
        return false;
    }

    /**
     * Transitions from {@link Phase#PANEL} into {@link Phase#TARGETING} when the current pair is valid
     * and has at least one legal seat target.
     */
    public boolean confirmToTargeting(FolioSyncSnapshot.PrivateView pv) {
        if (phase != Phase.PANEL || !isValidPair(pv)) {
            return false;
        }
        if (legalTargetMask(pv) == 0) {
            return false;
        }
        phase = Phase.TARGETING;
        return true;
    }

    /**
     * If a valid craft recipe has no seat target (pure global effect with {@code target < 0}),
     * returns that single atomic action for immediate casting on confirm.
     */
    public Action resolveAutoGlobalAction(FolioSyncSnapshot.PrivateView pv) {
        if (phase != Phase.PANEL || !isValidPair(pv) || legalTargetMask(pv) != 0) {
            return null;
        }
        List<Action> matches = matchingActions(pv);
        for (int i = 0; i < matches.size(); i++) {
            if (matches.get(i).target < 0) return matches.get(i);
        }
        return null;
    }

    /**
     * Resolves the single atomic server {@link Action} for {@code targetSeat} during
     * {@link Phase#TARGETING}, or returns {@code null} if {@code targetSeat} is not a legal target.
     */
    public Action resolveTarget(FolioSyncSnapshot.PrivateView pv, int targetSeat) {
        if (phase != Phase.TARGETING || targetSeat < 0 || targetSeat >= 4) {
            return null;
        }
        List<Action> matches = matchingActions(pv);
        for (int i = 0; i < matches.size(); i++) {
            Action a = matches.get(i);
            if (a.target == targetSeat) {
                return a;
            }
        }
        return null;
    }

    public static FolioSyncSnapshot.CardEntry findHandCard(FolioSyncSnapshot.PrivateView pv, int cardId) {
        if (pv == null || cardId < 0) return null;
        for (int i = 0; i < pv.hand.size(); i++) {
            FolioSyncSnapshot.CardEntry c = pv.hand.get(i);
            if (c.instance == cardId) return c;
        }
        return null;
    }
}
