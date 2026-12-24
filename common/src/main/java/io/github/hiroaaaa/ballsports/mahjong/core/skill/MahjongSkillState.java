package io.github.hiroaaaa.ballsports.mahjong.core.skill;

import io.github.hiroaaaa.ballsports.mahjong.core.algo.ShantenHelper;
import io.github.hiroaaaa.ballsports.mahjong.core.algo.UkeireHelper;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongGame;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.GamePhase;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.RiichiRule;
import io.github.hiroaaaa.ballsports.mahjong.core.model.*;
import java.util.*;

import static io.github.hiroaaaa.ballsports.mahjong.core.skill.MahjongSkill.*;

public final class MahjongSkillState {
    public enum Weather { CLEAR, RAIN, THUNDER }

    public static final int MAX_SAFEGUARD_WARNINGS = 6;
    public static final int GLIMPSE_HAND_SAMPLES = 6;
    public static final int GLIMPSE_WALL_PEEK = 4;
    public static final int GLIMPSE_DURATION_TURNS = 3;
    public static final int EVT_NORMAL = 0, EVT_SAFEGUARD_BLOCKED = 1, EVT_GLIMPSE = 2, EVT_SAFEGUARD_WARN = 3;

    public static final int LUNAR_WALL = 44, OFFERING = 500;
    public static final int DRAW_BOOST = 4, STACK_GAIN = 5, ORBIT_REVEAL = 6, RINSHAN_WIN = 7;
    private final int[] feedback = new int[4], effectTile = new int[4];
    private final boolean[] cast = new boolean[4];

    public int feedback(int s) { return feedback[s]; }
    public int effectTile(int s) { return effectTile[s]; }

    // Only the owning seat receives this cue. The low byte identifies the effect.
    private void cue(int s, int kind, int tile) {
        feedback[s] = ((feedback[s] + 256) & ~255) | kind;
        effectTile[s] = tile;
    }

    private final MahjongGame game;
    private final List<Integer> live, dead;
    private final List<Integer>[] rivers;
    private Random rng;
    private final MahjongSkill[] skills = {RANDOM, RANDOM, RANDOM, RANDOM};
    private final int[] charges = new int[4], stacks = new int[4], cooldown = new int[4];
    private final boolean[] orbit = new boolean[4], exchanged = new boolean[4];
    private final boolean[] safeguardActive = new boolean[4], riichiBanned = new boolean[4];
    private final int[] safeguardWarningsUsed = new int[4], safeguardWarningTurn = new int[4];
    private final long[] safeguardDangerMask = new long[4];
    private final int[] glimpseTarget = new int[4], glimpseTurnsLeft = new int[4];
    @SuppressWarnings("unchecked")
    private final List<Integer>[] glimpseHandTiles = new List[4];
    @SuppressWarnings("unchecked")
    private final List<Integer>[] glimpseWallTiles = new List[4];
    private int lastRiichiSeat = -1;
    private Weather weather = Weather.CLEAR;
    private boolean night;
    private int moon;
    private final List<Integer> events = new ArrayList<Integer>();
    private final List<int[]> eventDetails = new ArrayList<int[]>();

    public MahjongSkillState(MahjongGame game, List<Integer> live, List<Integer> dead, List<Integer>[] rivers) {
        this.game = game;
        this.live = live;
        this.dead = dead;
        this.rivers = rivers;
        Arrays.fill(holder, -1);
        Arrays.fill(safeguardWarningTurn, -1);
        Arrays.fill(glimpseTarget, -1);
        for (int s = 0; s < 4; s++) {
            glimpseHandTiles[s] = new ArrayList<Integer>();
            glimpseWallTiles[s] = new ArrayList<Integer>();
        }
    }

    public static final int SELECT_TICKS = 600;
    public static final int READY = -1, UNREADY = -2;
    private int ticks, selected, ready, bots;
    private Runnable deal;

    public void clearSelection() {
        deal = null;
        ticks = selected = ready = bots = 0;
        Arrays.fill(skills, RANDOM);
    }

    public void beginSelection(boolean[] humans, Runnable onReady) {
        clearSelection();
        deal = onReady;
        ticks = SELECT_TICKS;
        for (int s = 0; s < 4; s++) if (!humans[s]) bots |= 1 << s;
    }

    public int selectionTicks() { return ticks; }
    public int selectedMask() { return selected; }
    public int readyMask() { return ready; }
    public boolean selectionComplete() { return ready == 15; }

    public boolean chooseSkill(int seat, int id) {
        if (ticks == 0 || seat < 0 || seat >= 4 || selectionComplete()) return false;
        int bit = 1 << seat;
        if ((bots & bit) != 0) return false;
        if (id == UNREADY) ready &= ~bit;
        else if (id == READY && (selected & bit) != 0) ready |= bit;
        else if (id >= 0 && id < values().length && (ready & bit) == 0) {
            skills[seat] = values()[id];
            selected |= bit;
        } else return false;
        if (selectionComplete()) deal.run();
        return true;
    }

    public void tickSelection(Random random) {
        if (ticks == 0 || selectionComplete()) return;
        ticks--;
        if (ticks == SELECT_TICKS - 30) {
            // Deal distinct skills to automated seats without privileging a particular suit or style.
            List<MahjongSkill> pool = new ArrayList<MahjongSkill>(Arrays.asList(values()));
            pool.remove(RANDOM);
            for (int s = 0; s < 4; s++) if ((bots & (1 << s)) != 0)
                skills[s] = pool.remove(random.nextInt(pool.size()));
            selected |= bots;
            ready |= bots;
        }
        if (ticks == 0) {
            for (int s = 0; s < 4; s++) if ((selected & (1 << s)) == 0) skills[s] = CLEAR_MIRROR;
            selected = ready = 15;
        }
        if (selectionComplete()) deal.run();
    }

    public void select(int s, MahjongSkill skill) {
        if (game.getPhase() != GamePhase.INIT || skill == null || s < 0 || s > 3) return;
        skills[s] = skill;
    }

    public MahjongSkill skill(int s) { return skills[s]; }
    public int charges(int s) { return charges[s]; }
    public int stacks(int s) { return stacks[s]; }
    public int cooldown(int s) { return cooldown[s]; }
    public boolean pending(int s) { return orbit[s]; }
    public boolean mustDiscard(int s) { return exchanged[s]; }
    public boolean safeguardActive(int s) { return s >= 0 && s < 4 && safeguardActive[s]; }
    public boolean riichiBanned(int s) { return s >= 0 && s < 4 && riichiBanned[s]; }
    public int safeguardWarningsUsed(int s) { return s >= 0 && s < 4 ? safeguardWarningsUsed[s] : 0; }
    public int safeguardWarningsLeft(int s) { return Math.max(0, MAX_SAFEGUARD_WARNINGS - safeguardWarningsUsed(s)); }
    public long dangerMask(int s) {
        if (s < 0 || s >= 4 || skills[s] != SPIRIT_SAFEGUARD || game.getPhase() != GamePhase.DISCARD
            || game.getCurrentSeat() != s || game.isRiichi(s)) return 0L;
        return safeguardDangerMask[s];
    }
    public int glimpseTarget(int s) { return s >= 0 && s < 4 && glimpseTurnsLeft[s] > 0 ? glimpseTarget[s] : -1; }
    public int glimpseTurnsLeft(int s) { return s >= 0 && s < 4 ? glimpseTurnsLeft[s] : 0; }
    public List<Integer> glimpseHandTiles(int s) {
        if (s < 0 || s >= 4 || glimpseTurnsLeft[s] <= 0) return Collections.emptyList();
        return Collections.unmodifiableList(glimpseHandTiles[s]);
    }
    public List<Integer> glimpseWallTiles(int s) {
        if (s < 0 || s >= 4 || glimpseTurnsLeft[s] <= 0) return Collections.emptyList();
        return Collections.unmodifiableList(glimpseWallTiles[s]);
    }
    public int environment() { return weather.ordinal() + (night ? 3 : 0) + 6 * moon; }

    public boolean has(MahjongSkill skill) {
        for (MahjongSkill k : skills) if (k == skill) return true;
        return false;
    }

    public void environment(Weather w, boolean night, int phase) {
        weather = w;
        this.night = night;
        moon = phase & 7;
    }

    public List<Integer> drainEvents() {
        List<Integer> copy = new ArrayList<Integer>(events);
        events.clear();
        eventDetails.clear();
        return copy;
    }

    /** Returns {seat, kind, targetSeat} triples accumulated since the last drain. */
    public List<int[]> drainEventDetails() {
        List<int[]> copy = new ArrayList<int[]>(eventDetails);
        events.clear();
        eventDetails.clear();
        return copy;
    }

    private void recordEvent(int seat, int kind, int target) {
        cue(seat, kind, -1);
        events.add(seat);
        eventDetails.add(new int[]{seat, kind, target});
    }

    public void onRiichiDeclared(int s) {
        if (s >= 0 && s < 4) lastRiichiSeat = s;
    }

    public void onDiscardPhaseStart(int s, int turnNumber) {
        if (s < 0 || s >= 4) return;
        safeguardDangerMask[s] = 0L;
        if (skills[s] != SPIRIT_SAFEGUARD || game.isRiichi(s) || game.getPhase() != GamePhase.DISCARD
            || game.getCurrentSeat() != s) return;
        if (!game.anyOpponentRiichiOrTenpai(s)) return;
        long mask = game.dealInDangerMask(s);
        if (mask == 0L) return;
        if (safeguardWarningTurn[s] == turnNumber) {
            safeguardDangerMask[s] = mask;
        } else if (safeguardWarningsUsed[s] < MAX_SAFEGUARD_WARNINGS) {
            safeguardWarningsUsed[s]++;
            safeguardWarningTurn[s] = turnNumber;
            safeguardDangerMask[s] = mask;
            recordEvent(s, EVT_SAFEGUARD_WARN, -1);
        }
    }

    public void clearSafeguardActive(int s) {
        if (s >= 0 && s < 4) safeguardActive[s] = false;
    }

    public boolean tryInterceptRon(int loser) {
        if (loser < 0 || loser >= 4 || !safeguardActive[loser]) return false;
        safeguardActive[loser] = false;
        safeguardDangerMask[loser] = 0L;
        riichiBanned[loser] = true;
        game.addScore(loser, -OFFERING);
        game.addToPot(OFFERING);
        recordEvent(loser, EVT_SAFEGUARD_BLOCKED, -1);
        return true;
    }

    private int chooseGlimpseTarget(int s) {
        if (lastRiichiSeat >= 0 && lastRiichiSeat != s && !game.isWon(lastRiichiSeat) && game.isRiichi(lastRiichiSeat)) {
            return lastRiichiSeat;
        }
        int best = -1, bestScore = Integer.MIN_VALUE;
        for (int o = 0; o < 4; o++) {
            if (o == s || game.isWon(o)) continue;
            if (game.getScore(o) > bestScore) {
                bestScore = game.getScore(o);
                best = o;
            }
        }
        return best;
    }

    public void onRoundStart(Random random) {
        deal = null;
        ticks = selected = ready = bots = 0;
        Arrays.fill(cast, false);
        Arrays.fill(effectTile, -1);
        Arrays.fill(feedback, 0);
        rng = random;
        events.clear();
        eventDetails.clear();
        lastRiichiSeat = -1;
        for (int s = 0; s < 4; s++) {
            if (skills[s] == RANDOM) skills[s] = values()[1 + rng.nextInt(values().length - 1)];
            stacks[s] = 0;
            orbit[s] = exchanged[s] = false;
            safeguardActive[s] = riichiBanned[s] = false;
            safeguardWarningsUsed[s] = 0;
            safeguardWarningTurn[s] = -1;
            safeguardDangerMask[s] = 0L;
            glimpseTarget[s] = -1;
            glimpseTurnsLeft[s] = 0;
            glimpseHandTiles[s].clear();
            glimpseWallTiles[s].clear();
            cooldown[s] = Math.max(0, cooldown[s] - 1);
            switch (skills[s]) {
                case SEAL_RECLAIM:
                case SPIRIT_SAFEGUARD: charges[s] = 2; break;
                case ORBIT_SHIFT:
                case RANK_ASCEND: charges[s] = 4; break;
                case ANVIL_REFORGE:
                case RIVER_EXCHANGE:
                case CELESTIAL_GLIMPSE: charges[s] = 3; break;
                default: break;
            }
        }
        resetReds();
    }

    // Each wall five carries its physical identity through swaps. Hands spend ordinary copies first.
    private final Integer[] red = new Integer[3];
    private final int[] holder = new int[3], riverSlot = new int[3], meldSlot = new int[3];

    @SuppressWarnings({"deprecation", "removal"})
    private void resetReds() {
        Arrays.fill(holder, -1);
        Arrays.fill(riverSlot, -1);
        Arrays.fill(meldSlot, -1);
        for (int i = 0; i < 3; i++) {
            int five = i * 9 + 4;
            red[i] = new Integer(five);
            int skip = rng.nextInt(4);
            for (List<Integer> wall : Arrays.asList(live, dead)) {
                for (int j = 0; j < wall.size(); j++) {
                    if (wall.get(j) == five && skip-- == 0) wall.set(j, red[i]);
                }
            }
        }
    }

    private boolean redTile(Integer t) {
        return t < 27 && t == red[t / 9];
    }

    public int receive(int s, Integer t) {
        if (redTile(t)) {
            holder[t / 9] = s;
            riverSlot[t / 9] = -1;
        }
        return t;
    }

    public boolean spendsRed(int s, int t) {
        return t < 27 && t % 9 == 4 && holder[t / 9] == s && meldSlot[t / 9] < 0
            && game.getHand(s).getTotalHeldCount(t) == 1;
    }

    public int redMask(int s) {
        int mask = 0;
        for (int i = 0; i < 3; i++) if (holder[i] == s && meldSlot[i] < 0) mask |= 1 << i;
        return mask;
    }

    public int redCount(int s, boolean tsumo, int tile, boolean robbing) {
        int count = 0;
        for (int i = 0; i < 3; i++) {
            if (holder[i] == s) count++;
            else if (!tsumo && red[i] != null && tile == red[i]) {
                if (robbing ? holder[i] == game.getCurrentSeat() && meldSlot[i] < 0 : isLastRed(i)) count++;
            }
        }
        return count;
    }

    private boolean isLastRed(int i) {
        int s = game.getLastDiscardSeat();
        return s >= 0 && holder[i] == -2 - s && riverSlot[i] == rivers[s].size() - 1;
    }

    public boolean dora(int t) {
        for (int ind : game.getRevealedDoraIndicators()) if (RiichiRule.indicatorToDora(ind) == t) return true;
        return false;
    }

    public void onAfterDiscard(int s, int tile) {
        exchanged[s] = cast[s] = false;
        safeguardDangerMask[s] = 0L;
        if (glimpseTurnsLeft[s] > 0) {
            glimpseTurnsLeft[s]--;
            if (glimpseTurnsLeft[s] == 0) {
                glimpseTarget[s] = -1;
                glimpseHandTiles[s].clear();
                glimpseWallTiles[s].clear();
            }
        }
        int i = tile / 9;
        boolean aka = tile < 27 && tile % 9 == 4 && holder[i] == s && meldSlot[i] < 0
            && game.getHand(s).getTotalHeldCount(tile) == 0;
        if (aka) {
            holder[i] = -2 - s;
            riverSlot[i] = rivers[s].size() - 1;
        }
        if (skills[s] == CRIMSON_HOARD && cooldown[s] == 0 && (aka || dora(tile))) {
            cooldown[s] = 1; // Rekindle at the next deal.
            recordEvent(s, EVT_NORMAL, -1);
        }
    }

    public void onAfterMeld(int s, int index) {
        PlayerHand hand = game.getHand(s);
        Meld m = hand.getMelds().get(index);
        int before = stacks[s];
        if (skills[s] == ECHO_STEP) stacks[s] = Math.min(4, before + 2);
        if (skills[s] == SPIRIT_TALLY && m.getFirstTile() >= 27) stacks[s] = Math.min(4, before + 1);
        if (before != stacks[s]) cue(s, STACK_GAIN, -1);
        for (int i = 0; i < 3; i++) {
            if (!m.getTiles().contains(red[i])) continue;
            int source = m.getTargetSeat();
            boolean called = source != s && m.getType() != MeldType.JIA_GANG
                && holder[i] == -2 - source && riverSlot[i] == rivers[source].size();
            if (called || (holder[i] == s && meldSlot[i] < 0 && hand.getTotalHeldCount(red[i]) == 0)) {
                holder[i] = s;
                meldSlot[i] = index;
            }
        }
    }

    public void onBeforeRevealDora(int revealed) {
        int start = 13 - 2 * revealed;
        int best = -1, pick = start;
        for (int j = start; j >= 5; j -= 2) {
            int score = 0;
            int bonus = RiichiRule.indicatorToDora(dead.get(j));
            for (int s = 0; s < 4; s++) if (orbit[s]) {
                score += game.getHand(s).getTotalHeldCount(bonus);
                for (Meld m : game.getHand(s).getMelds()) score += Collections.frequency(m.getTiles(), bonus);
            }
            if (score > best) {
                best = score;
                pick = j;
            }
        }
        Collections.swap(dead, start, pick);
        for (int s = 0; s < 4; s++) if (orbit[s]) cue(s, ORBIT_REVEAL, RiichiRule.indicatorToDora(dead.get(start)));
        Arrays.fill(orbit, false);
    }

    public List<Integer> handTiles(int s) {
        PlayerHand h = game.getHand(s);
        List<Integer> tiles = h.toSortedClosedList();
        if (h.getDrawnTile() >= 0) tiles.add(h.getDrawnTile());
        return tiles;
    }

    public boolean parity(int t) { return t < 27 && (t % 9 % 2 == (night ? 1 : 0)); }

    private boolean pure(int s) {
        for (int t : handTiles(s)) if (!parity(t)) return false;
        for (Meld m : game.getHand(s).getMelds()) for (int t : m.getTiles()) if (!parity(t)) return false;
        return true;
    }

    public int deficit(int s) {
        int gap = 0;
        for (int score : game.getScoresCopy()) {
            gap = Math.max(gap, score - game.getScore(s));
        }
        return gap;
    }

    public int lunar(int s) {
        if (live.size() > LUNAR_WALL || skills[s] == CLEAR_MIRROR) return 0;
        return has(LUNAR_NOCTURNE) ? (!night ? 1 : moon == 0 ? 3 : 2) : 0;
    }

    public void onOpeningDeal(int s) {
        if (skills[s] == CRIMSON_HOARD && cooldown[s] == 0) {
            choose(s, live, live.size() - 1, true);
        }
    }

    public void onBeforeDraw(int s) {
        choose(s, live, live.size() - 1, false);
        if (skills[s] == ECHO_STEP && stacks[s] > 0) stacks[s]--;
    }

    public void onBeforeKanDraw(int s) {
        if (skills[s] != RINSHAN_BLOOM) return;
        choose(s, dead, 0, false);
    }

    // Weighted sampling without replacement. Only still drawable rinshan slots participate.
    private void choose(int s, List<Integer> wall, int head, boolean opening) {
        boolean kan = wall == dead;
        int n = kan ? 5 - game.getTotalKongCount() : wall.size();
        int total = 0, pick = head;
        int[] c = game.getHand(s).getClosedWithDrawnCopy();
        int melds = game.getHand(s).getMeldCount();
        int base = opening ? 9 : ShantenHelper.calculateShanten(c, melds, true, true);
        int[] weights = new int[34];
        for (int j = 0; j < n; j++) {
            Integer tile = wall.get(j);
            int t = tile;
            if (weights[t] == 0) {
                c[t]++;
                int next = opening ? base : ShantenHelper.calculateShanten(c, melds, true, true);
                c[t]--;
                weights[t] = opening ? 10 : weight(s, t, c, next < base, next < 0, kan);
            }
            int w = weights[t];
            if (skills[s] == CRIMSON_HOARD && cooldown[s] == 0 && (redTile(tile) || dora(t))) w += 80;
            total += w;
            if (rng.nextInt(total) < w) pick = j;
        }
        Integer chosen = wall.get(pick);
        if (skills[s] == CRIMSON_HOARD && cooldown[s] == 0 && (redTile(chosen) || dora(chosen))) {
            cue(s, DRAW_BOOST, chosen);
        } else if (!opening && (kan || weights[chosen] > (skills[s] == WEATHERCALLER ? 10 : fieldWeight(chosen)))) {
            cue(s, DRAW_BOOST, chosen);
        }
        Collections.swap(wall, head, pick);
    }

    private int fieldWeight(int t) {
        return weather == Weather.THUNDER && has(WEATHERCALLER)
            && (t >= 27 || dora(t) || (t % 9 >= 3 && t % 9 <= 5)) ? 22 : 10;
    }

    int weight(int s, int t, int[] c, boolean effective, boolean win, boolean kan) {
        if (kan) return win ? 5000 : effective ? 300 : 10;
        int w = fieldWeight(t);
        switch (skills[s]) {
            case WEATHERCALLER:
                if (effective) w += 30;
                if (weather == Weather.CLEAR && t < 27 && effective
                    && ((t % 9 > 0 && c[t-1] > 0) || (t % 9 < 8 && c[t+1] > 0))) w += 50;
                if (weather == Weather.RAIN && (t >= 27 || c[t] > 0)) w += 45;
                break;
            case ECHO_STEP: if (effective) w += 35 * stacks[s]; break;
            case ORBIT_SHIFT: if (orbit[s] && (effective || dora(t))) w += 45; break;
            case CLEAR_MIRROR: if (effective) w += 25; break;
            case RINSHAN_BLOOM: if (c[t] >= 2) w += 50; break;
            case EMBER_COMEBACK: if (effective) w += Math.min(8, (deficit(s) + 1499) / 1500) * (win ? 70 : 18); break;
            case SPIRIT_TALLY: if (t >= 27) w += (1 + stacks[s]) * (c[t] > 0 ? 55 : 18); break;
            case TWIN_PATROL:
                if (parity(t)) w += effective ? 90 : 30;
                if (win && pure(s)) w += 320;
                break;
            case LUNAR_NOCTURNE: if (effective) w += (win ? 140 : 25) * lunar(s); break;
            default: break;
        }
        if (effective && skills[s] != LUNAR_NOCTURNE) w -= 2 * lunar(s);
        return w;
    }

    public int recommendation(int s) {
        if (game.getPhase() != GamePhase.DISCARD || game.getCurrentSeat() != s) return -1;
        PlayerHand h = game.getHand(s);
        int[] c = h.getClosedWithDrawnCopy(), visible = game.getVisibleTileCountsForSeat(s);
        int best = Integer.MIN_VALUE, cut = -1;
        for (int t = 0; t < 34; t++) {
            if (c[t] == 0 || !game.canDiscardTile(s, t)) continue;
            c[t]--;
            UkeireHelper.UkeireResult u = UkeireHelper.calculateUkeire(c, h.getMeldCount(), visible, true, false, true, true);
            c[t]++;
            int score = u.getTotalRemainingCopies() - 200 * u.getShanten();
            if (score > best) {
                best = score;
                cut = t;
            }
        }
        return cut;
    }

    public boolean available(int s) {
        if (s < 0 || s >= 4 || game.getPhase() != GamePhase.DISCARD || game.getCurrentSeat() != s
            || game.isRiichi(s) || game.isTenpaiLocked(s) || charges[s] == 0 || cast[s] || orbit[s]) return false;
        PlayerHand hand = game.getHand(s);
        switch (skills[s]) {
            case SEAL_RECLAIM:
                if (game.getScore(s) < OFFERING) return false;
                for (Meld m : hand.getMelds()) if (!m.isGang()) return true;
                return false;
            case ORBIT_SHIFT: return game.getTotalKongCount() < 4 && !live.isEmpty();
            case SPIRIT_SAFEGUARD: return !safeguardActive[s];
            case CELESTIAL_GLIMPSE: return glimpseTurnsLeft[s] == 0 && chooseGlimpseTarget(s) >= 0;
            default: break;
        }
        if (hand.getDrawnTile() < 0) return false;
        if (skills[s] == RIVER_EXCHANGE) {
            for (int i = 0; i < 4; i++) if (i != s && !rivers[i].isEmpty()) return true;
            return false;
        }
        if (skills[s] == RANK_ASCEND) {
            for (int t : handTiles(s)) if (t < 27 && t % 9 < 6 && !live.isEmpty()) return true;
            return false;
        }
        return !live.isEmpty();
    }

    public boolean activate(int s, int slot, int opponent, int index) {
        if (!available(s)) return false;
        PlayerHand h = game.getHand(s);
        int gained = -1;
        if (skills[s] == ORBIT_SHIFT) {
            orbit[s] = true;
            cast[s] = true;
            charges[s]--;
            recordEvent(s, EVT_NORMAL, -1);
            return true;
        } else if (skills[s] == SPIRIT_SAFEGUARD) {
            safeguardActive[s] = true;
            cast[s] = true;
            charges[s]--;
            recordEvent(s, EVT_NORMAL, -1);
            return true;
        } else if (skills[s] == CELESTIAL_GLIMPSE) {
            int target = chooseGlimpseTarget(s);
            if (target < 0) return false;
            List<Integer> closed = new ArrayList<Integer>(game.getHand(target).toSortedClosedList());
            Collections.shuffle(closed, rng != null ? rng : new Random());
            glimpseHandTiles[s].clear();
            int sampleCount = Math.min(GLIMPSE_HAND_SAMPLES, closed.size());
            for (int i = 0; i < sampleCount; i++) glimpseHandTiles[s].add(closed.get(i));
            Collections.sort(glimpseHandTiles[s]);
            glimpseWallTiles[s].clear();
            for (int i = 0; i < GLIMPSE_WALL_PEEK && i < live.size(); i++) {
                glimpseWallTiles[s].add(live.get(live.size() - 1 - i));
            }
            glimpseTarget[s] = target;
            glimpseTurnsLeft[s] = GLIMPSE_DURATION_TURNS;
            cast[s] = true;
            charges[s]--;
            recordEvent(s, EVT_GLIMPSE, target);
            return true;
        } else if (skills[s] == SEAL_RECLAIM) {
            if (slot < 0 || slot >= h.getMeldCount() || h.getMelds().get(slot).isGang()) return false;
            gained = h.getMelds().get(slot).getFirstTile();
            h.reclaimMeld(slot);
            for (int i = 0; i < 3; i++) if (holder[i] == s) {
                if (meldSlot[i] == slot) meldSlot[i] = -1;
                else if (meldSlot[i] > slot) meldSlot[i]--;
            }
            game.addScore(s, -OFFERING);
            game.addToPot(OFFERING);
        } else {
            List<Integer> tiles = handTiles(s);
            if (slot < 0 || slot >= tiles.size()) return false;
            int t = tiles.get(slot);
            Integer outgoing = spendsRed(s, t) ? red[t / 9] : Integer.valueOf(t);
            List<Integer> source = live;
            int at;
            switch (skills[s]) {
                case ANVIL_REFORGE: at = reforge(h, t); break;
                case RANK_ASCEND:
                    if (t >= 27 || t % 9 >= 6) return false;
                    at = live.indexOf(t + 3);
                    if (at < 0) return false;
                    break;
                case RIVER_EXCHANGE:
                    if (opponent < 0 || opponent >= 4 || opponent == s || index < 0
                        || index >= rivers[opponent].size()) return false;
                    source = rivers[opponent];
                    at = index;
                    exchanged[s] = true;
                    break;
                default: return false;
            }
            Integer incoming = source.set(at, outgoing);
            gained = incoming;
            int suit = incoming / 9;
            if (source != live && suit < 3 && holder[suit] == -2 - opponent && riverSlot[suit] == at) {
                incoming = red[suit];
            }
            if (redTile(outgoing)) {
                holder[t / 9] = source == live ? -1 : -2 - opponent;
                riverSlot[t / 9] = at;
            }
            if (slot == tiles.size() - 1) {
                h.setDrawnTile(-1);
                h.setDrawnTile(receive(s, incoming));
            } else {
                h.removeClosedTile(t);
                h.addClosedTile(receive(s, incoming));
            }
        }
        cast[s] = true;
        charges[s]--;
        recordEvent(s, EVT_NORMAL, -1);
        effectTile[s] = gained;
        return true;
    }

    // Score distinct tile types once, breaking ties uniformly among physical copies.
    private int reforge(PlayerHand h, int outgoing) {
        int[] counts = h.getClosedWithDrawnCopy(), scores = new int[34];
        counts[outgoing]--;
        Arrays.fill(scores, Integer.MAX_VALUE);
        int best = Integer.MAX_VALUE, pick = 0, ties = 0;
        for (int i = 0; i < Math.max(1, live.size() / 2); i++) {
            int tile = live.get(i);
            if (scores[tile] == Integer.MAX_VALUE) {
                counts[tile]++;
                scores[tile] = ShantenHelper.calculateShanten(counts, h.getMeldCount(), true, true);
                counts[tile]--;
            }
            if (scores[tile] < best) {
                best = scores[tile];
                ties = 0;
            }
            if (scores[tile] == best && rng.nextInt(++ties) == 0) pick = i;
        }
        return pick;
    }

    public void rinshanWin(int seat) {
        if (skills[seat] == RINSHAN_BLOOM) recordEvent(seat, RINSHAN_WIN, -1);
    }
}
