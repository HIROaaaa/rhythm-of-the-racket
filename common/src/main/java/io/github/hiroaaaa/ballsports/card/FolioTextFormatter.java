package io.github.hiroaaaa.ballsports.card;

import io.github.hiroaaaa.ballsports.folios.Action;
import io.github.hiroaaaa.ballsports.folios.Card;
import io.github.hiroaaaa.ballsports.folios.FolioContent;
import io.github.hiroaaaa.ballsports.folios.GameMode;
import io.github.hiroaaaa.ballsports.folios.ResolverStack;
import java.util.List;
import java.util.Locale;
import java.util.function.IntFunction;

/**
 * Pure Java 8 text-routing formatter for Spirit Folios prompts, real-time resolution banners,
 * and right-side event feed lines.
 *
 * <p>Guarantees natural player-facing wording (never exposing internal counter/chain-depth jargon)
 * and preserves explicit actor -&gt; target relationships across card plays, skills, crafts,
 * rescues, and counter windows.</p>
 */
public final class FolioTextFormatter {
    private static final Object[] EMPTY_ARGS = new Object[0];

    public static final class Spec {
        public final String key;
        public final Object[] args;

        public Spec(String key, Object... args) {
            this.key = key;
            this.args = args == null ? EMPTY_ARGS : args;
        }
    }

    private FolioTextFormatter() {
    }

    public static boolean isDistinctSeat(int actorSeat, int targetSeat) {
        return targetSeat >= 0 && targetSeat < 4 && targetSeat != actorSeat;
    }

    /** Formats the active decision/response window prompt for the acting player. */
    public static Spec windowPrompt(FolioSyncSnapshot.PublicView pub,
                                    FolioSyncSnapshot.PrivateView pv,
                                    IntFunction<String> seatLabel,
                                    IntFunction<String> cardName) {
        if (pv == null) return null;
        if (pv.selecting) {
            return new Spec(pv.draftSelectedOrdinal < 0
                    ? "folio.ballsports.draft.header_pick"
                    : "folio.ballsports.draft.header_wait");
        }
        ResolverStack.Window w = pv.window();
        if (w == null) return null;

        if (w == ResolverStack.Window.MILK) {
            if (pub != null && pub.counterDepth > 0) {
                int milkSeat = (pv.target >= 0 && pv.target < 4) ? pv.target : pub.counterSeat;
                return new Spec("folio.ballsports.window.milk_chain", safeSeat(seatLabel, milkSeat));
            }
            int caster = (pub != null && pub.activeSeat >= 0) ? pub.activeSeat : pv.target;
            int subject = pub == null ? -1 : pub.subjectSeat;
            String eff = (pub != null && pub.effectKind >= 0) ? cardName.apply(pub.effectKind) : "";
            if (caster >= 0 && isDistinctSeat(caster, subject)) {
                return new Spec("folio.ballsports.window.milk_target",
                        safeSeat(seatLabel, caster), safeSeat(seatLabel, subject), eff);
            }
            return new Spec("folio.ballsports.window.milk_self", safeSeat(seatLabel, caster), eff);
        }

        if (w == ResolverStack.Window.BLOCK) {
            if (pub != null && pub.activeSeat >= 0) {
                if (pub.effectKind == FolioSyncSnapshot.kindIndex(Card.TNT)) {
                    return new Spec("folio.ballsports.window.block_tnt", safeSeat(seatLabel, pub.activeSeat));
                }
                if (pub.activeSeat != pv.viewerSeat) {
                    return new Spec("folio.ballsports.window.block_from", safeSeat(seatLabel, pub.activeSeat));
                }
            }
            return new Spec("folio.ballsports.window.block");
        }

        if (w == ResolverStack.Window.TELEPORT) {
            if (pub != null && pub.activeSeat >= 0 && pub.effectKind >= 0) {
                return new Spec("folio.ballsports.window.teleport_from",
                        safeSeat(seatLabel, pub.activeSeat), cardName.apply(pub.effectKind));
            }
            return new Spec("folio.ballsports.window.teleport");
        }

        if (w == ResolverStack.Window.GUARD) {
            if (pub != null && pub.activeSeat >= 0 && pv.target >= 0 && pub.activeSeat != pv.target) {
                return new Spec("folio.ballsports.window.guard_from",
                        safeSeat(seatLabel, pv.target), safeSeat(seatLabel, pub.activeSeat));
            }
            return new Spec("folio.ballsports.window.guard", safeSeat(seatLabel, pv.target));
        }

        String key = "folio.ballsports.window." + w.name().toLowerCase(Locale.ROOT);
        if (w == ResolverStack.Window.RESCUE || w == ResolverStack.Window.FOLLOW_UP
                || w == ResolverStack.Window.TRADE || w == ResolverStack.Window.OFFER) {
            return new Spec(key, safeSeat(seatLabel, pv.target));
        }
        if (w == ResolverStack.Window.PLAY) {
            return new Spec(key, pv.remaining, pv.cap);
        }
        return new Spec(key);
    }

    /** Formats a live public resolution status line (for waiting players &amp; spectators). */
    public static Spec liveResolution(FolioSyncSnapshot.PublicView pub,
                                      IntFunction<String> seatLabel,
                                      IntFunction<String> cardName) {
        if (pub == null || !pub.active || pub.selecting || pub.effectKind < 0) return null;
        String actor = safeSeat(seatLabel, pub.actorSeat);
        if (pub.counterDepth > 0 && pub.counterSeat >= 0) {
            return new Spec("folio.ballsports.live.counter_chain",
                    safeSeat(seatLabel, pub.counterSeat), actor);
        }
        if (pub.activeSeat >= 0) {
            String caster = safeSeat(seatLabel, pub.activeSeat);
            String eff = cardName.apply(pub.effectKind);
            if (isDistinctSeat(pub.activeSeat, pub.subjectSeat)) {
                return new Spec("folio.ballsports.live.use_target",
                        caster, safeSeat(seatLabel, pub.subjectSeat), eff, actor);
            }
            return new Spec("folio.ballsports.live.use_self", caster, eff, actor);
        }
        return null;
    }

    /** Formats a single public event for the right-side event feed and center-top live ticker. */
    public static Spec formatEvent(FolioSyncSnapshot.PublicEvent ev,
                                   IntFunction<String> seatLabel,
                                   IntFunction<String> cardName,
                                   IntFunction<String> skillName,
                                   IntFunction<String> oreName,
                                   IntFunction<String> dimName,
                                   IntFunction<String> weatherLabel,
                                   IntFunction<String> xpEnchantName) {
        if (ev == null) return null;
        String actor = safeSeat(seatLabel, ev.seat);
        switch (ev.eventType) {
            case FolioSyncSnapshot.EVT_USE:
                if (isDistinctSeat(ev.seat, ev.extra)) {
                    return new Spec("folio.ballsports.evt.use_target",
                            actor, safeSeat(seatLabel, ev.extra), cardName.apply(ev.value));
                }
                return new Spec("folio.ballsports.evt.use", actor, cardName.apply(ev.value));
            case FolioSyncSnapshot.EVT_DAMAGE:
                return new Spec("folio.ballsports.evt.damage", actor, ev.value);
            case FolioSyncSnapshot.EVT_HEAL:
                return new Spec("folio.ballsports.evt.heal", actor, ev.value);
            case FolioSyncSnapshot.EVT_SKILL: {
                String skill = skillName.apply(ev.value);
                if (isDistinctSeat(ev.seat, ev.extra)) {
                    return new Spec("folio.ballsports.evt.skill_target",
                            actor, safeSeat(seatLabel, ev.extra), skill);
                }
                return new Spec("folio.ballsports.evt.skill", actor, skill);
            }
            case FolioSyncSnapshot.EVT_CRAFT: {
                String ore = oreName.apply(ev.value);
                if (isDistinctSeat(ev.seat, ev.extra)) {
                    return new Spec("folio.ballsports.evt.craft_target",
                            actor, safeSeat(seatLabel, ev.extra), ore);
                }
                return new Spec("folio.ballsports.evt.craft", actor, ore);
            }
            case FolioSyncSnapshot.EVT_DIMENSION:
                return new Spec("folio.ballsports.evt.dimension", dimName.apply(ev.value));
            case FolioSyncSnapshot.EVT_DEATH:
                return new Spec("folio.ballsports.evt.death", actor);
            case FolioSyncSnapshot.EVT_RESCUED:
                if (isDistinctSeat(ev.seat, ev.value)) {
                    return new Spec("folio.ballsports.evt.rescued_by",
                            safeSeat(seatLabel, ev.value), actor);
                }
                return new Spec("folio.ballsports.evt.rescued", actor);
            case FolioSyncSnapshot.EVT_COUNTER:
                return new Spec("folio.ballsports.evt.counter", actor);
            case FolioSyncSnapshot.EVT_SHUFFLE:
                return new Spec("folio.ballsports.evt.shuffle", ev.value);
            case FolioSyncSnapshot.EVT_RESULT: {
                GameMode.Result[] res = GameMode.Result.values();
                GameMode.Result r = ev.value >= 0 && ev.value < res.length ? res[ev.value] : GameMode.Result.DRAW;
                return new Spec("folio.ballsports.result." + r.name().toLowerCase(Locale.ROOT));
            }
            case FolioSyncSnapshot.EVT_TIMEOUT:
                return new Spec("folio.ballsports.evt.timeout", actor);
            case FolioSyncSnapshot.EVT_WEATHER:
                return new Spec("folio.ballsports.evt.weather", weatherLabel.apply(ev.value));
            case FolioSyncSnapshot.EVT_XP_ENCHANT:
                return new Spec("folio.ballsports.evt.xp_enchant", actor, xpEnchantName.apply(ev.value));
            case FolioSyncSnapshot.EVT_TOTEM:
                return new Spec("folio.ballsports.evt.totem", actor);
            default:
                return null;
        }
    }

    /** Picks the most recent action-oriented event suitable for the temporary top-center live ticker. */
    public static FolioSyncSnapshot.PublicEvent latestActionBannerEvent(FolioSyncSnapshot.PublicView pub) {
        if (pub == null || pub.recentEvents.isEmpty()) return null;
        List<FolioSyncSnapshot.PublicEvent> list = pub.recentEvents;
        for (int i = list.size() - 1; i >= 0; i--) {
            FolioSyncSnapshot.PublicEvent ev = list.get(i);
            if (ev.eventType == FolioSyncSnapshot.EVT_USE
                    || ev.eventType == FolioSyncSnapshot.EVT_SKILL
                    || ev.eventType == FolioSyncSnapshot.EVT_CRAFT
                    || ev.eventType == FolioSyncSnapshot.EVT_COUNTER
                    || ev.eventType == FolioSyncSnapshot.EVT_RESCUED
                    || ev.eventType == FolioSyncSnapshot.EVT_TOTEM) {
                return ev;
            }
        }
        return null;
    }

    private static String safeSeat(IntFunction<String> seatLabel, int seat) {
        if (seat < 0 || seat >= 4) return "";
        String s = seatLabel.apply(seat);
        return s == null ? "" : s;
    }
}
