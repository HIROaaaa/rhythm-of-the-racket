package io.github.hiroaaaa.ballsports.folios.ai;

import io.github.hiroaaaa.ballsports.folios.Action;
import io.github.hiroaaaa.ballsports.folios.BasicAi;
import io.github.hiroaaaa.ballsports.folios.Card;
import io.github.hiroaaaa.ballsports.folios.PlayerPrivateView;
import io.github.hiroaaaa.ballsports.folios.ResolverStack;
import io.github.hiroaaaa.ballsports.folios.api.FolioId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Pure Java 8 2v2 team-safety action classifier and filter shared by {@code LlmPromptBuilder},
 * {@code DecisionRequest}, and {@code BasicAi}.
 *
 * <p>Never mutates {@code LegalActions}, preserving full freedom for human players while strictly
 * preventing AI seats (both LLM and built-in) from attacking/debuffing teammates or healing/buffing
 * opponents. Always falls back to the original legal list if filtering ever leaves zero candidates
 * in an extreme forced-action corner case, guaranteeing zero deadlocks or exceptions.</p>
 */
public final class FolioAiActionFilter {
    public enum SeatRelation {
        SELF,
        ALLY,
        ENEMY
    }

    public enum RejectionReason {
        ALLOWED,
        HOSTILE_ON_ALLY,
        BENEFICIAL_ON_ENEMY,
        MOVE_ALLY_GEAR,
        COUNTER_SABOTAGE,
        DODGE_ALLY_HELP
    }

    private FolioAiActionFilter() {
    }

    public static SeatRelation relation(PlayerPrivateView view, int targetSeat) {
        if (targetSeat == view.seat) {
            return SeatRelation.SELF;
        }
        return view.ally(targetSeat) ? SeatRelation.ALLY : SeatRelation.ENEMY;
    }

    public static String relationTag(PlayerPrivateView view, int targetSeat) {
        SeatRelation rel = relation(view, targetSeat);
        if (rel == SeatRelation.SELF) {
            return "[自己/SELF]";
        }
        if (rel == SeatRelation.ALLY) {
            return "[队友/ALLY]";
        }
        return "[对手/ENEMY]";
    }

    public static boolean isAllowed(PlayerPrivateView view, Action action) {
        return classify(view, action) == RejectionReason.ALLOWED;
    }

    public static boolean hasAllowed(PlayerPrivateView view, List<Action> legal) {
        if (view == null || legal == null) {
            return false;
        }
        for (int i = 0; i < legal.size(); i++) {
            if (isAllowed(view, legal.get(i))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Filters out friendly-fire and enemy-buff actions for AI decision pipelines.
     * Falls back to the unmodified {@code legal} list only if every single legal move would be rejected.
     */
    public static List<Action> filter(PlayerPrivateView view, List<Action> legal) {
        if (legal == null || legal.isEmpty()) {
            return Collections.emptyList();
        }
        if (view == null) {
            return Collections.unmodifiableList(new ArrayList<Action>(legal));
        }
        List<Action> safe = new ArrayList<Action>(legal.size());
        for (int i = 0; i < legal.size(); i++) {
            Action a = legal.get(i);
            if (isAllowed(view, a)) {
                safe.add(a);
            }
        }
        if (!safe.isEmpty()) {
            return Collections.unmodifiableList(safe);
        }
        return Collections.unmodifiableList(new ArrayList<Action>(legal));
    }

    /**
     * Secondary hard guard for any external (LLM) action choice: returns {@code candidate} if it is
     * legal and team-safe (or no team-safe alternative exists), otherwise falls back to {@link BasicAi}.
     */
    public static Action validateOrFallback(PlayerPrivateView view, Action candidate,
                                            AiDifficulty difficulty, int noise) {
        List<Action> legal = view.legal();
        if (candidate != null && legal.contains(candidate)
                && (isAllowed(view, candidate) || !hasAllowed(view, legal))) {
            return candidate;
        }
        return BasicAi.choose(view, difficulty == null ? AiDifficulty.NORMAL : difficulty, noise);
    }

    public static RejectionReason classify(PlayerPrivateView view, Action action) {
        if (view == null || action == null) {
            return RejectionReason.ALLOWED;
        }
        int target = action.target;
        boolean validTarget = target >= 0 && target < 4;
        boolean targetAlly = validTarget && view.ally(target);
        boolean targetEnemy = validTarget && !view.ally(target);

        switch (action.kind) {
            case PASS:
            case DISCARD:
            case ARRANGE:
            case CHARGE:
            case HORDE:
            case REVIVE:
            case XP_ENCHANT:
            case OFFER:
            case TRADE:
                return RejectionReason.ALLOWED;

            case DETONATE:
            case BLAST:
            case SONIC:
            case POISON:
            case PUNCH:
            case STEAL:
                return targetAlly ? RejectionReason.HOSTILE_ON_ALLY : RejectionReason.ALLOWED;

            case BREW:
            case GUARD:
            case CRAFT:
                return targetEnemy ? RejectionReason.BENEFICIAL_ON_ENEMY : RejectionReason.ALLOWED;

            case SUPPLY:
                // option == 2 && other != 1 is Villager's targeted heal; other options are self-only draw/heal.
                if (action.option == 2 && action.other != 1 && targetEnemy) {
                    return RejectionReason.BENEFICIAL_ON_ENEMY;
                }
                return RejectionReason.ALLOWED;

            case MOVE: {
                // Enderman equipment move: option = source seat (loses gear), target = destination seat (gains gear).
                boolean sourceAlly = action.option >= 0 && action.option < 4 && view.ally(action.option);
                if (sourceAlly || targetEnemy) {
                    return RejectionReason.MOVE_ALLY_GEAR;
                }
                return RejectionReason.ALLOWED;
            }

            case TELEPORT: {
                // Never waste a card to dodge a teammate's beneficial Heal, Milk, or Rod status-cleanse.
                if (view.active >= 0 && view.active < 4 && view.ally(view.active) && view.effect != null) {
                    if (view.effect.equals(Card.HEALING)
                            || view.effect.equals(Card.MILK)
                            || (view.effect.equals(Card.ROD) && !view.at(view.seat).status.isEmpty())) {
                        return RejectionReason.DODGE_ALLY_HELP;
                    }
                }
                return RejectionReason.ALLOWED;
            }

            case PLAY:
                return classifyPlay(view, action, validTarget, targetAlly, targetEnemy);

            default:
                return RejectionReason.ALLOWED;
        }
    }

    private static RejectionReason classifyPlay(PlayerPrivateView view, Action action,
                                                boolean validTarget, boolean targetAlly, boolean targetEnemy) {
        if (view.window == ResolverStack.Window.BLOCK) {
            return RejectionReason.ALLOWED;
        }
        if (view.window == ResolverStack.Window.RESCUE) {
            return targetEnemy ? RejectionReason.BENEFICIAL_ON_ENEMY : RejectionReason.ALLOWED;
        }
        if (view.window == ResolverStack.Window.FOLLOW_UP) {
            return targetAlly ? RejectionReason.HOSTILE_ON_ALLY : RejectionReason.ALLOWED;
        }
        if (view.window == ResolverStack.Window.MILK) {
            return isMilkCounterAllowed(view) ? RejectionReason.ALLOWED : RejectionReason.COUNTER_SABOTAGE;
        }

        Card card = findCardInHand(view, action.card);
        if (card == null) {
            return RejectionReason.ALLOWED;
        }
        if (card.is(Card.ATTACK) || card.is(Card.HARM) || card.is(Card.HUNGER) || card.is(Card.WEB)) {
            return targetAlly ? RejectionReason.HOSTILE_ON_ALLY : RejectionReason.ALLOWED;
        }
        if (card.is(Card.HEALING) || card.is(Card.APPLE)) {
            return targetEnemy ? RejectionReason.BENEFICIAL_ON_ENEMY : RejectionReason.ALLOWED;
        }
        if (card.is(Card.ROD)) {
            if (!validTarget) {
                return RejectionReason.ALLOWED;
            }
            if (action.other < 0) {
                // Stripping a random hand card is hostile.
                return targetAlly ? RejectionReason.HOSTILE_ON_ALLY : RejectionReason.ALLOWED;
            }
            boolean isNegativeStatus = isCardInSeatStatus(view, action.target, action.other);
            if (isNegativeStatus) {
                // Removing Web/Hunger/Storm is beneficial: allowed on ally, forbidden on enemy.
                return targetEnemy ? RejectionReason.BENEFICIAL_ON_ENEMY : RejectionReason.ALLOWED;
            }
            // Removing gear (weapon/armor/mount) is hostile: forbidden on ally, allowed on enemy.
            return targetAlly ? RejectionReason.HOSTILE_ON_ALLY : RejectionReason.ALLOWED;
        }
        if (card.is(Card.MILK)) {
            if (!validTarget) {
                return RejectionReason.ALLOWED;
            }
            if (action.other >= 0 || action.option == 2) {
                // Cleansing delayed negative status (option 0, other >= 0) or Warden vibration (option 2) is beneficial.
                return targetEnemy ? RejectionReason.BENEFICIAL_ON_ENEMY : RejectionReason.ALLOWED;
            }
            // Removing Creeper charge (option 1) or Villager coin (option 3) is hostile.
            if (action.option == 1 || action.option == 3) {
                return targetAlly ? RejectionReason.HOSTILE_ON_ALLY : RejectionReason.ALLOWED;
            }
            return RejectionReason.ALLOWED;
        }
        return RejectionReason.ALLOWED;
    }

    /**
     * Evaluates whether playing {@link Card#MILK} in {@link ResolverStack.Window#MILK} helps our team,
     * accounting for {@code counterDepth} parity (even depth cancels the base effect; odd depth restores it).
     */
    public static boolean isMilkCounterAllowed(PlayerPrivateView view) {
        FolioId effect = view.effect;
        if (effect == null) {
            return true;
        }
        boolean effectHarmsOurTeam;
        if (effect.equals(Card.TNT)
                || effect.equals(Card.CHEST)
                || effect.equals(Card.PEARL)
                || effect.equals(Card.ENCHANT)
                || effect.equals(Card.MILK)
                || effect.equals(Card.ROD)) {
            // Resolving helps the active seat's team -> harmful to us iff active is an enemy.
            effectHarmsOurTeam = view.active >= 0 && view.active < 4 && !view.ally(view.active);
        } else if (effect.equals(Card.HEALING)) {
            // Healing benefits the subject seat -> harmful to us iff subject is an enemy.
            int beneficiary = (view.subject >= 0 && view.subject < 4) ? view.subject : view.active;
            effectHarmsOurTeam = beneficiary >= 0 && beneficiary < 4 && !view.ally(beneficiary);
        } else {
            // Harm, Web, Hunger, Storm (play or judge): hurts the subject seat -> harmful to us iff subject is an ally.
            effectHarmsOurTeam = view.subject >= 0 && view.subject < 4 && view.ally(view.subject);
        }
        return (view.counterDepth % 2 == 0) ? effectHarmsOurTeam : !effectHarmsOurTeam;
    }

    public static Card findVisibleCard(PlayerPrivateView view, int instanceId) {
        if (view == null || instanceId < 0) {
            return null;
        }
        Card c = findCardInHand(view, instanceId);
        if (c != null) {
            return c;
        }
        for (int i = 0; i < view.preview.size(); i++) {
            Card p = view.preview.get(i);
            if (p.instance == instanceId) {
                return p;
            }
        }
        for (int s = 0; s < 4; s++) {
            PlayerPrivateView.PublicSeat seat = view.at(s);
            for (int i = 0; i < seat.gear.size(); i++) {
                Card g = seat.gear.get(i);
                if (g.instance == instanceId) {
                    return g;
                }
            }
            for (int i = 0; i < seat.status.size(); i++) {
                Card st = seat.status.get(i);
                if (st.instance == instanceId) {
                    return st;
                }
            }
        }
        return null;
    }

    private static Card findCardInHand(PlayerPrivateView view, int instanceId) {
        if (instanceId < 0) {
            return null;
        }
        for (int i = 0; i < view.hand.size(); i++) {
            Card c = view.hand.get(i);
            if (c.instance == instanceId) {
                return c;
            }
        }
        return null;
    }

    private static boolean isCardInSeatStatus(PlayerPrivateView view, int seatIndex, int instanceId) {
        if (seatIndex < 0 || seatIndex >= 4 || instanceId < 0) {
            return false;
        }
        List<Card> status = view.at(seatIndex).status;
        for (int i = 0; i < status.size(); i++) {
            if (status.get(i).instance == instanceId) {
                return true;
            }
        }
        return false;
    }
}
